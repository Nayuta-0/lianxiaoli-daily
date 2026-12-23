'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { readSnowLumaGateway, readNapCatGateway, resolveGateway, publicGateway } = require('../lib/gateway');

function tempDir(prefix) {
  return fs.mkdtempSync(path.join(os.tmpdir(), prefix));
}

function writeJson(file, value) {
  fs.mkdirSync(path.dirname(file), { recursive: true });
  fs.writeFileSync(file, JSON.stringify(value), 'utf8');
}

test('reads SnowLuma per-account WebSocket config', () => {
  const root = tempDir('lianxiaoli-snow-');
  writeJson(path.join(root, 'config', 'onebot_123456.json'), {
    networks: {
      wsServers: [{ name: 'ws-default', host: '127.0.0.1', port: 3001, accessToken: 'ws-token', path: '/' }],
      httpServers: [{ host: '127.0.0.1', port: 3000, accessToken: 'http-token' }],
    },
  });
  writeJson(path.join(root, 'config', 'runtime.json'), { webuiPort: 5099 });
  const gateway = readSnowLumaGateway(root);
  assert.equal(gateway.type, 'snowluma');
  assert.equal(gateway.wsUrl, 'ws://127.0.0.1:3001');
  assert.equal(gateway.token, 'ws-token');
  assert.equal(gateway.webuiUrl, 'http://127.0.0.1:5099/');
  assert.equal(gateway.uin, '123456');
  assert.equal(publicGateway(gateway).token, undefined);
});

test('reads NapCat WebSocket config and ignores disabled servers', () => {
  const root = tempDir('lianxiaoli-napcat-');
  writeJson(path.join(root, 'config', 'onebot11_123456.json'), {
    network: {
      websocketServers: [
        { enable: false, host: '127.0.0.1', port: 3002, token: 'disabled' },
        { enable: true, host: '0.0.0.0', port: 3001, token: 'napcat-token' },
      ],
    },
  });
  fs.writeFileSync(path.join(root, 'launcher.bat'), '', 'utf8');
  const gateway = readNapCatGateway(root);
  assert.equal(gateway.type, 'napcat');
  assert.equal(gateway.wsUrl, 'ws://127.0.0.1:3001');
  assert.equal(gateway.token, 'napcat-token');
  assert.equal(path.basename(gateway.launcher), 'launcher.bat');
});

test('environment variables override detected gateway', () => {
  const gateway = resolveGateway({
    settings: {},
    env: { ONEBOT_WS: 'ws://127.0.0.1:3999', ONEBOT_TOKEN: 'override-token' },
  });
  assert.equal(gateway.type, 'env');
  assert.equal(gateway.wsUrl, 'ws://127.0.0.1:3999');
  assert.equal(gateway.token, 'override-token');
});

test('environment override keeps the detected gateway identity', () => {
  const root = tempDir('lianxiaoli-snow-env-');
  writeJson(path.join(root, 'config', 'onebot_123456.json'), {
    networks: { wsServers: [{ host: '127.0.0.1', port: 3001, accessToken: 'file-token' }] },
  });
  const gateway = resolveGateway({
    settings: {},
    env: { ONEBOT_WS: 'ws://127.0.0.1:3999', ONEBOT_ROOT: root },
  });
  assert.equal(gateway.type, 'snowluma');
  assert.equal(gateway.name, 'SnowLuma');
  assert.equal(gateway.wsUrl, 'ws://127.0.0.1:3999');
  assert.equal(gateway.token, 'file-token');
});
