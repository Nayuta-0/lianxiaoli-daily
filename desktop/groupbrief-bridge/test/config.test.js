import test from 'node:test';
import assert from 'node:assert/strict';
import { mkdtemp, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import path from 'node:path';
import { loadConfig } from '../src/config.js';

test('persists a generated Bridge token and honors environment overrides', async () => {
  const userDataDir = await mkdtemp(path.join(tmpdir(), 'groupbrief-config-'));
  const first = loadConfig({ env: {}, userDataDir });
  assert.match(first.bridgeToken, /^[a-f0-9]{64}$/);
  const second = loadConfig({ env: {}, userDataDir });
  assert.equal(second.bridgeToken, first.bridgeToken);

  const overridden = loadConfig({
    env: { BRIDGE_TOKEN: 'fixed-token', BRIDGE_HOST: '0.0.0.0', BRIDGE_PORT: '9999' },
    userDataDir,
  });
  assert.equal(overridden.bridgeToken, 'fixed-token');
  assert.equal(overridden.host, '0.0.0.0');
  assert.equal(overridden.port, 9999);
  await rm(userDataDir, { recursive: true, force: true });
});

test('honors generic OneBot WebSocket environment variables', async () => {
  const userDataDir = await mkdtemp(path.join(tmpdir(), 'groupbrief-config-onebot-'));
  const config = loadConfig({
    env: {
      ONEBOT_WS: 'ws://127.0.0.1:4101', ONEBOT_TOKEN: 'onebot-token',
      ONEBOT_SELF_ID: '123456',
    },
    userDataDir,
  });
  assert.equal(config.oneBotUrl, 'ws://127.0.0.1:4101');
  assert.equal(config.oneBotToken, 'onebot-token');
  assert.equal(config.expectedSelfId, '123456');
  await rm(userDataDir, { recursive: true, force: true });
});
