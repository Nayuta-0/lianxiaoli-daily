import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { spawn } from 'node:child_process';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const serverFile = path.resolve(here, '..', 'server.js');

function fakeBridge() {
  const requests = [];
  const server = http.createServer(async (req, res) => {
    let body = '';
    for await (const chunk of req) body += chunk;
    requests.push({ url: req.url, auth: req.headers.authorization, body });
    res.setHeader('content-type', 'application/json');
    if (req.url.startsWith('/api/v1/status')) return res.end(JSON.stringify({ napcat: { connected: true }, qq: { loggedIn: true } }));
    if (req.url.startsWith('/api/v1/groups')) return res.end(JSON.stringify({ groups: [{ group_id: '1', group_name: '测试群' }] }));
    if (req.url.startsWith('/api/v1/summaries')) {
      if (body.includes('小明')) { res.statusCode = 400; return res.end(JSON.stringify({ error: { code: 'SUMMARY_INVALID', message: 'name only' } })); }
      return res.end(JSON.stringify({ ok: true }));
    }
    res.statusCode = 404;
    res.end(JSON.stringify({ error: { code: 'NOT_FOUND', message: 'not found' } }));
  });
  return new Promise((resolve) => server.listen(0, '127.0.0.1', () => resolve({ server, requests, url: `http://127.0.0.1:${server.address().port}` })));
}

function startMcp(url) {
  const child = spawn(process.execPath, [serverFile], {
    env: { ...process.env, BRIDGE_URL: url, BRIDGE_TOKEN: 'test-token' },
    stdio: ['pipe', 'pipe', 'pipe'],
  });
  let buffer = '';
  let seq = 0;
  const pending = new Map();
  child.stdout.on('data', (chunk) => {
    buffer += chunk;
    let index;
    while ((index = buffer.indexOf('\n')) >= 0) {
      const line = buffer.slice(0, index).trim();
      buffer = buffer.slice(index + 1);
      if (!line) continue;
      const message = JSON.parse(line);
      const resolve = pending.get(message.id);
      if (resolve) { pending.delete(message.id); resolve(message); }
    }
  });
  return {
    child,
    rpc(method, params = {}) {
      const id = ++seq;
      return new Promise((resolve, reject) => {
        const timer = setTimeout(() => reject(new Error(`RPC timeout: ${method}`)), 5000);
        pending.set(id, (message) => { clearTimeout(timer); resolve(message); });
        child.stdin.write(JSON.stringify({ jsonrpc: '2.0', id, method, params }) + '\n');
      });
    },
  };
}

test('lists tools and forwards bridge requests with bearer auth', async () => {
  const bridge = await fakeBridge();
  const mcp = startMcp(bridge.url);
  await mcp.rpc('initialize', { protocolVersion: '2024-11-05', capabilities: {}, clientInfo: { name: 'test', version: '1' } });
  const tools = await mcp.rpc('tools/list');
  assert.deepEqual(tools.result.tools.map((tool) => tool.name).sort(), [
    'groupbrief_get_window', 'groupbrief_list_groups', 'groupbrief_status',
    'groupbrief_submit_summary', 'groupbrief_sync_window',
  ]);
  const groups = await mcp.rpc('tools/call', { name: 'groupbrief_list_groups', arguments: {} });
  assert.equal(JSON.parse(groups.result.content[0].text).groups[0].group_name, '测试群');
  assert.equal(bridge.requests.at(-1).auth, 'Bearer test-token');
  mcp.child.kill();
  await new Promise((resolve) => bridge.server.close(resolve));
});

test('returns an MCP tool error for an invalid summary', async () => {
  const bridge = await fakeBridge();
  const mcp = startMcp(bridge.url);
  await mcp.rpc('initialize', { protocolVersion: '2024-11-05', capabilities: {}, clientInfo: { name: 'test', version: '1' } });
  const result = await mcp.rpc('tools/call', {
    name: 'groupbrief_submit_summary',
    arguments: { todos: [{ title: '小明', source_message_ids: [] }] },
  });
  assert.equal(result.result.isError, true);
  assert.match(result.result.content[0].text, /SUMMARY_INVALID|name only|错误/i);
  mcp.child.kill();
  await new Promise((resolve) => bridge.server.close(resolve));
});
