import test from 'node:test';
import assert from 'node:assert/strict';
import { mkdtemp, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import path from 'node:path';
import { openStore } from '../src/store/database.js';

function message(overrides = {}) {
  return {
    groupId: '1', groupName: '测试群', messageId: '10', sentAt: 1000,
    senderId: '2', senderName: '小明', text: '消息',
    segments: [{ type: 'text', data: { text: '消息' } }],
    attachments: [], messageType: 'group', manualOpenHint: null,
    ...overrides,
  };
}

test('deduplicates messages, preserves half-open windows, and survives reopen', async () => {
  const dir = await mkdtemp(path.join(tmpdir(), 'groupbrief-store-'));
  const dbPath = path.join(dir, 'bridge.sqlite');
  const store = openStore(dbPath);
  store.upsertGroups([{ group_id: '1', group_name: '测试群', member_count: 3 }]);
  assert.equal(store.upsertMessages([message(), message()]), 1);
  assert.equal(store.upsertMessages([message()]), 0);
  assert.equal(store.queryMessages({ groupId: '1', startAt: 1000, endAt: 2000 }).length, 1);
  assert.equal(store.queryMessages({ groupId: '1', startAt: 1001, endAt: 2000 }).length, 0);
  store.close();

  const reopened = openStore(dbPath);
  assert.equal(reopened.queryMessages({ groupId: '1', startAt: 0, endAt: 2000 }).length, 1);
  assert.equal(reopened.listGroups()[0].group_name, '测试群');
  reopened.close();
  await rm(dir, { recursive: true, force: true });
});

test('stores summaries and sync runs', async () => {
  const dir = await mkdtemp(path.join(tmpdir(), 'groupbrief-store-'));
  const store = openStore(path.join(dir, 'bridge.sqlite'));
  const runId = store.startSyncRun({ groupIds: ['1', '2'], startAt: 100, endAt: 200 });
  store.finishSyncRun(runId, { status: 'done', counts: { fetched: 3, inserted: 2 } });
  store.saveSummary({
    reportDate: '2026-10-22', groupIds: ['1'],
    payload: { todos: [{ title: '提交表格' }] }, source: 'workbuddy',
  });
  assert.equal(store.listSummaries({ date: '2026-10-22' }).length, 1);
  assert.equal(store.listSummaries({ date: '2026-10-22' })[0].payload.todos[0].title, '提交表格');
  const runs = store.listSyncRuns();
  assert.equal(runs.length, 1);
  assert.equal(runs[0].status, 'done');
  store.close();
  await rm(dir, { recursive: true, force: true });
});
test('updates attachments on duplicate messages and finds them by id', async () => {
  const dir = await mkdtemp(path.join(tmpdir(), 'groupbrief-store-'));
  const store = openStore(path.join(dir, 'bridge.sqlite'));
  const attachment = {
    id: 'a1', groupId: '1', messageId: '10', kind: 'image', sourceUrl: 'http://x',
    relativePath: 'aa/bb/file.png', mime: 'image/png', size: 4, sha256: 'hash',
    status: 'ready', error: null, createdAt: 1,
  };
  store.upsertMessages([message({ attachments: [] })]);
  store.upsertMessages([message({ attachments: [attachment] })]);
  assert.equal(store.getAttachment('a1').relativePath, 'aa/bb/file.png');
  assert.equal(store.queryMessages({ groupId: '1', startAt: 0, endAt: 2000 })[0].attachments.length, 1);
  store.close();
  await rm(dir, { recursive: true, force: true });
});
