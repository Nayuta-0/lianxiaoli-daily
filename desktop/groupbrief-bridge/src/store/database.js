import { createHash, randomUUID } from 'node:crypto';
import { mkdirSync } from 'node:fs';
import path from 'node:path';
import { DatabaseSync } from 'node:sqlite';

const now = () => Date.now();
const json = (value, fallback) => {
  try { return JSON.stringify(value); } catch { return JSON.stringify(fallback); }
};
const parse = (value, fallback) => {
  if (!value) return fallback;
  try { return JSON.parse(value); } catch { return fallback; }
};

export function openStore(dbPath) {
  mkdirSync(path.dirname(dbPath), { recursive: true });
  const db = new DatabaseSync(dbPath);
  db.exec(`
    PRAGMA journal_mode = WAL;
    PRAGMA busy_timeout = 5000;
    PRAGMA foreign_keys = ON;

    CREATE TABLE IF NOT EXISTS groups (
      group_id TEXT PRIMARY KEY,
      group_name TEXT NOT NULL,
      member_count INTEGER NOT NULL DEFAULT 0,
      updated_at INTEGER NOT NULL
    );

    CREATE TABLE IF NOT EXISTS messages (
      group_id TEXT NOT NULL,
      message_id TEXT NOT NULL,
      sent_at INTEGER NOT NULL,
      sender_id TEXT NOT NULL,
      sender_name TEXT NOT NULL,
      text TEXT NOT NULL,
      segments_json TEXT NOT NULL,
      attachments_json TEXT NOT NULL DEFAULT '[]',
      manual_open_hint TEXT,
      message_type TEXT NOT NULL,
      created_at INTEGER NOT NULL,
      PRIMARY KEY (group_id, message_id)
    );
    CREATE INDEX IF NOT EXISTS idx_messages_sent_at ON messages(sent_at);

    CREATE TABLE IF NOT EXISTS attachments (
      id TEXT PRIMARY KEY,
      group_id TEXT NOT NULL,
      message_id TEXT NOT NULL,
      kind TEXT NOT NULL,
      source_url TEXT,
      relative_path TEXT,
      mime TEXT,
      size INTEGER NOT NULL DEFAULT 0,
      sha256 TEXT,
      status TEXT NOT NULL,
      error TEXT,
      created_at INTEGER NOT NULL
    );
    CREATE INDEX IF NOT EXISTS idx_attachments_message ON attachments(group_id, message_id);

    CREATE TABLE IF NOT EXISTS summaries (
      id TEXT PRIMARY KEY,
      summary_key TEXT NOT NULL UNIQUE,
      report_date TEXT NOT NULL,
      group_ids_json TEXT NOT NULL,
      payload_json TEXT NOT NULL,
      source TEXT NOT NULL,
      created_at INTEGER NOT NULL
    );
    CREATE INDEX IF NOT EXISTS idx_summaries_report_date ON summaries(report_date);

    CREATE TABLE IF NOT EXISTS sync_runs (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      group_ids_json TEXT NOT NULL,
      start_at INTEGER NOT NULL,
      end_at INTEGER NOT NULL,
      status TEXT NOT NULL,
      counts_json TEXT,
      error TEXT,
      started_at INTEGER NOT NULL,
      finished_at INTEGER
    );
  `);

  const upsertGroupStmt = db.prepare(`
    INSERT INTO groups(group_id, group_name, member_count, updated_at)
    VALUES (?, ?, ?, ?)
    ON CONFLICT(group_id) DO UPDATE SET
      group_name = excluded.group_name,
      member_count = excluded.member_count,
      updated_at = excluded.updated_at
  `);
  const insertMessageStmt = db.prepare(`
    INSERT OR IGNORE INTO messages(
      group_id, message_id, sent_at, sender_id, sender_name, text,
      segments_json, attachments_json, manual_open_hint, message_type, created_at
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
  `);
  const updateMessageStmt = db.prepare(`
    UPDATE messages SET
      sender_id = ?, sender_name = ?, text = ?, segments_json = ?,
      attachments_json = ?, manual_open_hint = ?, message_type = ?
    WHERE group_id = ? AND message_id = ?
  `);
  const upsertAttachmentStmt = db.prepare(`
    INSERT INTO attachments(
      id, group_id, message_id, kind, source_url, relative_path, mime,
      size, sha256, status, error, created_at
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
    ON CONFLICT(id) DO UPDATE SET
      relative_path = excluded.relative_path,
      mime = excluded.mime,
      size = excluded.size,
      sha256 = excluded.sha256,
      status = excluded.status,
      error = excluded.error
  `);
  const saveSummaryStmt = db.prepare(`
    INSERT INTO summaries(
      id, summary_key, report_date, group_ids_json, payload_json, source, created_at
    ) VALUES (?, ?, ?, ?, ?, ?, ?)
    ON CONFLICT(summary_key) DO UPDATE SET
      payload_json = excluded.payload_json,
      created_at = excluded.created_at
  `);

  function upsertGroups(groups) {
    db.exec('BEGIN');
    let count = 0;
    try {
      for (const group of groups || []) {
        if (group?.group_id == null || !group.group_name) continue;
        upsertGroupStmt.run(
          String(group.group_id), String(group.group_name),
          Number(group.member_count || 0), now(),
        );
        count++;
      }
      db.exec('COMMIT');
      return count;
    } catch (error) {
      db.exec('ROLLBACK');
      throw error;
    }
  }

  function upsertMessages(messages) {
    db.exec('BEGIN');
    let inserted = 0;
    try {
      for (const message of messages || []) {
        if (!message?.groupId || !message.messageId) continue;
        const result = insertMessageStmt.run(
          message.groupId,
          message.messageId,
          Number(message.sentAt || 0),
          String(message.senderId || ''),
          String(message.senderName || ''),
          String(message.text || ''),
          json(message.segments || [], []),
          json(message.attachments || [], []),
          message.manualOpenHint || null,
          String(message.messageType || 'group'),
          now(),
        );
        const changes = Number(result.changes || 0);
        inserted += changes;
        if (changes === 0) {
          updateMessageStmt.run(
            String(message.senderId || ''), String(message.senderName || ''),
            String(message.text || ''), json(message.segments || [], []),
            json(message.attachments || [], []), message.manualOpenHint || null,
            String(message.messageType || 'group'), message.groupId, message.messageId,
          );
        }
        for (const attachment of message.attachments || []) {
          if (!attachment?.id) continue;
          upsertAttachmentStmt.run(
            String(attachment.id), String(attachment.groupId || message.groupId),
            String(attachment.messageId || message.messageId), String(attachment.kind || 'image'),
            attachment.sourceUrl || null, attachment.relativePath || null,
            attachment.mime || null, Number(attachment.size || 0), attachment.sha256 || null,
            String(attachment.status || 'failed'), attachment.error || null,
            Number(attachment.createdAt || Date.now()),
          );
        }
      }
      db.exec('COMMIT');
      return inserted;
    } catch (error) {
      db.exec('ROLLBACK');
      throw error;
    }
  }

  function queryMessages({ groupId, startAt, endAt, limit = 200, cursor = null }) {
    const clauses = ['group_id = ?', 'sent_at >= ?', 'sent_at < ?'];
    const args = [String(groupId), Number(startAt), Number(endAt)];
    if (cursor != null) {
      clauses.push('sent_at > ?');
      args.push(Number(cursor));
    }
    args.push(Math.max(1, Math.min(2000, Number(limit || 200))));
    const rows = db.prepare(`
      SELECT * FROM messages WHERE ${clauses.join(' AND ')}
      ORDER BY sent_at ASC, message_id ASC LIMIT ?
    `).all(...args);
    return rows.map((row) => ({
      groupId: row.group_id,
      groupName: '',
      messageId: row.message_id,
      sentAt: Number(row.sent_at),
      senderId: row.sender_id,
      senderName: row.sender_name,
      text: row.text,
      segments: parse(row.segments_json, []),
      attachments: parse(row.attachments_json, []),
      manualOpenHint: row.manual_open_hint || null,
      messageType: row.message_type,
    }));
  }

  function getAttachment(id) {
    const row = db.prepare('SELECT * FROM attachments WHERE id = ?').get(String(id));
    if (!row) return null;
    return {
      id: row.id, groupId: row.group_id, messageId: row.message_id,
      kind: row.kind, sourceUrl: row.source_url, relativePath: row.relative_path,
      mime: row.mime, size: Number(row.size), sha256: row.sha256,
      status: row.status, error: row.error, createdAt: Number(row.created_at),
    };
  }
  function listGroups() {
    return db.prepare('SELECT * FROM groups ORDER BY group_name ASC').all();
  }

  function saveSummary(summary) {
    const reportDate = String(summary.reportDate || '');
    const groupIds = [...new Set((summary.groupIds || []).map(String))].sort();
    if (!reportDate) throw new Error('summary.reportDate is required');
    const payloadJson = json(summary.payload || {}, {});
    const summaryKey = createHash('sha256')
      .update(`${reportDate}\u0001${groupIds.join(',')}\u0001${payloadJson}`)
      .digest('hex');
    saveSummaryStmt.run(
      randomUUID(), summaryKey, reportDate, JSON.stringify(groupIds),
      payloadJson, String(summary.source || 'workbuddy'), now(),
    );
    return summaryKey;
  }

  function listSummaries({ date = null, groupIds = null } = {}) {
    const rows = date
      ? db.prepare('SELECT * FROM summaries WHERE report_date = ? ORDER BY created_at ASC').all(String(date))
      : db.prepare('SELECT * FROM summaries ORDER BY report_date ASC, created_at ASC').all();
    const wanted = groupIds ? new Set(groupIds.map(String)) : null;
    return rows
      .map((row) => ({
        id: row.id,
        reportDate: row.report_date,
        groupIds: parse(row.group_ids_json, []),
        payload: parse(row.payload_json, {}),
        source: row.source,
        createdAt: Number(row.created_at),
      }))
      .filter((row) => !wanted || row.groupIds.some((id) => wanted.has(id)));
  }

  function startSyncRun({ groupIds, startAt, endAt }) {
    const result = db.prepare(`
      INSERT INTO sync_runs(group_ids_json, start_at, end_at, status, started_at)
      VALUES (?, ?, ?, 'running', ?)
    `).run(JSON.stringify((groupIds || []).map(String)), Number(startAt), Number(endAt), now());
    return Number(result.lastInsertRowid);
  }

  function finishSyncRun(id, { status, counts = {}, error = null }) {
    db.prepare(`
      UPDATE sync_runs SET status = ?, counts_json = ?, error = ?, finished_at = ?
      WHERE id = ?
    `).run(String(status || 'done'), json(counts, {}), error || null, now(), Number(id));
  }

  function listSyncRuns(limit = 50) {
    return db.prepare('SELECT * FROM sync_runs ORDER BY id DESC LIMIT ?')
      .all(Math.max(1, Math.min(500, Number(limit || 50))))
      .map((row) => ({
        id: Number(row.id),
        groupIds: parse(row.group_ids_json, []),
        startAt: Number(row.start_at),
        endAt: Number(row.end_at),
        status: row.status,
        counts: parse(row.counts_json, {}),
        error: row.error || null,
        startedAt: Number(row.started_at),
        finishedAt: row.finished_at == null ? null : Number(row.finished_at),
      }));
  }

  function pruneBefore(cutoff) {
    const result = db.prepare('DELETE FROM messages WHERE sent_at < ?').run(Number(cutoff));
    return Number(result.changes || 0);
  }

  return {
    upsertGroups,
    upsertMessages,
    queryMessages,
    listGroups,
    getAttachment,
    saveSummary,
    listSummaries,
    startSyncRun,
    finishSyncRun,
    listSyncRuns,
    pruneBefore,
    close: () => db.close(),
  };
}
