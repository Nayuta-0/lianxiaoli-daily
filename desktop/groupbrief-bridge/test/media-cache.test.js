import test from 'node:test';
import assert from 'node:assert/strict';
import { mkdtemp, readFile, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import path from 'node:path';
import { cacheImage, materializeMessageAttachments } from '../src/media/cache.js';

test('rejects oversized images and records a failed attachment', async () => {
  const root = await mkdtemp(path.join(tmpdir(), 'groupbrief-media-'));
  const result = await cacheImage({
    sourceUrl: 'http://127.0.0.1/image.png', groupId: '1', messageId: '2',
    mediaRoot: root, maxBytes: 4,
    fetchImpl: async () => new Response(Buffer.alloc(5), { headers: { 'content-type': 'image/png' } }),
  });
  assert.equal(result.status, 'failed');
  assert.match(result.error, /too large|size|超过/i);
  await rm(root, { recursive: true, force: true });
});

test('caches a valid image below the media root', async () => {
  const root = await mkdtemp(path.join(tmpdir(), 'groupbrief-media-'));
  const body = Buffer.from('fake-png-data');
  const result = await cacheImage({
    sourceUrl: 'http://127.0.0.1/a.png', groupId: '1', messageId: '2',
    mediaRoot: root,
    fetchImpl: async () => new Response(body, { headers: { 'content-type': 'image/png' } }),
  });
  assert.equal(result.status, 'ready');
  assert.equal(result.mime, 'image/png');
  assert.equal(result.size, body.length);
  const absolute = path.resolve(root, result.relativePath);
  assert.ok(absolute.startsWith(path.resolve(root) + path.sep));
  assert.deepEqual(await readFile(absolute), body);
  await rm(root, { recursive: true, force: true });
});

test('missing URL and non-image responses fail without throwing', async () => {
  const root = await mkdtemp(path.join(tmpdir(), 'groupbrief-media-'));
  const missing = await cacheImage({ sourceUrl: '', mediaRoot: root, groupId: '1', messageId: '2' });
  assert.equal(missing.status, 'failed');
  const html = await cacheImage({
    sourceUrl: 'http://127.0.0.1/page', mediaRoot: root, groupId: '1', messageId: '3',
    fetchImpl: async () => new Response('<html>', { headers: { 'content-type': 'text/html' } }),
  });
  assert.equal(html.status, 'failed');
  await rm(root, { recursive: true, force: true });
});

test('materializes images and card title without executing card data', async () => {
  const root = await mkdtemp(path.join(tmpdir(), 'groupbrief-media-'));
  const message = {
    groupId: '1', messageId: '2', text: '[图片][卡片消息]', manualOpenHint: '需打开 QQ 或原应用查看卡片内容',
    segments: [
      { type: 'image', data: { url: 'http://127.0.0.1/a.png' } },
      { type: 'json', data: { data: '{"meta":{"news":{"title":"招新通知"}}}' } },
    ],
  };
  const result = await materializeMessageAttachments(message, {
    mediaRoot: root,
    fetchImpl: async () => new Response(Buffer.from('x'), { headers: { 'content-type': 'image/png' } }),
  });
  assert.equal(result.attachments.length, 1);
  assert.equal(result.text, '[图片][卡片消息:招新通知]');
  await rm(root, { recursive: true, force: true });
});
