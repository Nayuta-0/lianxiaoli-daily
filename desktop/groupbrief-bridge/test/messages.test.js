import test from 'node:test';
import assert from 'node:assert/strict';
import { normalizeEvent, renderSegments } from '../src/domain/messages.js';

test('normalizes text, mentions, images, replies, and cards', () => {
  const message = normalizeEvent({
    post_type: 'message',
    message_type: 'group',
    group_id: 123,
    message_id: 456,
    time: 1792588800,
    sender: { user_id: 789, card: '小明' },
    message: [
      { type: 'reply', data: { id: '1' } },
      { type: 'at', data: { qq: '2257324694' } },
      { type: 'text', data: { text: ' 明天交表' } },
      { type: 'image', data: { summary: '表格.png', url: 'http://127.0.0.1/image' } },
      { type: 'json', data: { data: '{"meta":{}}' } },
    ],
  }, '测试群');

  assert.equal(message.groupId, '123');
  assert.equal(message.groupName, '测试群');
  assert.equal(message.messageId, '456');
  assert.equal(message.sentAt, 1792588800000);
  assert.equal(message.senderId, '789');
  assert.equal(message.senderName, '小明');
  assert.equal(message.text, '[引用]@2257324694 明天交表[图片:表格.png][卡片消息]');
  assert.equal(message.manualOpenHint, '需打开 QQ 或原应用查看卡片内容');
  assert.equal(message.segments.length, 5);
});

test('ignores malformed segments and falls back to nickname', () => {
  const result = renderSegments([
    null,
    { type: 'text', data: { text: '正文' } },
    { type: 'unknown', data: {} },
  ]);
  assert.equal(result.text, '正文');
  assert.equal(result.manualOpenHint, null);

  const message = normalizeEvent({
    post_type: 'message', message_type: 'group', group_id: 1, message_id: 2,
    time: 1, sender: { user_id: 3, nickname: '昵称' }, message: [],
  });
  assert.equal(message.senderName, '昵称');
});

test('returns null for non-message events', () => {
  assert.equal(normalizeEvent({ post_type: 'notice' }), null);
});
