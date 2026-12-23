const BRIDGE_URL = (process.env.BRIDGE_URL || 'http://127.0.0.1:8787').replace(/\/+$/, '');
const BRIDGE_TOKEN = process.env.BRIDGE_TOKEN || '';

const TOOLS = [
  {
    name: 'groupbrief_status',
    description: '查看 GroupBrief Bridge、OneBot 网关、QQ 登录状态和群数量。',
    inputSchema: { type: 'object', properties: {}, required: [] },
  },
  {
    name: 'groupbrief_list_groups',
    description: '列出 OneBot 账号可访问且已同步到 Bridge 的 QQ 群。',
    inputSchema: { type: 'object', properties: {}, required: [] },
  },
  {
    name: 'groupbrief_get_window',
    description: '读取指定群在指定时间窗内的消息、图片附件和卡片提示。',
    inputSchema: {
      type: 'object',
      properties: {
        group_ids: { type: 'array', items: { type: 'string' } },
        start_at: { type: 'number', description: 'Unix 毫秒，包含' },
        end_at: { type: 'number', description: 'Unix 毫秒，不包含' },
        limit: { type: 'number', description: '单群最多消息数，默认 500' },
      },
      required: ['group_ids', 'start_at', 'end_at'],
    },
  },
  {
    name: 'groupbrief_sync_window',
    description: '从 OneBot 网关同步指定群和时间窗；QQ 未登录时会返回错误。',
    inputSchema: {
      type: 'object',
      properties: {
        group_ids: { type: 'array', items: { type: 'string' } },
        start_at: { type: 'number' },
        end_at: { type: 'number' },
      },
      required: ['group_ids', 'start_at', 'end_at'],
    },
  },
  {
    name: 'groupbrief_submit_summary',
    description: '提交 WorkBuddy 生成的四类结构化总结。每个条目必须带来源消息 ID。',
    inputSchema: {
      type: 'object',
      properties: {
        report_date: { type: 'string' },
        todos: { type: 'array', items: { type: 'object' } },
        notices: { type: 'array', items: { type: 'object' } },
        questions: { type: 'array', items: { type: 'object' } },
        worth_reading: { type: 'array', items: { type: 'object' } },
        incomplete_fields: { type: 'array', items: { type: 'string' } },
      },
      required: ['todos', 'notices', 'questions', 'worth_reading'],
    },
  },
];

class BridgeError extends Error {
  constructor(status, payload) {
    const error = payload?.error || {};
    super(`${error.code || 'BRIDGE_ERROR'}: ${error.message || `HTTP ${status}`}`);
    this.status = status;
  }
}

async function bridge(pathname, options = {}) {
  if (!BRIDGE_TOKEN) throw new Error('BRIDGE_TOKEN is not configured');
  const response = await fetch(`${BRIDGE_URL}${pathname}`, {
    ...options,
    headers: {
      authorization: `Bearer ${BRIDGE_TOKEN}`,
      'content-type': 'application/json',
      ...(options.headers || {}),
    },
  });
  const payload = await response.json().catch(() => ({}));
  if (!response.ok) throw new BridgeError(response.status, payload);
  return payload;
}

async function handleTool(name, args = {}) {
  switch (name) {
    case 'groupbrief_status':
      return bridge('/api/v1/status');
    case 'groupbrief_list_groups':
      return bridge('/api/v1/groups');
    case 'groupbrief_get_window': {
      const groupIds = Array.isArray(args.group_ids) ? args.group_ids.map(String) : [];
      const startAt = Number(args.start_at);
      const endAt = Number(args.end_at);
      if (!groupIds.length || !Number.isFinite(startAt) || !Number.isFinite(endAt)) {
        throw new Error('group_ids, start_at and end_at are required');
      }
      const limit = Number(args.limit || 500);
      const groups = [];
      for (const groupId of groupIds) {
        const query = new URLSearchParams({
          group_id: groupId, start_at: String(startAt), end_at: String(endAt), limit: String(limit),
        });
        groups.push(await bridge(`/api/v1/messages?${query}`));
      }
      return { start_at: startAt, end_at: endAt, groups };
    }
    case 'groupbrief_sync_window':
      return bridge('/api/v1/sync', {
        method: 'POST',
        body: JSON.stringify({
          group_ids: args.group_ids, start_at: args.start_at, end_at: args.end_at,
        }),
      });
    case 'groupbrief_submit_summary':
      return bridge('/api/v1/summaries', { method: 'POST', body: JSON.stringify(args) });
    default:
      throw new Error(`unknown tool: ${name}`);
  }
}

function send(message) {
  process.stdout.write(JSON.stringify(message) + '\n');
}

async function onRequest(request) {
  const { id, method, params = {} } = request;
  if (method === 'initialize') {
    return send({
      jsonrpc: '2.0', id,
      result: {
        protocolVersion: '2024-11-05',
        capabilities: { tools: {} },
        serverInfo: { name: 'groupbrief-workbuddy', version: '0.1.0' },
      },
    });
  }
  if (method === 'tools/list') return send({ jsonrpc: '2.0', id, result: { tools: TOOLS } });
  if (method === 'ping') return send({ jsonrpc: '2.0', id, result: {} });
  if (method === 'tools/call') {
    try {
      const output = await handleTool(params.name, params.arguments || {});
      return send({
        jsonrpc: '2.0', id,
        result: { content: [{ type: 'text', text: JSON.stringify(output, null, 2) }] },
      });
    } catch (error) {
      return send({
        jsonrpc: '2.0', id,
        result: { content: [{ type: 'text', text: `错误: ${error?.message || error}` }], isError: true },
      });
    }
  }
  if (method?.startsWith('notifications/')) return;
  send({ jsonrpc: '2.0', id, error: { code: -32601, message: `unsupported method: ${method}` } });
}

let buffer = '';
process.stdin.setEncoding('utf8');
process.stdin.on('data', (chunk) => {
  buffer += chunk;
  let index;
  while ((index = buffer.indexOf('\n')) >= 0) {
    const line = buffer.slice(0, index).trim();
    buffer = buffer.slice(index + 1);
    if (!line) continue;
    let request;
    try { request = JSON.parse(line); } catch { continue; }
    void onRequest(request).catch((error) => {
      if (request.id != null) send({ jsonrpc: '2.0', id: request.id, error: { code: -32000, message: String(error) } });
    });
  }
});
