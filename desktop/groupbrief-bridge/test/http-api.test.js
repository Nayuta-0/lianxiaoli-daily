import test from 'node:test';
import assert from 'node:assert/strict';
import { mkdtemp, mkdir, writeFile, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import path from 'node:path';
import { createBridgeServer } from '../src/http/server.js';

function message(id = '10') {
  return {
    groupId: '1', groupName: '测试群', messageId: id, sentAt: 1000,
    senderId: '2', senderName: '小明', text: '消息', segments: [],
    attachments: [], messageType: 'group', manualOpenHint: null,
  };
}

async function fixture({ loggedIn = true } = {}) {
  const dir = await mkdtemp(path.join(tmpdir(), 'groupbrief-http-'));
  const mediaRoot = path.join(dir, 'media');
  await mkdir(mediaRoot, { recursive: true });
  const saved = [];
  const summaries = [];
  const syncCalls = [];
  const store = {
    listGroups: () => [{ group_id: '1', group_name: '测试群', member_count: 3 }],
    queryMessages: () => [message()],
    getAttachment: (id) => id === 'a1' ? {
      id: 'a1', relativePath: 'aa/file.txt', mime: 'text/plain',
    } : null,
    saveSummary: (summary) => { summaries.push(summary); return 'key'; },
    listSummaries: () => summaries,
    startSyncRun: () => 1,
    finishSyncRun: () => {},
    markPruned: () => 0,
    upsertMessages: (rows) => { saved.push(...rows); return rows.length; },
  };
  const onebot = {
    ready: true,
    call: async (action) => {
      if (action === 'get_login_info' && loggedIn) return { user_id: 2257324694, nickname: '。' };
      throw new Error('QQ not logged in');
    },
  };
  const server = createBridgeServer({
    store, onebot, token: 'test-token', mediaRoot, host: '127.0.0.1', port: 0,
    historySync: async ({ groupId }) => {
      syncCalls.push(groupId);
      return { groupId, fetched: 1, inserted: 1, stopReason: 'no_more', messages: [message(groupId)] };
    },
    materialize: async (item) => ({
      ...item,
      attachments: [{ id: `a-${item.messageId}`, groupId: item.groupId, messageId: item.messageId, kind: 'image', status: 'ready', relativePath: 'aa/file.txt', mime: 'image/png', size: 1, createdAt: 1 }],
    }),
  });
  const url = await server.listen();
  return { dir, mediaRoot, saved, summaries, syncCalls, server, url, store };
}

const headers = { authorization: 'Bearer test-token', 'content-type': 'application/json' };

test('requires bearer authentication', async () => {
  const f = await fixture();
  const response = await fetch(`${f.url}/api/v1/status`);
  assert.equal(response.status, 401);
  assert.equal((await response.json()).error.code, 'AUTH_REQUIRED');
  await f.server.close();
  await rm(f.dir, { recursive: true, force: true });
});

test('reports NapCat and QQ login state', async () => {
  const f = await fixture();
  const response = await fetch(`${f.url}/api/v1/status`, { headers });
  const body = await response.json();
  assert.equal(response.status, 200);
  assert.equal(body.napcat.connected, true);
  assert.equal(body.qq.loggedIn, true);
  assert.equal(body.qq.selfId, '2257324694');
  await f.server.close();
  await rm(f.dir, { recursive: true, force: true });
});

test('blocks sync when QQ is not logged in', async () => {
  const f = await fixture({ loggedIn: false });
  const status = await (await fetch(`${f.url}/api/v1/status`, { headers })).json();
  assert.equal(status.qq.loggedIn, false);
  const response = await fetch(`${f.url}/api/v1/sync`, {
    method: 'POST', headers,
    body: JSON.stringify({ group_ids: ['1'], start_at: 0, end_at: 9999 }),
  });
  assert.equal(response.status, 409);
  assert.equal((await response.json()).error.code, 'NAPCAT_NOT_LOGGED_IN');
  assert.equal(f.syncCalls.length, 0);
  await f.server.close();
  await rm(f.dir, { recursive: true, force: true });
});

test('syncs groups, serves messages, and stores validated summaries', async () => {
  const f = await fixture();
  const sync = await fetch(`${f.url}/api/v1/sync`, {
    method: 'POST', headers,
    body: JSON.stringify({ group_ids: ['1', '2'], start_at: 0, end_at: 9999 }),
  });
  assert.equal(sync.status, 200);
  assert.equal((await sync.json()).groups.length, 2);
  assert.equal(f.saved.length, 2);
  assert.match(f.saved[0].attachments[0].id, /^a-/);

  const messages = await (await fetch(`${f.url}/api/v1/messages?group_id=1&start_at=0&end_at=9999`, { headers })).json();
  assert.equal(messages.messages.length, 1);

  const invalid = await fetch(`${f.url}/api/v1/summaries`, {
    method: 'POST', headers,
    body: JSON.stringify({ todos: [{ title: '小明', source_message_ids: [] }] }),
  });
  assert.equal(invalid.status, 400);

  const valid = await fetch(`${f.url}/api/v1/summaries`, {
    method: 'POST', headers,
    body: JSON.stringify({
      report_date: '2026-10-22',
      todos: [{ category: 'todo', title: '周五前提交报名表', source_message_ids: ['10'] }],
      notices: [], questions: [], worth_reading: [], incomplete_fields: [],
    }),
  });
  assert.equal(valid.status, 200);
  assert.equal(f.summaries.length, 1);
  await f.server.close();
  await rm(f.dir, { recursive: true, force: true });
});

test('serves attachments safely under media root', async () => {
  const f = await fixture();
  await mkdir(path.join(f.mediaRoot, 'aa'), { recursive: true });
  await writeFile(path.join(f.mediaRoot, 'aa', 'file.txt'), 'hello');
  const ok = await fetch(`${f.url}/api/v1/attachments/a1`, { headers });
  assert.equal(ok.status, 200);
  assert.equal(await ok.text(), 'hello');

  f.store.getAttachment = () => ({ id: 'bad', relativePath: '../../secret', mime: 'text/plain' });
  const bad = await fetch(`${f.url}/api/v1/attachments/bad`, { headers });
  assert.ok([400, 403, 404].includes(bad.status));
  await f.server.close();
  await rm(f.dir, { recursive: true, force: true });
});
