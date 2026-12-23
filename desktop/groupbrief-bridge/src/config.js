import { randomBytes } from 'node:crypto';
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { resolveGateway, publicGateway } from './onebot/gateway.js';

function privateHost() {
  for (const entries of Object.values(os.networkInterfaces())) {
    for (const entry of entries || []) {
      if (entry.family !== 'IPv4' || entry.internal) continue;
      if (/^(10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.)/.test(entry.address)) return entry.address;
    }
  }
  return '127.0.0.1';
}

export function loadConfig({ env = process.env, userDataDir = '' } = {}) {
  const baseDir = userDataDir || path.join(env.LOCALAPPDATA || env.APPDATA || process.cwd(), 'GroupBriefBridge');
  mkdirSync(baseDir, { recursive: true });
  const configPath = path.join(baseDir, 'bridge-config.json');
  let saved = {};
  try { saved = JSON.parse(readFileSync(configPath, 'utf8').replace(/^\uFEFF/, '')); } catch { /* first start */ }
  let bridgeToken = String(env.BRIDGE_TOKEN || saved.bridgeToken || '');
  if (!bridgeToken) {
    bridgeToken = randomBytes(32).toString('hex');
    writeFileSync(configPath, JSON.stringify({ bridgeToken }, null, 2), 'utf8');
  }
  const port = Number(env.BRIDGE_PORT || 8787);
  const gateway = resolveGateway({ settings: saved, env });
  const oneBotUrl = env.ONEBOT_WS || env.NAPCAT_WS || gateway?.wsUrl || 'ws://127.0.0.1:3001';
  const oneBotToken = env.ONEBOT_TOKEN || env.NAPCAT_TOKEN || gateway?.token || '';
  const expectedSelfId = env.ONEBOT_SELF_ID || env.NAPCAT_SELF_ID || saved.expectedSelfId || null;
  return {
    userDataDir: baseDir,
    configPath,
    napCatUrl: oneBotUrl,
    napCatToken: oneBotToken,
    oneBotUrl,
    oneBotToken,
    gateway: publicGateway(gateway),
    expectedSelfId,
    bridgeToken,
    host: env.BRIDGE_HOST || privateHost(),
    port: Number.isFinite(port) && port > 0 ? port : 8787,
    dataDir: env.DATA_DIR || path.join(baseDir, 'data'),
    mediaDir: env.MEDIA_DIR || path.join(baseDir, 'media'),
  };
}
