#!/usr/bin/env node
'use strict';

/**
 * 信息总结智能体 —— 后端
 *
 * 1) 连接 OneBot v11 正向 WebSocket（NapCat / SnowLuma 等），收取群/私聊消息并落盘
 * 2) 规则引擎把消息拆成「待办」与「通知」
 * 3) 提供 REST API，并托管前端静态资源（PC / 安卓 同一套页面）
 *
 * 依赖：无。Node 22+（使用内置全局 WebSocket）
 */

const http = require('http');
const fs = require('fs');
const os = require('os');
const path = require('path');
const { renderMessage } = require('./lib/onebot.js');
const { analyze } = require('./lib/analyzer.js');
const { summarizeWithWorkBuddy } = require('./lib/workbuddy.js');
const { launchGateway, findLauncher, canConnect } = require('./lib/napcat-launcher.js');
const { bootstrapStatus } = require('./lib/bootstrap.js');
const { detectGateway, resolveGateway, scanGatewayCandidates, publicGateway } = require('./lib/gateway.js');
const { calendarDateForItem } = require('./lib/calendar-item-date.js');

const ROOT = __dirname;
const PUBLIC_DIR = path.join(ROOT, 'public');
const DATA_DIR = process.env.DATA_DIR || path.join(ROOT, 'data');
const DB_FILE = path.join(DATA_DIR, 'db.json');
const SETTINGS_FILE = path.join(DATA_DIR, 'settings.json');
let appSettings = {
  gatewayRoot: process.env.ONEBOT_ROOT || process.env.NAPCAT_ROOT || 'D:\\NapCat.Shell',
  napcatRoot: process.env.NAPCAT_ROOT || 'D:\\NapCat.Shell',
};

function loadSettings() {
  try {
    const parsed = JSON.parse(fs.readFileSync(SETTINGS_FILE, 'utf8').replace(/^\uFEFF/, ''));
    if (!parsed) return;
    if (typeof parsed.gatewayRoot === 'string' && parsed.gatewayRoot.trim()) appSettings.gatewayRoot = parsed.gatewayRoot.trim();
    if (typeof parsed.snowlumaRoot === 'string' && parsed.snowlumaRoot.trim() && !parsed.gatewayRoot) appSettings.gatewayRoot = parsed.snowlumaRoot.trim();
    if (typeof parsed.napcatRoot === 'string' && parsed.napcatRoot.trim()) appSettings.napcatRoot = parsed.napcatRoot.trim();
    if (!parsed.gatewayRoot && appSettings.napcatRoot) appSettings.gatewayRoot = appSettings.napcatRoot;
  } catch { }
}

function saveSettings() {
  fs.mkdirSync(DATA_DIR, { recursive: true });
  fs.writeFileSync(SETTINGS_FILE, JSON.stringify(appSettings, null, 2), 'utf8');
}

loadSettings();

let currentGateway = null;
let WS_URL = process.env.ONEBOT_WS || process.env.NAPCAT_WS || 'ws://127.0.0.1:3001';
let TOKEN = process.env.ONEBOT_TOKEN || process.env.NAPCAT_TOKEN || '';
const PORT = Number(process.env.PORT || 8790);
const HOST = process.env.HOST || '127.0.0.1';

const MAX_MESSAGES = 3000;
const MAX_ITEMS = 1000;
const RECONNECT_MS = 5000;
const API_TIMEOUT = 15000;

const log = (...a) => console.error('[app]', ...a);

/* ---------------- 存储 ---------------- */

const db = {
  messages: [],
  todos: [],
  notices: [],
  meta: { selfId: null, self: null, groups: [], friends: [] },
};

function loadDB() {
  try {
    const raw = fs.readFileSync(DB_FILE, 'utf8');
    const parsed = JSON.parse(raw);
    db.messages = Array.isArray(parsed.messages) ? parsed.messages : [];
    db.todos = Array.isArray(parsed.todos) ? parsed.todos : [];
    db.notices = Array.isArray(parsed.notices) ? parsed.notices : [];
    db.meta = Object.assign(db.meta, parsed.meta || {});
    log(`已载入 ${db.messages.length} 条消息 / ${db.todos.length} 待办 / ${db.notices.length} 通知`);
  } catch (e) {
    log('无历史数据，从空库开始');
  }
}

let saveTimer = null;
function save(force) {
  if (saveTimer && !force) return;
  const doSave = () => {
    saveTimer = null;
    try {
      fs.mkdirSync(DATA_DIR, { recursive: true });
      fs.writeFileSync(DB_FILE, JSON.stringify(db, null, 2), 'utf8');
    } catch (e) {
      log('保存失败:', e.message);
    }
  };
  if (force) doSave();
  else saveTimer = setTimeout(doSave, 400);
}

const uid = () => Date.now().toString(36) + Math.random().toString(36).slice(2, 8);

/* ---------------- OneBot 连接 ---------------- */

const state = { ready: false, ws: null, lastError: null, connectedAt: null };
const pending = new Map();
let echoSeq = 0;
let reconnectTimer = null;
let connecting = false;
let connectionGeneration = 0;

function scheduleReconnect(delay = RECONNECT_MS) {
  if (reconnectTimer) return;
  reconnectTimer = setTimeout(() => {
    reconnectTimer = null;
    connect();
  }, delay);
}

function reconnectNow(delay = 300) {
  connectionGeneration++;
  connecting = false;
  if (reconnectTimer) { clearTimeout(reconnectTimer); reconnectTimer = null; }
  const old = state.ws;
  state.ws = null;
  state.ready = false;
  if (old) { try { old.close(); } catch { } }
  scheduleReconnect(delay);
}

function refreshGateway({ reconnect = false, forceReconnect = false } = {}) {
  const gateway = resolveGateway({ settings: appSettings, env: process.env });
  const nextUrl = gateway?.wsUrl || process.env.ONEBOT_WS || process.env.NAPCAT_WS || 'ws://127.0.0.1:3001';
  const nextToken = gateway?.token || process.env.ONEBOT_TOKEN || process.env.NAPCAT_TOKEN || '';
  const changed = nextUrl !== WS_URL || nextToken !== TOKEN;
  currentGateway = gateway;
  WS_URL = nextUrl;
  TOKEN = nextToken;
  if (reconnect && (forceReconnect || changed)) reconnectNow(forceReconnect ? 300 : 150);
  return gateway;
}

function buildUrl() {
  if (!TOKEN) return WS_URL;
  try {
    const u = new URL(WS_URL);
    u.searchParams.set('access_token', TOKEN);
    return u.toString();
  } catch {
    return WS_URL + (WS_URL.includes('?') ? '&' : '?') + 'access_token=' + encodeURIComponent(TOKEN);
  }
}

function callApi(action, params = {}) {
  if (!state.ready || !state.ws || state.ws.readyState !== 1) throw new Error('OneBot 未连接');
  const echo = 'e' + ++echoSeq;
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => {
      pending.delete(echo);
      reject(new Error('API 超时: ' + action));
    }, API_TIMEOUT);
    pending.set(echo, { resolve, reject, timer });
    state.ws.send(JSON.stringify({ action, params, echo }));
  });
}

function groupName(id) {
  const g = db.meta.groups.find((x) => String(x.group_id) === String(id));
  return g ? g.group_name : '';
}

function handleEvent(e) {
  if (e.post_type !== 'message') return;
  const rec = {
    id: uid(),
    message_id: e.message_id,
    ts: (e.time || Math.floor(Date.now() / 1000)) * 1000,
    type: e.message_type === 'group' ? 'group' : 'private',
    group_id: e.group_id || null,
    group_name: e.group_id ? groupName(e.group_id) : '',
    user_id: e.user_id || null,
    sender: e.sender ? e.sender.card || e.sender.nickname || String(e.user_id) : String(e.user_id || ''),
    text: renderMessage(e.message),
    raw: e.message,
  };
  if (db.messages.some((m) => m.message_id === rec.message_id)) return;
  db.messages.push(rec);
  if (db.messages.length > MAX_MESSAGES) db.messages.splice(0, db.messages.length - MAX_MESSAGES);
  extract(rec);
  save();
}

function extract(rec, origin = 'rule') {
  const out = analyze(
    { text: rec.text, type: rec.type, group_id: rec.group_id, group_name: rec.group_name,
      user_id: rec.user_id, sender: rec.sender, time: rec.ts, message_id: rec.message_id, raw: rec.raw },
    db.meta.selfId
  );
  if (!out) return null;
  const key = `${rec.message_id}::${out.title}`;
  if (out.kind === 'todo') {
    if (db.todos.some((t) => t.dedupe === key)) return null;
    const item = {
      id: uid(), dedupe: key, title: out.title, due: out.due, due_time: out.due_time,
      note: '', done: false, origin, confidence: out.confidence,
      source: out.source, createdAt: Date.now(),
    };
    db.todos.push(item);
    if (db.todos.length > MAX_ITEMS) db.todos.shift();
    return item;
  }
  if (db.notices.some((n) => n.dedupe === key)) return null;
  const item = {
    id: uid(), dedupe: key, title: out.title, body: out.body,
    read: false, origin, confidence: out.confidence,
    source: out.source, createdAt: Date.now(),
  };
  db.notices.push(item);
  if (db.notices.length > MAX_ITEMS) db.notices.shift();
  return item;
}

function connect() {
  if (connecting || (state.ws && (state.ws.readyState === 0 || state.ws.readyState === 1))) return;
  connecting = true;
  const generation = ++connectionGeneration;
  let ws;
  try {
    ws = new WebSocket(buildUrl());
  } catch (err) {
    connecting = false;
    state.lastError = String(err && err.message);
    scheduleReconnect();
    return;
  }
  state.ws = ws;

  ws.addEventListener('open', async () => {
    if (generation !== connectionGeneration) { try { ws.close(); } catch { } return; }
    connecting = false;
    if (reconnectTimer) { clearTimeout(reconnectTimer); reconnectTimer = null; }
    state.ready = true;
    state.connectedAt = Date.now();
    state.lastError = null;
    log('已连接 OneBot 网关:', WS_URL);
    try {
      const [login, groups, friends] = await Promise.all([
        callApi('get_login_info'), callApi('get_group_list'), callApi('get_friend_list'),
      ]);
      db.meta.self = login.data || null;
      db.meta.selfId = (login.data && login.data.user_id) || null;
      db.meta.groups = groups.data || [];
      db.meta.friends = friends.data || [];
      log(`账号 ${db.meta.self && db.meta.self.nickname}(${db.meta.selfId}) | 群 ${db.meta.groups.length} | 好友 ${db.meta.friends.length}`);
      save(true);
    } catch (e) {
      log('初始化拉取失败:', e.message);
    }
  });

  ws.addEventListener('message', (ev) => {
    if (generation !== connectionGeneration) return;
    let data;
    try { data = JSON.parse(typeof ev.data === 'string' ? ev.data : ev.data.toString()); } catch { return; }
    if (data.echo && pending.has(data.echo)) {
      const p = pending.get(data.echo);
      pending.delete(data.echo);
      clearTimeout(p.timer);
      if (data.status === 'ok' || data.retcode === 0) p.resolve({ status: 'ok', data: data.data });
      else p.reject(new Error(data.message || data.wording || 'API 失败'));
      return;
    }
    handleEvent(data);
  });

  ws.addEventListener('close', (ev) => {
    connecting = false;
    if (generation !== connectionGeneration) return;
    state.ready = false;
    if (!state.lastError) state.lastError = `连接关闭 (code ${ev && ev.code != null ? ev.code : 'n/a'})`;
    log('断开：' + state.lastError + '，' + RECONNECT_MS / 1000 + 's 后重连');
    for (const [, p] of pending) { clearTimeout(p.timer); p.reject(new Error('连接已断开')); }
    pending.clear();
    state.ws = null;
    scheduleReconnect();
  });

  ws.addEventListener('error', (e) => {
    if (generation !== connectionGeneration) return;
    state.lastError = e && e.message ? e.message : 'WebSocket 错误';
    if (ws.readyState === 1) return;
    connecting = false;
    state.ready = false;
    if (state.ws === ws) state.ws = null;
    for (const [, p] of pending) { clearTimeout(p.timer); p.reject(new Error('连接已断开')); }
    pending.clear();
    scheduleReconnect();
  });
}
/* ---------------- HTTP ---------------- */

const MIME = {
  '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8', '.json': 'application/json; charset=utf-8',
  '.svg': 'image/svg+xml', '.png': 'image/png', '.ico': 'image/x-icon',
  '.woff2': 'font/woff2', '.webmanifest': 'application/manifest+json',
};

function json(res, code, obj) {
  const body = JSON.stringify(obj);
  res.writeHead(code, { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' });
  res.end(body);
}

function readBody(req) {
  return new Promise((resolve, reject) => {
    let s = '';
    req.on('data', (c) => {
      s += c;
      if (s.length > 2e6) { reject(new Error('请求体过大')); req.destroy(); }
    });
    req.on('end', () => {
      if (!s) return resolve({});
      try { resolve(JSON.parse(s)); } catch { reject(new Error('JSON 解析失败')); }
    });
    req.on('error', reject);
  });
}

function fmtTime(ts) {
  const d = new Date(ts);
  const p = (n) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}`;
}

function serveStatic(req, res, urlPath) {
  let rel = decodeURIComponent(urlPath.split('?')[0]);
  if (rel === '/' || rel === '') rel = '/index.html';
  const full = path.join(PUBLIC_DIR, path.normalize(rel).replace(/^([/\\])+/, ''));
  if (!full.startsWith(PUBLIC_DIR)) { res.writeHead(403); return res.end('forbidden'); }
  fs.readFile(full, (err, buf) => {
    if (err) {
      res.writeHead(404, { 'Content-Type': 'text/plain; charset=utf-8' });
      return res.end('404');
    }
    const ext = path.extname(full).toLowerCase();
    res.writeHead(200, {
      'Content-Type': MIME[ext] || 'application/octet-stream',
      'Cache-Control': ext === '.html' || ext === '.js' || ext === '.css' ? 'no-cache' : 'max-age=3600',
    });
    res.end(buf);
  });
}

function ingestSummaries(b) {
  const added = { todos: 0, notices: 0 };
  for (const t of b.todos || []) {
    if (!t.title) continue;
    const key = `ai::${t.title}::${t.due || ''}`;
    if (db.todos.some((x) => x.dedupe === key)) continue;
    const source = t.source ? { ...t.source } : null;
    if (source && !source.time && source.message_id != null) {
      const original = db.messages.find((m) => String(m.message_id) === String(source.message_id));
      if (original?.ts) source.time = original.ts;
    }
    db.todos.push({
      id: uid(), dedupe: key, title: String(t.title).slice(0, 120),
      due: t.due || null, due_time: t.due_time || null, note: t.note || '',
      done: false, origin: 'workbuddy', confidence: t.confidence != null ? t.confidence : 0.9,
      source, createdAt: Date.now(),
    });
    added.todos++;
  }
  for (const n of b.notices || []) {
    if (!n.title) continue;
    const key = `ai::${n.title}::${(n.body || '').slice(0, 40)}`;
    if (db.notices.some((x) => x.dedupe === key)) continue;
    db.notices.push({
      id: uid(), dedupe: key, title: String(n.title).slice(0, 120), body: n.body || '',
      read: false, origin: 'workbuddy', confidence: n.confidence != null ? n.confidence : 0.9,
      source: n.source || null, createdAt: Date.now(),
    });
    added.notices++;
  }
  save(true);
  return added;
}
async function fetchNapcatHistoryWindow(groups, startAt, endAt) {
  const messages = [];
  const failedGroups = [];
  const seen = new Set();
  for (const group of groups) {
    const groupId = String(group.group_id);
    let cursor = null;
    let groupOk = true;
    for (let pageIndex = 0; pageIndex < 40; pageIndex++) {
      try {
        const params = { group_id: groupId, count: 100 };
        if (cursor) { params.message_seq = String(cursor); params.reverseOrder = true; }
        const response = await callApi('get_group_msg_history', params);
        const page = Array.isArray(response) ? response : (response?.messages || response?.data?.messages || []);
        if (!page.length) break;
        for (const event of page) {
          const key = `${groupId}:${event.message_id}`;
          if (seen.has(key)) continue;
          seen.add(key);
          const sentAt = Number(event.time || 0) * 1000;
          if (sentAt < startAt || sentAt >= endAt) continue;
          const text = renderMessage(event.message);
          const hasCard = Array.isArray(event.message) && event.message.some((segment) => segment.type === 'json' || segment.type === 'xml');
          messages.push({
            messageId: String(event.message_id), sentAt, senderName: event.sender?.card || event.sender?.nickname || String(event.user_id || ''),
            text, groupName: group.group_name, manualOpenHint: hasCard ? '需打开 QQ 或原应用查看卡片内容' : null,
          });
        }
        const oldest = page.reduce((value, item) => !value || Number(item.time || 0) < Number(value.time || 0) ? item : value, null);
        if (!oldest || Number(oldest.time || 0) * 1000 < startAt || page.length < 100) break;
        const next = oldest.message_seq ?? oldest.message_id;
        if (!next || String(next) === String(cursor)) break;
        cursor = String(next);
      } catch (error) {
        groupOk = false;
        break;
      }
    }
    if (!groupOk) failedGroups.push(group.group_name);
  }
  return { messages, failedGroups };
}
async function route(req, res) {
  const url = req.url || '/';
  const urlPath = url.split('?')[0];
  const q = new URLSearchParams(url.split('?')[1] || '');

  if (!urlPath.startsWith('/api/')) return serveStatic(req, res, url);

  try {
    if (req.method === 'GET' && urlPath === '/api/state') {
      const gateway = publicGateway(currentGateway);
      return json(res, 200, {
        gateway: { ...(gateway || {}), connected: state.ready, url: WS_URL, lastError: state.lastError,
          connectedAt: state.connectedAt ? fmtTime(state.connectedAt) : null },
        napcat: { connected: state.ready, url: WS_URL, lastError: state.lastError,
          connectedAt: state.connectedAt ? fmtTime(state.connectedAt) : null },
        self: db.meta.self, selfId: db.meta.selfId,
        groups: db.meta.groups.map((g) => ({ group_id: g.group_id, group_name: g.group_name, member_count: g.member_count })),
        counts: { messages: db.messages.length, todos: db.todos.length, notices: db.notices.length },
      });
    }

    if (req.method === 'GET' && urlPath === '/api/todos') {
      let list = db.todos.slice();
      if (q.get('date')) list = list.filter((t) => t.due === q.get('date'));
      if (q.get('undone') === '1') list = list.filter((t) => !t.done);
      list.sort((a, b) => {
        if (a.done !== b.done) return a.done ? 1 : -1;
        const ad = a.due || '9999-99-99';
        const bd = b.due || '9999-99-99';
        if (ad !== bd) return ad < bd ? -1 : 1;
        return b.createdAt - a.createdAt;
      });
      return json(res, 200, { todos: list });
    }

    if (req.method === 'POST' && urlPath === '/api/todos/reset-done') {
      for (const todo of db.todos) {
        todo.done = false;
        todo.doneAt = null;
      }
      save(true);
      return json(res, 200, { ok: true, count: db.todos.length });
    }

    if (req.method === 'POST' && urlPath === '/api/todos') {
      const b = await readBody(req);
      if (!b.title) return json(res, 400, { error: '缺少 title' });
      const item = {
        id: uid(), dedupe: null, title: String(b.title).slice(0, 120),
        due: b.due || null, due_time: b.due_time || null, note: b.note || '',
        done: false, origin: 'manual', confidence: 1, source: null, createdAt: Date.now(),
      };
      db.todos.push(item);
      save();
      return json(res, 200, { todo: item });
    }

    let m = urlPath.match(/^\/api\/todos\/([\w-]+)$/);
    if (m) {
      const item = db.todos.find((t) => t.id === m[1]);
      if (!item) return json(res, 404, { error: '不存在' });
      if (req.method === 'PATCH') {
        const b = await readBody(req);
        const wasDone = item.done;
        for (const k of ['title', 'due', 'due_time', 'note', 'done']) if (k in b) item[k] = b[k];
        if ('done' in b) item.doneAt = item.done ? (wasDone ? item.doneAt || Date.now() : Date.now()) : null;
        save();
        return json(res, 200, { todo: item });
      }
      if (req.method === 'DELETE') {
        db.todos = db.todos.filter((t) => t.id !== m[1]);
        save();
        return json(res, 200, { ok: true });
      }
    }

    if (req.method === 'GET' && urlPath === '/api/notices') {
      let list = db.notices.slice();
      if (q.get('unread') === '1') list = list.filter((n) => !n.read);
      list.sort((a, b) => b.createdAt - a.createdAt);
      return json(res, 200, { notices: list.slice(0, Number(q.get('limit') || 300)) });
    }

    if (req.method === 'POST' && urlPath === '/api/notices/reset-unread') {
      for (const notice of db.notices) {
        notice.read = false;
        notice.readAt = null;
      }
      save(true);
      return json(res, 200, { ok: true, count: db.notices.length });
    }
    m = urlPath.match(/^\/api\/notices\/([\w-]+)$/);
    if (m) {
      const item = db.notices.find((n) => n.id === m[1]);
      if (!item) return json(res, 404, { error: '不存在' });
      if (req.method === 'PATCH') {
        const b = await readBody(req);
        if ('read' in b) {
          item.read = !!b.read;
          item.readAt = item.read ? Date.now() : null;
        }
        save();
        return json(res, 200, { notice: item });
      }
      if (req.method === 'DELETE') {
        db.notices = db.notices.filter((n) => n.id !== m[1]);
        save();
        return json(res, 200, { ok: true });
      }
    }

    if (req.method === 'GET' && urlPath === '/api/messages') {
      let list = db.messages.slice();
      if (q.get('group_id')) list = list.filter((x) => String(x.group_id) === String(q.get('group_id')));
      if (q.get('q')) list = list.filter((x) => x.text.includes(q.get('q')));
      return json(res, 200, { messages: list.slice(-Number(q.get('limit') || 200)).reverse() });
    }

    if (req.method === 'GET' && urlPath === '/api/calendar') {
      const now = new Date();
      const year = Number(q.get('year') || now.getFullYear());
      const month = Number(q.get('month') || now.getMonth() + 1);
      const prefix = `${year}-${String(month).padStart(2, '0')}-`;
      const days = {};
      const put = (date, bucket, item) => {
        if (!date || !date.startsWith(prefix)) return;
        (days[date] = days[date] || { todos: [], notices: [] })[bucket].push(item);
      };
      for (const t of db.todos) put(calendarDateForItem(t), 'todos', t);
      for (const n of db.notices) {
        const d = new Date(n.source ? n.source.time : n.createdAt);
        const p = (x) => String(x).padStart(2, '0');
        put(`${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`, 'notices', n);
      }
      return json(res, 200, { year, month, days });
    }

    if (req.method === 'POST' && urlPath === '/api/ingest') {
      const b = await readBody(req);
      const added = ingestSummaries(b);
      return json(res, 200, { ok: true, added });
    }

    if (req.method === 'POST' && urlPath === '/api/workbuddy/summarize') {
      const body = await readBody(req);
      const days = [1, 3, 7].includes(Number(body.days)) ? Number(body.days) : 3;
      const result = await summarizeWithWorkBuddy({ days, historyProvider: { groups: async () => db.meta.groups, messages: fetchNapcatHistoryWindow } });
      const payload = {
        todos: result.todos.map((item) => ({
          title: item.title,
          due: item.deadline ? String(item.deadline).slice(0, 10) : null,
          due_time: item.deadline && String(item.deadline).length > 10 ? item.deadline : null,
          note: item.detail || '',
          confidence: 0.9,
          source: { group_name: item.group_name, message_id: item.source_message_ids[0], time: item.source_time || null },
        })),
        notices: result.notices.map((item) => ({
          title: item.title,
          body: item.body || '',
          confidence: 0.9,
          source: { group_name: item.group_name, message_id: item.source_message_ids[0], time: item.source_time || null },
        })),
      };
      if (result.coverage.failedGroups.length) {
        payload.notices.push({
          title: `${result.coverage.failedGroups.length} 个群未能读取历史`,
          body: `${result.coverage.failedGroups.join('、')} 未包含在本次 WorkBuddy 总结中，请稍后重试。`,
          confidence: 1,
        });
      }
      const added = ingestSummaries(payload);
      return json(res, 200, { ok: true, added, coverage: result.coverage });
    }
    if (req.method === 'GET' && urlPath === '/api/bootstrap/status') {
      const gateway = currentGateway || resolveGateway({ settings: appSettings, env: process.env });
      const launcher = gateway?.launcher || findLauncher(gateway?.root || appSettings.gatewayRoot);
      const wsPort = Number(gateway?.wsPort) || 3001;
      let webuiPort = 0;
      try { webuiPort = Number(new URL(gateway?.webuiUrl || '').port) || 0; } catch { }
      const port3001 = await canConnect(wsPort);
      const webuiUp = webuiPort ? await canConnect(webuiPort) : false;
      const port6099 = await canConnect(6099);
      const qqLoggedIn = state.ready && Boolean(db.meta.self);
      return json(res, 200, {
        brand: { name: '连小理日报', subtitle: '大连理工大学 · 群消息智能整理', motto: '海纳百川 自强不息 厚德笃学 知行合一' },
        state: bootstrapStatus({
          root: gateway?.root || appSettings.gatewayRoot, launcher, port3001, port6099, qqLoggedIn,
          gateway, webuiUp, connectionReady: state.ready,
        }),
        gateway: publicGateway(gateway),
        root: gateway?.root || appSettings.gatewayRoot, launcher, port3001, port6099, qqLoggedIn,
        wsPort, webuiUp,
        tokenMatches: Boolean(gateway?.token) && gateway.token === TOKEN,
        downloadUrl: 'https://napneko.github.io/guide/napcat',
      });
    }

    if (req.method === 'POST' && urlPath === '/api/bootstrap/scan') {
      const result = scanGatewayCandidates({
        savedRoot: appSettings.gatewayRoot || appSettings.napcatRoot,
        env: process.env, homeDir: process.env.USERPROFILE,
      });
      const selected = result.gateway;
      if (selected && selected.root !== appSettings.gatewayRoot) {
        appSettings.gatewayRoot = selected.root;
        if (selected.type === 'napcat') appSettings.napcatRoot = selected.root;
        saveSettings();
        refreshGateway({ reconnect: true });
      }
      return json(res, 200, {
        ok: true,
        selectedRoot: selected?.root || null,
        gateway: publicGateway(selected),
        candidates: result.candidates.map(publicGateway),
      });
    }

    if (req.method === 'POST' && urlPath === '/api/bootstrap/import') {
      const body = await readBody(req);
      const root = String(body.gatewayRoot || body.root || body.napcatRoot || '').trim();
      if (!root || !fs.existsSync(root) || !fs.statSync(root).isDirectory()) return json(res, 400, { error: '网关目录不存在' });
      const gateway = detectGateway(root);
      const launcher = gateway?.launcher || findLauncher(root);
      if (!gateway && !launcher) return json(res, 400, { error: '目录里找不到 NapCat 或 SnowLuma 的 OneBot 配置' });
      appSettings.gatewayRoot = root;
      if (gateway?.type === 'napcat' || (!gateway && launcher)) appSettings.napcatRoot = root;
      saveSettings();
      refreshGateway({ reconnect: true, forceReconnect: true });
      return json(res, 200, { ok: true, root, launcher, gateway: publicGateway(gateway) });
    }
    if (req.method === 'GET' && urlPath === '/api/settings') {
      const gateway = currentGateway || resolveGateway({ settings: appSettings, env: process.env });
      return json(res, 200, {
        ok: true,
        gatewayRoot: appSettings.gatewayRoot,
        napcatRoot: appSettings.napcatRoot,
        launcher: gateway?.launcher || findLauncher(appSettings.gatewayRoot),
        gateway: publicGateway(gateway),
      });
    }

    if (req.method === 'POST' && urlPath === '/api/settings') {
      const body = await readBody(req);
      const root = String(body.gatewayRoot || body.napcatRoot || body.root || '').trim();
      if (!root || !fs.existsSync(root) || !fs.statSync(root).isDirectory()) {
        return json(res, 400, { error: '网关目录不存在' });
      }
      const gateway = detectGateway(root);
      const launcher = gateway?.launcher || findLauncher(root);
      if (!gateway && !launcher) return json(res, 400, { error: '目录里找不到 NapCat 或 SnowLuma 的 OneBot 配置' });
      appSettings.gatewayRoot = root;
      if (gateway?.type === 'napcat' || (!gateway && launcher)) appSettings.napcatRoot = root;
      saveSettings();
      refreshGateway({ reconnect: true, forceReconnect: true });
      return json(res, 200, {
        ok: true, gatewayRoot: root, napcatRoot: appSettings.napcatRoot, launcher,
        gateway: publicGateway(gateway), tokenUpdated: Boolean(gateway?.token) && gateway.token === TOKEN,
      });
    }
    if (req.method === 'POST' && urlPath === '/api/napcat/start') {
      const gateway = currentGateway || resolveGateway({ settings: appSettings, env: process.env });
      if (!gateway) return json(res, 400, { error: '未找到 OneBot 网关，请先在设置中填写网关目录' });
      const result = await launchGateway({ gateway });
      refreshGateway({ reconnect: true });
      return json(res, 200, { ok: true, ...result, gateway: publicGateway(gateway) });
    }
    if (req.method === 'POST' && urlPath === '/api/maintenance/backfill-groups') {
      const bridgeConfigPath = path.join(process.env.LOCALAPPDATA || '', 'GroupBriefBridge', 'bridge-config.json');
      const bridgeToken = JSON.parse(fs.readFileSync(bridgeConfigPath, 'utf8')).bridgeToken;
      const headers = { Authorization: `Bearer ${bridgeToken}` };
      const groups = (await (await fetch('http://127.0.0.1:8787/api/v1/groups', { headers })).json()).groups || [];
      const end = Date.now(), start = end - 7 * 24 * 60 * 60 * 1000;
      const idToGroup = new Map();
      for (const group of groups) {
        const q = new URLSearchParams({ group_id: String(group.group_id), start_at: String(start), end_at: String(end), limit: '2000' });
        try {
          const data = await (await fetch(`http://127.0.0.1:8787/api/v1/messages?${q}`, { headers })).json();
          for (const message of data.messages || []) idToGroup.set(String(message.messageId), group.group_name);
        } catch { }
      }
      let changed = 0;
      for (const item of [...db.todos, ...db.notices]) {
        const id = item.source && item.source.message_id != null ? String(item.source.message_id) : '';
        if (id && idToGroup.has(id) && item.source.group_name !== idToGroup.get(id)) {
          item.source.group_name = idToGroup.get(id);
          changed++;
        }
      }
      save(true);
      return json(res, 200, { ok: true, changed });
    }
    if (req.method === 'POST' && urlPath === '/api/rescan') {
      const since = Number((await readBody(req)).since_minutes || 720);
      const cut = Date.now() - since * 60000;
      let n = 0;
      for (const msg of db.messages) if (msg.ts >= cut && extract(msg)) n++;
      save(true);
      return json(res, 200, { ok: true, added: n });
    }

    return json(res, 404, { error: '未知接口' });
  } catch (e) {
    return json(res, 500, { error: String(e.message || e) });
  }
}

/* ---------------- 启动 ---------------- */

function lanAddresses() {
  const out = [];
  for (const list of Object.values(os.networkInterfaces())) {
    for (const ni of list || []) {
      if (ni.family === 'IPv4' && !ni.internal) out.push(ni.address);
    }
  }
  return out;
}

loadDB();
const server = http.createServer((req, res) => {
  route(req, res).catch((e) => json(res, 500, { error: String(e.message || e) }));
});
server.listen(PORT, HOST, () => {
  log('服务已启动');
  log(`  本机访问:  http://127.0.0.1:${PORT}`);
  if (HOST === '0.0.0.0' || HOST === '::') {
    for (const ip of lanAddresses()) log(`  局域网访问: http://${ip}:${PORT}   (手机/平板用这个)`);
  }
  if (!TOKEN) log('  警告: 未配置 OneBot token；请检查网关配置或 ONEBOT_TOKEN');
});
refreshGateway();
connect();

process.on('SIGINT', () => { save(true); process.exit(0); });
process.on('exit', () => save(true));
