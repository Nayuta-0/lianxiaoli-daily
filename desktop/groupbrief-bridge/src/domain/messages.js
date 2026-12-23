const CARD_HINT = '需打开 QQ 或原应用查看卡片内容';

export function renderSegments(segments) {
  if (!Array.isArray(segments)) return { text: '', manualOpenHint: null };
  let manualOpenHint = null;
  const text = segments.map((segment) => {
    if (!segment || typeof segment !== 'object') return '';
    const data = segment.data && typeof segment.data === 'object' ? segment.data : {};
    switch (segment.type) {
      case 'text':
        return typeof data.text === 'string' ? data.text : '';
      case 'at':
        if (data.qq === 'all') return '@all';
        return data.qq != null ? `@${data.qq}` : '@';
      case 'image':
        return data.summary ? `[图片:${data.summary}]` : '[图片]';
      case 'mface':
      case 'face':
        return '[表情]';
      case 'record':
        return '[语音]';
      case 'video':
        return '[视频]';
      case 'file':
        return data.file ? `[文件:${data.file}]` : '[文件]';
      case 'reply':
        return '[引用]';
      case 'forward':
        return '[合并转发]';
      case 'poke':
        return '[戳一戳]';
      case 'json':
      case 'xml':
        manualOpenHint = CARD_HINT;
        return '[卡片消息]';
      default:
        return '';
    }
  }).join('');
  return { text, manualOpenHint };
}

export function normalizeEvent(event, groupName = '') {
  if (!event || event.post_type !== 'message') return null;
  const segments = Array.isArray(event.message) ? event.message : [];
  const rendered = renderSegments(segments);
  const sender = event.sender && typeof event.sender === 'object' ? event.sender : {};
  const isGroup = event.message_type === 'group';
  return {
    groupId: isGroup && event.group_id != null ? String(event.group_id) : '',
    groupName: isGroup ? String(groupName || '') : '',
    messageId: event.message_id != null ? String(event.message_id) : '',
    sentAt: Number(event.time || 0) * 1000,
    senderId: sender.user_id != null ? String(sender.user_id) : '',
    senderName: String(sender.card || sender.nickname || sender.user_id || ''),
    text: rendered.text,
    segments,
    messageType: isGroup ? 'group' : 'private',
    manualOpenHint: rendered.manualOpenHint,
  };
}
