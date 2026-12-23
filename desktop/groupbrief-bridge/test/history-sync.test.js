import test from 'node:test';
import assert from 'node:assert/strict';
import { syncGroupWindow } from '../src/sync/history.js';

function raw(time, id = time) {
  return {
    post_type: 'message', message_type: 'group', group_id: 1,
    message_id: id, message_seq: id, time,
    sender: { user_id: 9, nickname: '发送者' },
    message: [{ type: 'text', data: { text: `消息${time}` } }],
  };
}

function makeStore() {
  const saved = [];
  return {
    saved,
    upsertMessages(rows) { saved.push(...rows); return rows.length; },
  };
}

test('paginates backward and stops before the start boundary', async () => {
  const calls = [];
  const pages = [[raw(3), raw(2)], [raw(0), raw(-1)]];
  const client = {
    call: async (action, params) => {
      assert.equal(action, 'get_group_msg_history');
      calls.push(params);
      return { messages: pages[calls.length - 1] || [] };
    },
  };
  const store = makeStore();
  const result = await syncGroupWindow({
    client, store, groupId: '1', groupName: '测试群',
    startAt: 1000, endAt: 4000, pageSize: 2,
  });
  assert.equal(result.stopReason, 'before_window');
  assert.equal(result.fetched, 4);
  assert.equal(result.inserted, 2);
  assert.deepEqual(store.saved.map((m) => m.sentAt), [2000, 3000]);
  assert.equal(calls[1].message_seq, '2');
  assert.equal(calls[1].reverseOrder, true);
});

test('empty first page stops without error', async () => {
  const client = { call: async () => [] };
  const store = makeStore();
  const result = await syncGroupWindow({
    client, store, groupId: '1', groupName: '测试群', startAt: 0, endAt: 9999,
  });
  assert.equal(result.stopReason, 'no_more');
  assert.equal(result.inserted, 0);
});

test('repeated page does not loop forever', async () => {
  const page = [raw(3), raw(2)];
  const client = { call: async () => ({ messages: page }) };
  const store = makeStore();
  const result = await syncGroupWindow({
    client, store, groupId: '1', groupName: '测试群', startAt: 0, endAt: 9999,
    pageSize: 2,
  });
  assert.equal(result.stopReason, 'no_more');
  assert.equal(result.inserted, 2);
});

test('later API error keeps successful rows', async () => {
  let call = 0;
  const client = { call: async () => {
    call++;
    if (call === 1) return { messages: [raw(3), raw(2)] };
    throw new Error('temporary failure');
  }};
  const store = makeStore();
  const result = await syncGroupWindow({
    client, store, groupId: '1', groupName: '测试群', startAt: 0, endAt: 9999,
    pageSize: 2,
  });
  assert.equal(result.stopReason, 'api_error');
  assert.equal(result.inserted, 2);
  assert.match(result.error, /temporary failure/);
});

test('page limit is reported explicitly', async () => {
  let time = 100;
  const client = { call: async () => ({ messages: [raw(time--), raw(time--)] }) };
  const result = await syncGroupWindow({
    client, store: makeStore(), groupId: '1', groupName: '测试群',
    startAt: 0, endAt: 999999, pageSize: 2, maxPages: 1,
  });
  assert.equal(result.stopReason, 'page_limit');
  assert.equal(result.inserted, 2);
});
