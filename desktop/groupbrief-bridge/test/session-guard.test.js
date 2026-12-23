import test from 'node:test';
import assert from 'node:assert/strict';
import { checkSession } from '../src/onebot/session-guard.js';

test('reports ready only when QQ login info is available', async () => {
  const client = { ready: true, call: async () => ({ user_id: 2257324694, nickname: '。' }) };
  const result = await checkSession({ client, expectedSelfId: '2257324694' });
  assert.equal(result.ready, true);
  assert.equal(result.selfId, '2257324694');
  assert.equal(result.nickname, '。');
});

test('connected socket without login info is blocked', async () => {
  const client = { ready: true, call: async () => { throw new Error('timeout'); } };
  const result = await checkSession({ client, timeoutMs: 50 });
  assert.equal(result.ready, false);
  assert.equal(result.reason, 'not_logged_in');
});

test('wrong account is rejected', async () => {
  const client = { ready: true, call: async () => ({ user_id: 100, nickname: '错误账号' }) };
  const result = await checkSession({ client, expectedSelfId: '200' });
  assert.equal(result.ready, false);
  assert.equal(result.reason, 'wrong_account');
});

test('offline client is not ready', async () => {
  const result = await checkSession({ client: { ready: false } });
  assert.equal(result.ready, false);
  assert.equal(result.reason, 'not_connected');
});
