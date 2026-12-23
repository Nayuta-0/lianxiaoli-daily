import path from 'node:path';
import { mkdirSync } from 'node:fs';
import { loadConfig } from './config.js';
import { OneBotClient } from './onebot/client.js';
import { openStore } from './store/database.js';
import { normalizeEvent } from './domain/messages.js';
import { materializeMessageAttachments } from './media/cache.js';
import { createBridgeServer } from './http/server.js';

const config = loadConfig();
mkdirSync(config.dataDir, { recursive: true });
mkdirSync(config.mediaDir, { recursive: true });
const store = openStore(path.join(config.dataDir, 'bridge.sqlite'));
const onebot = new OneBotClient({ url: config.oneBotUrl, token: config.oneBotToken });
let server;

async function refreshGroups() {
  if (!onebot.ready) return;
  try {
    const groups = await onebot.call('get_group_list');
    store.upsertGroups(Array.isArray(groups) ? groups : []);
  } catch (error) {
    console.error('[bridge] group refresh failed:', error?.message || error);
  }
}

onebot.onStatus(({ state }) => {
  if (state === 'ready') void refreshGroups();
});

onebot.onEvent(async (event) => {
  const normalized = normalizeEvent(event);
  if (!normalized || normalized.messageType !== 'group') return;
  const group = store.listGroups().find((item) => String(item.group_id) === normalized.groupId);
  normalized.groupName = group?.group_name || '';
  try {
    const materialized = await materializeMessageAttachments(normalized, { mediaRoot: config.mediaDir });
    store.upsertMessages([materialized]);
  } catch (error) {
    console.error('[bridge] event persistence failed:', error?.message || error);
  }
});

async function main() {
  void onebot.start();
  server = createBridgeServer({
    store, onebot, token: config.bridgeToken, mediaRoot: config.mediaDir,
    host: config.host, port: config.port, expectedSelfId: config.expectedSelfId,
    gateway: config.gateway,
  });
  const url = await server.listen();
  console.log(`[bridge] listening on ${url}`);
  console.log(`[bridge] OneBot${config.gateway ? ` (${config.gateway.name})` : ''}: ${config.oneBotUrl}`);
  console.log(`[bridge] data: ${config.dataDir}`);
  console.log(`[bridge] media: ${config.mediaDir}`);
  console.log('[bridge] Bridge token is configured; run scripts/show-token.ps1 only when you need it.');
}

async function shutdown() {
  try { if (server) await server.close(); } catch { /* already closed */ }
  onebot.stop();
  store.close();
  process.exit(0);
}

process.on('SIGINT', shutdown);
process.on('SIGTERM', shutdown);
main().catch((error) => {
  console.error('[bridge] startup failed:', error?.message || error);
  onebot.stop();
  store.close();
  process.exit(1);
});
