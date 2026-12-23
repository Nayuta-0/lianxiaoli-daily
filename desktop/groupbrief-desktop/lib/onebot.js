'use strict';

/**
 * OneBot v11 消息渲染：把消息段数组压成可读文本。
 */

function renderMessage(msg) {
  if (typeof msg === 'string') return msg;
  if (!Array.isArray(msg)) return '';
  return msg
    .map((seg) => {
      const d = seg.data || {};
      switch (seg.type) {
        case 'text':
          return d.text || '';
        case 'at':
          return d.qq ? '@' + d.qq : '@all';
        case 'image':
          return d.summary ? '[图片:' + d.summary + ']' : '[图片]';
        case 'mface':
        case 'face':
          return '[表情]';
        case 'record':
          return '[语音]';
        case 'video':
          return '[视频]';
        case 'file':
          return '[文件:' + (d.file || '') + ']';
        case 'reply':
          return '[引用]';
        case 'json':
        case 'xml':
          return '[卡片消息]';
        case 'poke':
          return '[戳一戳]';
        default:
          return '[' + seg.type + ']';
      }
    })
    .join('');
}

/** 是否 @ 了指定 QQ（all 也算命中，群公告常用） */
function atTarget(msg, selfId) {
  if (!Array.isArray(msg)) return false;
  return msg.some((seg) => {
    if (seg.type !== 'at') return false;
    const qq = seg.data && seg.data.qq;
    return qq === 'all' || String(qq) === String(selfId);
  });
}

module.exports = { renderMessage, atTarget };
