'use strict';

/**
 * 中文消息 -> 待办 / 通知
 *
 * 纯规则实现，离线可用、无 API key 依赖。
 * AI 总结结果可由 /api/ingest 注入，优先级高于规则抽取。
 */

const WEEKDAY = { 一: 1, 二: 2, 三: 3, 四: 4, 五: 5, 六: 6, 日: 7, 天: 7, 1: 1, 2: 2, 3: 3, 4: 4, 5: 5, 6: 6, 7: 7 };

const TODO_VERBS =
  /(记得|切记|务必|请|需要|需|尽快|及时|麻烦|帮忙|协助|提交|上交|上报|完成|做完|处理|跟进|准备|确认|回复|填写|领取|参加|打卡|反馈|审核|检查|整理|发我|给我|发一下|搞定|落实|对接|安排一下|看一下|改一下|补一下|统计)/g;

const NOTICE_MARKS =
  /(通知|公告|公示|通报|温馨提示|各位|全员|请注意|如下|届时|将于|开展|举办|召开|放假|调休|变更|调整|上线|维护|停机|升级|暂停|恢复|启用|截止|报名|申领|结果|名单|排期|值班)/g;

const pad = (n) => String(n).padStart(2, '0');
const fmtDate = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;

function startOfToday(now) {
  const d = new Date(now);
  d.setHours(0, 0, 0, 0);
  return d;
}
function addDays(d, n) {
  const x = new Date(d);
  x.setDate(x.getDate() + n);
  return x;
}

function parseTime(text) {
  let hour = null;
  let minute = 0;
  const m1 = text.match(/(\d{1,2})\s*[点時时]\s*(?:(\d{1,2})\s*分?)?/);
  if (m1) {
    hour = Number(m1[1]);
    minute = m1[2] ? Number(m1[2]) : 0;
  } else {
    const m2 = text.match(/(?<!\d)(\d{1,2}):(\d{2})(?!\d)/);
    if (m2) {
      hour = Number(m2[1]);
      minute = Number(m2[2]);
    }
  }
  if (hour == null || hour > 23 || minute > 59) return null;
  if (/(下午|傍晚|晚上|晚间|今晚|夜间)/.test(text) && hour < 12) hour += 12;
  if (/(上午|早上|早晨|凌晨)/.test(text) && hour === 12) hour = 0;
  return `${pad(hour)}:${pad(minute)}`;
}

/** 解析中文时间表达，返回 { date:'YYYY-MM-DD', time:'HH:mm'|null, matched:string } | null */
function parseDue(text, now = new Date()) {
  const today = startOfToday(now);
  let date = null;
  let matched = null;

  if (/今天|今日|今晚|今天内|当日/.test(text)) {
    date = today;
    matched = '今天';
  } else if (/明[天日]|明晚|明日/.test(text)) {
    date = addDays(today, 1);
    matched = '明天';
  } else if (/大后天/.test(text)) {
    date = addDays(today, 3);
    matched = '大后天';
  } else if (/后天/.test(text)) {
    date = addDays(today, 2);
    matched = '后天';
  }

  if (!date) {
    const m = text.match(/下?\s*(?:周|星期|礼拜)\s*([一二三四五六日天1-7])/);
    if (m) {
      const target = WEEKDAY[m[1]];
      const cur = now.getDay() === 0 ? 7 : now.getDay();
      let delta = target - cur;
      if (/下\s*(?:周|星期|礼拜)/.test(m[0])) delta += 7;
      else if (delta < 0) delta += 7;
      date = addDays(today, delta);
      matched = m[0];
    }
  }

  if (!date) {
    const m = text.match(/(\d{1,2})\s*月\s*(\d{1,2})\s*[日号]/);
    if (m) {
      const mo = Number(m[1]);
      const da = Number(m[2]);
      if (mo >= 1 && mo <= 12 && da >= 1 && da <= 31) {
        let d = new Date(now.getFullYear(), mo - 1, da);
        if (d < addDays(today, -1)) d = new Date(now.getFullYear() + 1, mo - 1, da);
        date = d;
        matched = m[0];
      }
    }
  }

  if (!date) {
    const m = text.match(/(?<!\d)(\d{1,2})[/-](\d{1,2})(?!\d)/);
    if (m) {
      const mo = Number(m[1]);
      const da = Number(m[2]);
      if (mo >= 1 && mo <= 12 && da >= 1 && da <= 31) {
        let d = new Date(now.getFullYear(), mo - 1, da);
        if (d < addDays(today, -1)) d = new Date(now.getFullYear() + 1, mo - 1, da);
        date = d;
        matched = m[0];
      }
    }
  }

  if (!date) {
    const m = text.match(/(\d{1,3})\s*天(?:之)?内/);
    if (m) {
      date = addDays(today, Number(m[1]));
      matched = m[0];
    }
  }

  if (!date && /(月底|月末|月尾)/.test(text)) {
    let d = new Date(now.getFullYear(), now.getMonth() + 1, 0);
    if (d < today) d = new Date(now.getFullYear(), now.getMonth() + 2, 0);
    date = d;
    matched = '月底';
  }

  if (!date) return null;
  return { date: fmtDate(date), time: parseTime(text), matched };
}

function countMatches(text, re) {
  const m = text.match(re);
  return m ? m.length : 0;
}

function makeTitle(text) {
  let t = text.replace(/\[(图片|表情|语音|视频|文件|引用|卡片消息|戳一戳)[^\]]*\]/g, ' ').trim();
  if (!t) t = text.trim();
  const cut = t.search(/[。！？!?\n；;]/);
  if (cut > 8) t = t.slice(0, cut);
  if (t.length > 60) t = t.slice(0, 60) + '…';
  return t.trim();
}

/**
 * 分析一条消息。
 * @param {Object} msg {text, type:'group'|'private', group_id, group_name, user_id, sender, time, message_id, raw}
 * @param {String} selfId 机器人 QQ
 * @returns {null | {kind:'todo'|'notice', ...}} 无信号时返回 null，避免噪音
 */
function analyze(msg, selfId) {
  const text = (msg.text || '').trim();
  if (!text) return null;

  const raw = Array.isArray(msg.raw) ? msg.raw : null;
  const atMe = raw ? raw.some((s) => s.type === 'at' && String(s.data && s.data.qq) === String(selfId)) : false;
  const atAll = raw ? raw.some((s) => s.type === 'at' && String(s.data && s.data.qq) === 'all') : false;
  const due = parseDue(text, new Date(msg.time || Date.now()));

  let todo = 0;
  let notice = 0;

  if (atMe) todo += 2.5;
  if (atAll) notice += 1.2;
  if (msg.type === 'private') todo += 1.2;

  todo += Math.min(countMatches(text, TODO_VERBS) * 0.8, 2.4);
  notice += Math.min(countMatches(text, NOTICE_MARKS) * 1.0, 3.0);

  if (due) {
    todo += 1.0;
    notice += 0.4;
  }
  if (/[？?]/.test(text)) todo += 0.4;
  if (/截止|deadline|DDL|前完成|之前/.test(text)) todo += 0.6;

  if (todo === 0 && notice === 0) return null;

  const kind = todo >= 1.6 && todo > notice ? 'todo' : notice >= 1.0 || notice >= todo ? 'notice' : 'notice';
  const confidence = Math.min(1, Math.max(todo, notice) / 3);

  const source = {
    message_id: msg.message_id,
    type: msg.type,
    group_id: msg.group_id || null,
    group_name: msg.group_name || '',
    user_id: msg.user_id || null,
    sender: msg.sender || '',
    time: msg.time || Date.now(),
    raw_text: text,
  };

  if (kind === 'todo') {
    return {
      kind: 'todo',
      title: makeTitle(text),
      due: due ? due.date : null,
      due_time: due ? due.time : null,
      note: '',
      confidence,
      source,
    };
  }
  return {
    kind: 'notice',
    title: makeTitle(text),
    body: text,
    confidence,
    source,
  };
}

module.exports = { analyze, parseDue, parseTime, renderTitle: makeTitle };
