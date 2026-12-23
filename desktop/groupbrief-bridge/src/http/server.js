import http from 'node:http';
import { createReadStream } from 'node:fs';
import { stat } from 'node:fs/promises';
import path from 'node:path';
import { timingSafeEqual } from 'node:crypto';
import { checkSession } from '../onebot/session-guard.js';
import { validateSummary } from '../domain/summaries.js';
import { syncGroupWindow } from '../sync/history.js';
import { materializeMessageAttachments } from '../media/cache.js';

function sendJson(res, status, value) {
  const body = JSON.stringify(value);
  res.writeHead(status, {
    'content-type': 'application/json; charset=utf-8',
    'cache-control': 'no-store',
    'content-length': Buffer.byteLength(body),
  });
  res.end(body);
}

function sendError(res, status, code, message, extra = {}) {
  sendJson(res, status, { error: { code, message, ...extra } });
}

function authorized(req, token) {
  const header = String(req.headers.authorization || '');
  const expected = Buffer.from(`Bearer ${token}`);
  const actual = Buffer.from(header);
  return actual.length === expected.length && timingSafeEqual(actual, expected);
}

function readJson(req) {
  return new Promise((resolve, reject) => {
    let body = '';
    req.on('data', (chunk) => {
      body += chunk;
      if (Buffer.byteLength(body) > 2 * 1024 * 1024) {
        reject(Object.assign(new Error('request body too large'), { status: 413, code: 'BODY_TOO_LARGE' }));
        req.destroy();
      }
    });
    req.on('end', () => {
      if (!body.trim()) return resolve({});
      try { resolve(JSON.parse(body)); } catch {
        reject(Object.assign(new Error('invalid JSON'), { status: 400, code: 'INVALID_JSON' }));
      }
    });
    req.on('error', reject);
  });
}

function localDate() {
  const date = new Date();
  const pad = (value) => String(value).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

export function createBridgeServer({
  store,
  onebot,
  token,
  mediaRoot,
  host = '127.0.0.1',
  port = 8787,
  expectedSelfId = null,
  gateway = null,
  historySync = syncGroupWindow,
  materialize = materializeMessageAttachments,
}) {
  if (!store || !onebot || !token || !mediaRoot) {
    throw new Error('store, onebot, token, and mediaRoot are required');
  }
  let baseUrl = '';
  const server = http.createServer(async (req, res) => {
    try {
      if (!authorized(req, token)) {
        return sendError(res, 401, 'AUTH_REQUIRED', 'invalid bearer token');
      }
      const url = new URL(req.url || '/', 'http://127.0.0.1');
      const pathname = url.pathname;

      if (req.method === 'GET' && pathname === '/api/v1/status') {
        const session = await checkSession({ client: onebot, expectedSelfId });
        const groups = store.listGroups();
        return sendJson(res, 200, {
          bridge: { ok: true },
          gateway: gateway || { type: 'onebot', name: 'OneBot' },
          napcat: { connected: Boolean(onebot.ready) },
          qq: {
            loggedIn: session.ready,
            selfId: session.selfId,
            nickname: session.nickname,
            reason: session.reason,
            error: session.error,
          },
          counts: { groups: groups.length },
        });
      }

      if (req.method === 'GET' && pathname === '/api/v1/groups') {
        return sendJson(res, 200, { groups: store.listGroups() });
      }

      if (req.method === 'GET' && pathname === '/api/v1/messages') {
        const groupId = url.searchParams.get('group_id');
        const startAt = Number(url.searchParams.get('start_at'));
        const endAt = Number(url.searchParams.get('end_at'));
        if (!groupId || !Number.isFinite(startAt) || !Number.isFinite(endAt) || endAt <= startAt) {
          return sendError(res, 400, 'INVALID_WINDOW', 'group_id, start_at and end_at are required');
        }
        const messages = store.queryMessages({
          groupId, startAt, endAt,
          limit: Number(url.searchParams.get('limit') || 200),
          cursor: url.searchParams.get('cursor'),
        });
        return sendJson(res, 200, { messages });
      }

      if (req.method === 'POST' && pathname === '/api/v1/sync') {
        const body = await readJson(req);
        const groupIds = Array.isArray(body.group_ids) ? body.group_ids.map(String) : [];
        const startAt = Number(body.start_at);
        const endAt = Number(body.end_at);
        if (groupIds.length === 0 || !Number.isFinite(startAt) || !Number.isFinite(endAt) || endAt <= startAt) {
          return sendError(res, 400, 'INVALID_SYNC_REQUEST', 'group_ids, start_at and end_at are required');
        }
        const session = await checkSession({ client: onebot, expectedSelfId });
        if (!session.ready) {
          return sendError(res, 409, 'NAPCAT_NOT_LOGGED_IN', 'NapCat is connected but QQ is not logged in', {
            retryable: true, action: 'open_napcat_login',
          });
        }
        const groups = store.listGroups();
        const names = new Map(groups.map((group) => [String(group.group_id), group.group_name]));
        const runId = store.startSyncRun({ groupIds, startAt, endAt });
        const results = [];
        try {
          for (const groupId of groupIds) {
            try {
              const result = await historySync({
                client: onebot, store, groupId, groupName: names.get(groupId) || '',
                startAt, endAt,
              });
              const materialized = [];
              for (const message of result.messages || []) {
                materialized.push(await materialize(message, { mediaRoot }));
              }
              if (materialized.length) store.upsertMessages(materialized);
              results.push({
                group_id: groupId, fetched: result.fetched, inserted: result.inserted,
                stop_reason: result.stopReason, error: result.error || null,
              });
            } catch (error) {
              results.push({
                group_id: groupId, fetched: 0, inserted: 0,
                stop_reason: 'error', error: error?.message || String(error),
              });
            }
          }
          const counts = {
            fetched: results.reduce((sum, item) => sum + Number(item.fetched || 0), 0),
            inserted: results.reduce((sum, item) => sum + Number(item.inserted || 0), 0),
          };
          store.finishSyncRun(runId, { status: 'done', counts });
          return sendJson(res, 200, { ok: true, groups: results, counts });
        } catch (error) {
          store.finishSyncRun(runId, { status: 'failed', counts: {}, error: error?.message || String(error) });
          throw error;
        }
      }

      if (req.method === 'GET' && pathname === '/api/v1/summaries') {
        const groupIds = url.searchParams.getAll('group_id');
        return sendJson(res, 200, {
          summaries: store.listSummaries({
            date: url.searchParams.get('date'),
            groupIds: groupIds.length ? groupIds : null,
          }),
        });
      }

      if (req.method === 'POST' && pathname === '/api/v1/summaries') {
        const body = await readJson(req);
        const validation = validateSummary(body);
        if (!validation.ok) {
          return sendError(res, 400, 'SUMMARY_INVALID', validation.errors.join('; '));
        }
        const reportDate = String(body.report_date || body.reportDate || localDate());
        const groupIds = [...new Set(validation.value.items
          .map((item) => item.groupId)
          .filter(Boolean))];
        store.saveSummary({
          reportDate, groupIds, payload: validation.value, source: 'workbuddy',
        });
        return sendJson(res, 200, { ok: true });
      }

      const attachmentMatch = pathname.match(/^\/api\/v1\/attachments\/([\w-]+)$/);
      if (req.method === 'GET' && attachmentMatch) {
        const attachment = store.getAttachment(attachmentMatch[1]);
        if (!attachment?.relativePath) return sendError(res, 404, 'ATTACHMENT_NOT_FOUND', 'attachment not found');
        const root = path.resolve(mediaRoot);
        const absolute = path.resolve(root, attachment.relativePath);
        if (!absolute.startsWith(root + path.sep)) {
          return sendError(res, 403, 'UNSAFE_ATTACHMENT_PATH', 'attachment path is unsafe');
        }
        const info = await stat(absolute).catch(() => null);
        if (!info?.isFile()) return sendError(res, 404, 'ATTACHMENT_NOT_FOUND', 'attachment file not found');
        res.writeHead(200, {
          'content-type': attachment.mime || 'application/octet-stream',
          'content-length': info.size,
          'cache-control': 'private, max-age=3600',
        });
        createReadStream(absolute).pipe(res);
        return;
      }

      if (req.method === 'POST' && pathname === '/api/v1/maintenance/prune') {
        const body = await readJson(req);
        const before = Number(body.before);
        if (!Number.isFinite(before)) return sendError(res, 400, 'INVALID_PRUNE', 'before timestamp is required');
        const deleted = store.pruneBefore ? store.pruneBefore(before) : store.markPruned(before);
        return sendJson(res, 200, { ok: true, deleted });
      }

      return sendError(res, 404, 'NOT_FOUND', 'unknown API route');
    } catch (error) {
      return sendError(res, Number(error?.status || 500), error?.code || 'INTERNAL_ERROR', error?.message || String(error));
    }
  });

  return {
    listen() {
      return new Promise((resolve, reject) => {
        server.once('error', reject);
        server.listen(port, host, () => {
          const address = server.address();
          baseUrl = `http://${host}:${address.port}`;
          resolve(baseUrl);
        });
      });
    },
    close() {
      return new Promise((resolve, reject) => server.close((error) => error ? reject(error) : resolve()));
    },
    get url() { return baseUrl; },
  };
}
