import { normalizeEvent } from '../domain/messages.js';

export async function syncGroupWindow({
  client,
  store,
  groupId,
  groupName = '',
  startAt,
  endAt,
  pageSize = 100,
  maxPages = 200,
}) {
  if (!client || !store) throw new Error('client and store are required');
  const start = Number(startAt);
  const end = Number(endAt);
  if (!Number.isFinite(start) || !Number.isFinite(end) || end <= start) {
    throw new Error('invalid history window');
  }
  const size = Math.max(1, Math.min(500, Number(pageSize || 100)));
  const limit = Math.max(1, Math.min(5000, Number(maxPages || 200)));
  let cursor = null;
  let fetched = 0;
  let inserted = 0;
  let oldestAt = null;
  let newestAt = null;
  let stopReason = 'no_more';
  let error = null;
  const seenCursors = new Set();
  const seenMessages = new Set();
  const messages = [];

  for (let pageIndex = 0; pageIndex < limit; pageIndex++) {
    const params = { group_id: groupId, count: size };
    if (cursor) {
      params.message_seq = String(cursor);
      params.reverseOrder = true;
    }

    let response;
    try {
      response = await client.call('get_group_msg_history', params);
    } catch (cause) {
      stopReason = 'api_error';
      error = cause?.message || String(cause);
      break;
    }

    const page = Array.isArray(response)
      ? response
      : (Array.isArray(response?.messages) ? response.messages : []);
    fetched += page.length;
    if (page.length === 0) {
      stopReason = 'no_more';
      break;
    }

    const normalized = page
      .map((event) => normalizeEvent(event, groupName))
      .filter(Boolean)
      .filter((message) => message.sentAt >= start && message.sentAt < end)
      .filter((message) => {
        const key = `${message.groupId}:${message.messageId}`;
        if (seenMessages.has(key)) return false;
        seenMessages.add(key);
        return true;
      })
      .sort((a, b) => a.sentAt - b.sentAt || a.messageId.localeCompare(b.messageId));

    if (normalized.length > 0) {
      inserted += store.upsertMessages(normalized);
      messages.push(...normalized);
      const first = normalized[0].sentAt;
      const last = normalized[normalized.length - 1].sentAt;
      oldestAt = oldestAt == null ? first : Math.min(oldestAt, first);
      newestAt = newestAt == null ? last : Math.max(newestAt, last);
    }

    const oldestRaw = page.reduce((oldest, item) => {
      const itemTime = Number(item?.time || 0);
      const oldestTime = Number(oldest?.time || 0);
      return !oldest || itemTime < oldestTime ? item : oldest;
    }, null);
    const oldestTimeMs = Number(oldestRaw?.time || 0) * 1000;
    if (oldestTimeMs < start) {
      stopReason = 'before_window';
      break;
    }
    if (page.length < size) {
      stopReason = 'no_more';
      break;
    }

    const nextCursor = oldestRaw?.message_seq ?? oldestRaw?.message_id;
    if (nextCursor == null || String(nextCursor) === String(cursor) || seenCursors.has(String(nextCursor))) {
      stopReason = 'no_more';
      break;
    }
    seenCursors.add(String(nextCursor));
    cursor = String(nextCursor);

    if (pageIndex === limit - 1) {
      stopReason = 'page_limit';
      break;
    }
  }

  return { groupId: String(groupId), fetched, inserted, stopReason, oldestAt, newestAt, error, messages };
}
