import { readdirSync, readFileSync } from 'node:fs';
import path from 'node:path';
import { OneBotClient } from '../src/onebot/client.js';
import { checkSession } from '../src/onebot/session-guard.js';
import { normalizeEvent } from '../src/domain/messages.js';

function napCatToken() {
  if (process.env.NAPCAT_TOKEN) return process.env.NAPCAT_TOKEN;
  const root = process.env.NAPCAT_ROOT || 'D:\\NapCat.Shell';
  const configDir = path.join(root, 'config');
  for (const name of readdirSync(configDir).filter((item) => /^onebot11_.*\.json$/.test(item))) {
    try {
      const config = JSON.parse(readFileSync(path.join(configDir, name), 'utf8'));
      const server = (config.network?.websocketServers || []).find((item) => item.enable);
      if (server?.token) return String(server.token);
    } catch { /* try next config */ }
  }
  return '';
}

const client = new OneBotClient({
  url: process.env.NAPCAT_WS || 'ws://127.0.0.1:3001',
  token: napCatToken(),
});
const timer = setTimeout(() => {
  console.error('smoke timeout');
  client.stop();
  process.exit(2);
}, 30000);

try {
  await client.start();
  const session = await checkSession({ client, timeoutMs: 10000 });
  if (!session.ready) {
    console.log(JSON.stringify({ ok: false, reason: session.reason, error: session.error }, null, 2));
    process.exitCode = 2;
  } else {
    const groups = await client.call('get_group_list');
    const list = Array.isArray(groups) ? groups : [];
    const groupId = process.env.NAPCAT_SMOKE_GROUP_ID || (list[0] ? String(list[0].group_id) : '');
    let history = [];
    if (groupId) {
      const response = await client.call('get_group_msg_history', { group_id: groupId, count: 50, reverseOrder: true });
      history = Array.isArray(response) ? response : (response?.messages || []);
    }
    let images = 0;
    let cards = 0;
    for (const event of history) {
      const message = normalizeEvent(event, list.find((g) => String(g.group_id) === groupId)?.group_name || '');
      for (const segment of message?.segments || []) {
        if (segment?.type === 'image') images++;
        if (segment?.type === 'json' || segment?.type === 'xml') cards++;
      }
    }
    console.log(JSON.stringify({
      ok: true,
      accountId: session.selfId,
      nickname: session.nickname,
      groupCount: list.length,
      sampleGroupId: groupId || null,
      messageCount: history.length,
      imageCount: images,
      cardCount: cards,
    }, null, 2));
  }
} catch (error) {
  console.error(JSON.stringify({ ok: false, error: error?.message || String(error) }));
  process.exitCode = 1;
} finally {
  clearTimeout(timer);
  client.stop();
}
