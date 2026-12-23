import { createHash, randomUUID } from 'node:crypto';
import { mkdir, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { parseCard } from '../domain/cards.js';

const DEFAULT_MAX_BYTES = 20 * 1024 * 1024;
const EXTENSIONS = new Map([
  ['image/jpeg', '.jpg'],
  ['image/png', '.png'],
  ['image/webp', '.webp'],
  ['image/gif', '.gif'],
]);

function failure({ sourceUrl, groupId, messageId, error }) {
  return {
    id: randomUUID(), groupId: String(groupId || ''), messageId: String(messageId || ''),
    kind: 'image', sourceUrl: sourceUrl || null, relativePath: null, mime: null,
    size: 0, sha256: null, status: 'failed', error: String(error || 'unknown error'),
    createdAt: Date.now(),
  };
}

export async function cacheImage({
  sourceUrl, groupId, messageId, mediaRoot,
  fetchImpl = globalThis.fetch, maxBytes = DEFAULT_MAX_BYTES,
}) {
  if (!sourceUrl || !/^https?:\/\//i.test(sourceUrl)) {
    return failure({ sourceUrl, groupId, messageId, error: 'image URL is missing or unsupported' });
  }
  if (!mediaRoot) return failure({ sourceUrl, groupId, messageId, error: 'mediaRoot is required' });
  try {
    const response = await fetchImpl(sourceUrl, { signal: AbortSignal.timeout(15000) });
    if (!response?.ok) throw new Error(`HTTP ${response?.status || 'request failed'}`);
    const mime = String(response.headers?.get?.('content-type') || '').split(';')[0].trim().toLowerCase();
    const extension = EXTENSIONS.get(mime);
    if (!extension) throw new Error(`unsupported content type: ${mime || 'unknown'}`);
    const declared = Number(response.headers?.get?.('content-length') || 0);
    if (declared > maxBytes) throw new Error('image too large');
    const body = Buffer.from(await response.arrayBuffer());
    if (body.length > maxBytes) throw new Error('image too large');
    const sha256 = createHash('sha256').update(body).digest('hex');
    const relativePath = path.join(sha256.slice(0, 2), sha256.slice(2, 4), `${sha256}${extension}`);
    const root = path.resolve(mediaRoot);
    const absolute = path.resolve(root, relativePath);
    if (!absolute.startsWith(root + path.sep)) throw new Error('unsafe media path');
    await mkdir(path.dirname(absolute), { recursive: true });
    await writeFile(absolute, body);
    return {
      id: randomUUID(), groupId: String(groupId || ''), messageId: String(messageId || ''),
      kind: 'image', sourceUrl, relativePath, mime, size: body.length, sha256,
      status: 'ready', error: null, createdAt: Date.now(),
    };
  } catch (error) {
    return failure({ sourceUrl, groupId, messageId, error: error?.message || error });
  }
}

export async function materializeMessageAttachments(message, options) {
  const attachments = [];
  let text = String(message.text || '');
  let manualOpenHint = message.manualOpenHint || null;
  for (const segment of message.segments || []) {
    if (segment?.type === 'image') {
      attachments.push(await cacheImage({
        sourceUrl: segment.data?.url || segment.data?.file,
        groupId: message.groupId,
        messageId: message.messageId,
        mediaRoot: options.mediaRoot,
        fetchImpl: options.fetchImpl,
        maxBytes: options.maxBytes,
      }));
    }
    if (segment?.type === 'json' || segment?.type === 'xml') {
      const card = parseCard(segment.data?.data ?? segment.data);
      manualOpenHint = card.hint;
      if (card.title) text = text.replace('[卡片消息]', `[卡片消息:${card.title}]`);
    }
  }
  return { ...message, text, manualOpenHint, attachments };
}
