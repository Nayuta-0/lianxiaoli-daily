import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { mkdtemp, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import path from 'node:path';
import { openStore } from '../src/store/database.js';
import { createBridgeServer } from '../src/http/server.js';

function raw(groupId, id, time, message) {
  return {
    post_type: 'message', message_type: 'group', group_id: Number(groupId),
    message_id: Number(id), message_seq: Number(id), time,
    sender: { user_id: 9, nickname: '发送者' }, message,
  };
}

test('syncs three groups, caches an image, stores a summary, and serves it', async (t) => {
  const dir = await mkdtemp(path.join(tmpdir(), 'groupbrief-e2e-'));
  const mediaRoot = path.join(dir, 'media');
  const imageServer = http.createServer((req, res) => {
    res.writeHead(200, { 'content-type': 'image/png' });
    res.end(Buffer.from('image'));
  });
  await new Promise((resolve) => imageServer.listen(0, '127.0.0.1', resolve));
  const imageUrl = `http://127.0.0.1:${imageServer.address().port}/a.png`;

  const histories = {
    1: [
      raw(1, 101, 1, [{ type: 'text', data: { text: '群一通知' } }]),
      raw(1, 102, 2, [{ type: 'image', data: { url: imageUrl } }]),
      raw(1, 103, 3, [{ type: 'json', data: { data: '{"meta":{"news":{"title":"招新通知"}}}' } }]),
    ],
    2: [raw(2, 201, 2, [{ type: 'text', data: { text: '群二通知' } }])],
    3: [raw(3, 301, 3, [{ type: 'text', data: { text: '群三通知' } }])],
  };
  const onebot = {
    ready: true,
    call: async (action, params) => {
      if (action === 'get_login_info') return { user_id: 2257324694, nickname: '。' };
      if (action === 'get_group_msg_history') return { messages: histories[String(params.group_id)] || [] };
      throw new Error(`unexpected action ${action}`);
    },
  };
  const store = openStore(path.join(dir, 'bridge.sqlite'));
  store.upsertGroups([
    { group_id: '1', group_name: '群一', member_count: 3 },
    { group_id: '2', group_name: '群二', member_count: 3 },
    { group_id: '3', group_name: '群三', member_count: 3 },
  ]);
  const server = createBridgeServer({ store, onebot, token: 'token', mediaRoot, port: 0 });
  t.after(async () => {
    await server.close().catch(() => {});
    store.close();
    await new Promise((resolve) => imageServer.close(resolve));
    await rm(dir, { recursive: true, force: true });
  });
  const url = await server.listen();
  const headers = { authorization: 'Bearer token', 'content-type': 'application/json' };

  const sync = await fetch(`${url}/api/v1/sync`, {
    method: 'POST', headers,
    body: JSON.stringify({ group_ids: ['1', '2', '3'], start_at: 0, end_at: 999999 }),
  });
  assert.equal(sync.status, 200);
  const syncBody = await sync.json();
  assert.equal(syncBody.groups.length, 3);
  assert.deepEqual(syncBody.groups.map((group) => group.stop_reason), ['no_more', 'no_more', 'no_more']);

  const groupOne = await (await fetch(`${url}/api/v1/messages?group_id=1&start_at=0&end_at=999999`, { headers })).json();
  assert.equal(groupOne.messages.length, 3);
  assert.equal(groupOne.messages[1].attachments[0].status, 'ready');
  assert.equal(groupOne.messages[2].text, '[卡片消息:招新通知]');
  assert.match(groupOne.messages[2].manualOpenHint, /QQ/);

  const summary = {
    report_date: '2026-10-22',
    todos: [{ category: 'todo', title: '周五前提交报名表', source_message_ids: ['101'], group_id: '1' }],
    notices: [{ category: 'important_notice', title: '群二发布重要通知', source_message_ids: ['201'], group_id: '2' }],
    questions: [], worth_reading: [], incomplete_fields: [],
  };
  const saved = await fetch(`${url}/api/v1/summaries`, { method: 'POST', headers, body: JSON.stringify(summary) });
  assert.equal(saved.status, 200);
  const listed = await (await fetch(`${url}/api/v1/summaries?date=2026-10-22`, { headers })).json();
  assert.equal(listed.summaries.length, 1);

  // cleanup is registered with t.after
});
