import { WebSocket as DefaultWebSocket } from 'ws';

const DEFAULT_TIMEOUT_MS = 15000;
const DEFAULT_RECONNECT_MS = 5000;

export class OneBotClient {
  constructor({
    url,
    token = '',
    reconnectMs = DEFAULT_RECONNECT_MS,
    requestTimeoutMs = DEFAULT_TIMEOUT_MS,
    WebSocketImpl = DefaultWebSocket,
  }) {
    if (!url) throw new Error('缺少 OneBot WebSocket 地址');
    this.url = url;
    this.token = token;
    this.reconnectMs = reconnectMs;
    this.requestTimeoutMs = requestTimeoutMs;
    this.WebSocketImpl = WebSocketImpl;
    this.ws = null;
    this._ready = false;
    this.stopped = true;
    this.echoSeq = 0;
    this.pending = new Map();
    this.eventHandlers = new Set();
    this.statusHandlers = new Set();
    this.reconnectTimer = null;
    this.startPromise = null;
    this.startResolve = null;
  }

  get ready() {
    return this._ready;
  }

  start() {
    if (this.startPromise) return this.startPromise;
    this.stopped = false;
    this.startPromise = new Promise((resolve) => {
      this.startResolve = resolve;
    });
    this.connect();
    return this.startPromise;
  }

  stop() {
    this.stopped = true;
    if (this.reconnectTimer) clearTimeout(this.reconnectTimer);
    this.reconnectTimer = null;
    this.rejectPending('客户端已停止');
    const socket = this.ws;
    this.ws = null;
    this._ready = false;
    this.emitStatus('closed');
    if (socket && socket.readyState !== DefaultWebSocket.CLOSED) {
      try { socket.close(); } catch { /* already closed */ }
    }
  }

  call(action, params = {}, timeoutMs = this.requestTimeoutMs) {
    if (!this._ready || !this.ws || this.ws.readyState !== DefaultWebSocket.OPEN) {
      return Promise.reject(new Error(`OneBot 未连接，无法执行 ${action}`));
    }
    const echo = `e${++this.echoSeq}`;
    return new Promise((resolve, reject) => {
      const timer = setTimeout(() => {
        this.pending.delete(echo);
        reject(new Error(`API 超时: ${action}`));
      }, timeoutMs);
      this.pending.set(echo, { resolve, reject, timer, action });
      try {
        this.ws.send(JSON.stringify({ action, params, echo }));
      } catch {
        clearTimeout(timer);
        this.pending.delete(echo);
        reject(new Error(`发送失败: ${action}`));
      }
    });
  }

  onEvent(handler) {
    this.eventHandlers.add(handler);
    return () => this.eventHandlers.delete(handler);
  }

  onStatus(handler) {
    this.statusHandlers.add(handler);
    return () => this.statusHandlers.delete(handler);
  }

  connect() {
    if (this.stopped) return;
    if (this.reconnectTimer) clearTimeout(this.reconnectTimer);
    this.reconnectTimer = null;
    this.emitStatus('connecting');

    let socket;
    try {
      socket = new this.WebSocketImpl(this.buildUrl());
    } catch {
      this.scheduleReconnect();
      return;
    }
    this.ws = socket;

    socket.addEventListener('open', () => {
      if (this.stopped) return;
      this._ready = true;
      this.emitStatus('ready');
      this.startResolve?.();
      this.startResolve = null;
    });

    socket.addEventListener('message', (event) => {
      let data;
      try {
        data = JSON.parse(typeof event.data === 'string' ? event.data : String(event.data));
      } catch {
        return;
      }
      if (data.echo && this.pending.has(data.echo)) {
        const pending = this.pending.get(data.echo);
        this.pending.delete(data.echo);
        clearTimeout(pending.timer);
        if (data.status === 'ok' || data.retcode === 0) {
          pending.resolve(data.data);
        } else {
          pending.reject(new Error(data.message || data.wording || `API 失败: ${pending.action}`));
        }
        return;
      }
      for (const handler of this.eventHandlers) {
        try { handler(data); } catch { /* event handlers cannot break the client */ }
      }
    });

    socket.addEventListener('close', () => {
      this._ready = false;
      this.rejectPending('OneBot 连接已断开');
      this.ws = null;
      this.emitStatus('closed');
      this.scheduleReconnect();
    });

    socket.addEventListener('error', () => {
      this.emitStatus('error');
    });
  }

  scheduleReconnect() {
    if (this.stopped || this.reconnectTimer) return;
    this.reconnectTimer = setTimeout(() => {
      this.reconnectTimer = null;
      this.connect();
    }, this.reconnectMs);
  }

  buildUrl() {
    if (!this.token) return this.url;
    try {
      const url = new URL(this.url);
      url.searchParams.set('access_token', this.token);
      return url.toString();
    } catch {
      const separator = this.url.includes('?') ? '&' : '?';
      return `${this.url}${separator}access_token=${encodeURIComponent(this.token)}`;
    }
  }

  rejectPending(reason) {
    for (const pending of this.pending.values()) {
      clearTimeout(pending.timer);
      pending.reject(new Error(reason));
    }
    this.pending.clear();
  }

  emitStatus(state) {
    for (const handler of this.statusHandlers) {
      try { handler({ state, at: Date.now() }); } catch { /* status handlers are isolated */ }
    }
  }
}
