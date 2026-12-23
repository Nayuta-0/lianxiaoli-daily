'use strict';

const { spawnSync } = require('node:child_process');
const path = require('node:path');
const fs = require('node:fs');

const DEFAULT_MODEL = 'kimi-k2.5';
const ACTION_RE = /通知|报名|截止|作业|考试|会议|活动|领取|提交|上课|停课|开会|讲座|比赛|招新|面试|缴费|材料|文件|安排|时间|地点|请|务必|需要|记得|提醒|DDL|deadline/i;
const CLI_SUBPATHS = [
  ['resources', 'app.asar.unpacked', 'cli', 'bin', 'codebuddy'],
  ['resources', 'app.asar.unpacked', 'cli', 'dist', 'codebuddy.js'],
  ['resources', 'app.asar.unpacked', 'cli', 'dist', 'codebuddy.cjs'],
];
const INSTALL_NAMES = ['LearnBuddy', 'WorkBuddy', 'CodeBuddy', 'learnbuddy', 'workbuddy', 'codebuddy'];

function isFile(file) {
  try { return fs.statSync(file).isFile(); } catch { return false; }
}

function firstFile(candidates) {
  for (const candidate of candidates) {
    if (candidate && isFile(candidate)) return path.resolve(candidate);
  }
  return '';
}

/**
 * 解析 WorkBuddy/CodeBuddy CLI 与 Node。
 * 支持 WORKBUDDY_NODE / WORKBUDDY_CLI / WORKBUDDY_MODEL 环境变量。
 * 没有安装 WorkBuddy 时返回 available:false，其余功能不受影响。
 */
function resolveWorkBuddy({ env = process.env, homeDir = '' } = {}) {
  const home = homeDir || env.USERPROFILE || env.HOME || '';
  const bases = [];
  const addBase = (dir) => {
    if (!dir) return;
    for (const name of INSTALL_NAMES) {
      const full = path.join(dir, name);
      if (!bases.includes(full)) bases.push(full);
    }
  };
  addBase(env.ProgramFiles);
  addBase(env['ProgramFiles(x86)']);
  addBase(env.LOCALAPPDATA ? path.join(env.LOCALAPPDATA, 'Programs') : '');
  addBase(env.LOCALAPPDATA);
  addBase(env.APPDATA);
  addBase(env.WORKBUDDY_HOME);
  addBase(env.LEARNBUDDY_HOME);
  addBase(env.CODEBUDDY_HOME);
  if (home) {
    addBase(path.join(home, 'AppData', 'Local', 'Programs'));
    addBase(path.join(home, 'AppData', 'Local'));
  }

  const explicitCli = String(env.WORKBUDDY_CLI || env.CODEBUDDY_CLI || '').trim();
  const cliCandidates = [];
  if (explicitCli) cliCandidates.push(explicitCli);
  for (const base of bases) {
    for (const sub of CLI_SUBPATHS) cliCandidates.push(path.join(base, ...sub));
  }
  const cli = firstFile(cliCandidates);

  const explicitNode = String(env.WORKBUDDY_NODE || env.CODEBUDDY_NODE || '').trim();
  const defaultNode = path.join(home || '', '.workbuddy', 'binaries', 'node', 'versions', '22.22.2', 'node.exe');
  const nodeCandidates = [
    explicitNode,
    defaultNode,
    path.join(env.ProgramFiles || '', 'nodejs', 'node.exe'),
    path.join(env.LOCALAPPDATA || '', 'Programs', 'nodejs', 'node.exe'),
  ];
  const node = firstFile(nodeCandidates) || process.execPath;
  const model = String(env.WORKBUDDY_MODEL || env.CODEBUDDY_MODEL || DEFAULT_MODEL).trim() || DEFAULT_MODEL;
  return { available: Boolean(cli), cli, node, model };
}

function bridgeToken() {
  const file = path.join(process.env.LOCALAPPDATA || '', 'GroupBriefBridge', 'bridge-config.json');
  return JSON.parse(fs.readFileSync(file, 'utf8')).bridgeToken;
}

async function bridgeJson(url, token, options = {}) {
  const response = await fetch(url, {
    ...options,
    headers: { Authorization: `Bearer ${token}`, 'content-type': 'application/json', ...(options.headers || {}) },
  });
  const body = await response.json().catch(() => ({}));
  if (!response.ok) throw new Error(body?.error?.message || `Bridge HTTP ${response.status}`);
  return body;
}

function parseJson(text) {
  const raw = String(text || '').trim();
  const unfenced = raw.replace(/^```(?:json)?\s*/i, '').replace(/\s*```$/, '').trim();
  try { return JSON.parse(unfenced); } catch { /* try extracting a JSON value below */ }
  const arrayStart = unfenced.indexOf('[');
  const arrayEnd = unfenced.lastIndexOf(']');
  if (arrayStart >= 0 && arrayEnd > arrayStart) {
    try { return JSON.parse(unfenced.slice(arrayStart, arrayEnd + 1)); } catch { }
  }
  const start = unfenced.indexOf('{');
  const end = unfenced.lastIndexOf('}');
  if (start >= 0 && end > start) {
    try { return JSON.parse(unfenced.slice(start, end + 1)); } catch { }
  }
  throw new Error('WorkBuddy 未返回可解析的 JSON');
}

function asList(value) {
  if (Array.isArray(value)) return value.map(String);
  if (value == null || value === '') return [];
  return [String(value)];
}

function normalizeItems(items, fallbackType = '') {
  const out = [];
  for (const raw of Array.isArray(items) ? items : []) {
    if (typeof raw === 'string') {
      out.push({ title: raw, detail: '', deadline: null, group_name: '', source_message_ids: [] });
      continue;
    }
    if (!raw || typeof raw !== 'object') continue;
    const title = String(raw.title || raw.content || raw.text || '').trim();
    if (!title) continue;
    const type = String(raw.type || raw.kind || fallbackType).toLowerCase();
    const sourceIds = asList(raw.source_message_ids ?? raw.sourceMessageIds ?? raw.source_id ?? raw.sourceId);
    const base = {
      title,
      detail: String(raw.detail || raw.note || raw.body || ''),
      deadline: raw.deadline || raw.due || null,
      group_name: String(raw.group_name || raw.groupName || raw.channel || ''),
      source_message_ids: sourceIds,
    };
    if (/notice|通知|announce/.test(type) || fallbackType === 'notice') {
      out.push({ ...base, body: String(raw.body || raw.detail || raw.content || raw.note || '') });
    } else if (/todo|task|待办|action/.test(type) || fallbackType === 'todo') {
      out.push(base);
    }
  }
  return out;
}

/** 兼容 {todos,notices}、{todos,announcements} 与 [{type,content,...}] 等模型输出。 */
function normalizeSummary(value) {
  if (Array.isArray(value)) {
    return {
      todos: normalizeItems(value.filter((item) => /todo|task|待办|action/i.test(String(item?.type || item?.kind || '')))),
      notices: normalizeItems(value.filter((item) => /notice|通知|announce/i.test(String(item?.type || item?.kind || ''))), 'notice'),
    };
  }
  if (value && typeof value === 'object') {
    const todos = Array.isArray(value.todos) ? value.todos : (Array.isArray(value.todo) ? value.todo : null);
    const notices = Array.isArray(value.notices) ? value.notices
      : (Array.isArray(value.announcements) ? value.announcements : (Array.isArray(value.notice) ? value.notice : null));
    if (todos || notices) {
      return {
        todos: normalizeItems(todos, 'todo'),
        notices: normalizeItems(notices, 'notice'),
      };
    }
    if (typeof value.content === 'string' && /[\[{]/.test(value.content)) {
      try { return normalizeSummary(parseJson(value.content)); } catch { /* fall through */ }
    }
    if (value.type) return normalizeSummary([value]);
  }
  throw new Error('WorkBuddy 返回结构无法识别，需要 todos/notices 或带 type 的数组');
}

async function summarizeWithWorkBuddy({ days = 3, bridgeUrl = 'http://127.0.0.1:8787', historyProvider = null, node = null, cli = null, model = null, env = process.env } = {}) {
  const resolved = resolveWorkBuddy({ env });
  const nodePath = node || resolved.node;
  const cliPath = cli || resolved.cli;
  const modelName = model || resolved.model;
  if (!cliPath) {
    throw new Error('未找到 WorkBuddy CLI。请安装 WorkBuddy，或设置 WORKBUDDY_CLI 指向 cli/bin/codebuddy（或 cli/dist/codebuddy.js）。');
  }
  const end = Date.now();
  const start = end - Number(days) * 24 * 60 * 60 * 1000;
  let groups = [];
  let messages = [];
  let failedGroups = [];
  if (historyProvider) {
    groups = await historyProvider.groups();
    const history = await historyProvider.messages(groups, start, end);
    messages = history.messages || [];
    failedGroups = history.failedGroups || [];
  } else {
    const token = bridgeToken();
    groups = (await bridgeJson(`${bridgeUrl}/api/v1/groups`, token)).groups || [];
    const sync = await bridgeJson(`${bridgeUrl}/api/v1/sync`, token, {
      method: 'POST', body: JSON.stringify({ group_ids: groups.map((g) => String(g.group_id)), start_at: start, end_at: end }),
    });
    const failedIds = new Set((sync.groups || []).filter((g) => g.error).map((g) => String(g.group_id)));
    failedGroups = groups.filter((g) => failedIds.has(String(g.group_id))).map((g) => g.group_name);
    for (const group of groups) {
      if (failedIds.has(String(group.group_id))) continue;
      try {
        const q = new URLSearchParams({ group_id: String(group.group_id), start_at: String(start), end_at: String(end), limit: '2000' });
        const data = await bridgeJson(`${bridgeUrl}/api/v1/messages?${q}`, token);
        for (const message of data.messages || []) messages.push({ ...message, groupName: group.group_name });
      } catch { }
    }
  }
  const candidates = messages.filter((m) => m.manualOpenHint || (String(m.text || '').length >= 6 && ACTION_RE.test(String(m.text || ''))))
    .sort((a, b) => a.sentAt - b.sentAt).slice(0, 900);
  const fmt = new Intl.DateTimeFormat('zh-CN', { timeZone: 'Asia/Shanghai', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit' });
  const lines = candidates.map((m) => `[id=${m.messageId}] [${fmt.format(new Date(m.sentAt))}] [${m.groupName}] ${m.senderName}: ${String(m.text || '').slice(0, 360)}${m.manualOpenHint ? ' [卡片/需打开原应用]' : ''}`);
  const schema = JSON.stringify({
    type: 'object', properties: {
      todos: { type: 'array', items: { type: 'object', properties: { title:{type:'string'}, detail:{type:'string'}, deadline:{type:['string','null']}, group_name:{type:'string'}, source_message_ids:{type:'array',items:{type:'string'}} }, required:['title','detail','deadline','group_name','source_message_ids'] } },
      notices: { type: 'array', items: { type: 'object', properties: { title:{type:'string'}, body:{type:'string'}, group_name:{type:'string'}, source_message_ids:{type:'array',items:{type:'string'}} }, required:['title','body','group_name','source_message_ids'] } },
    }, required:['todos','notices'],
  });
  const prompt = `你是 QQ 群消息整理助手。只根据下面 ${days} 天内的真实消息，提取需要行动的待办和重要通知。过滤闲聊、游戏吹水和无意义内容。每条必须有 source_message_ids。不要编造；信息不足时明确说明。deadline 用 ISO-8601，无法确定就 null。卡片只总结可见内容并提示打开 QQ。输出严格 JSON。\n\n消息：\n${lines.join('\n')}`;
  const args = [cliPath, '-p'];
  if (modelName) args.push('--model', modelName);
  args.push('--tools', '', '--output-format', 'text', '--json-schema', schema, prompt);
  const result = spawnSync(nodePath, args, {
    encoding: 'utf8', timeout: 240000, maxBuffer: 8 * 1024 * 1024, windowsHide: true,
    env: { ...env, CODEBUDDY_SKIP_GIT_BASH_CHECK: '1' },
  });
  if (result.error) throw new Error(`WorkBuddy 调用失败: ${result.error.message}`);
  if (result.status !== 0) throw new Error(`WorkBuddy 调用失败: ${String(result.stderr || '').slice(0, 300)}`);
  if (env.WORKBUDDY_DEBUG) console.error('[workbuddy] raw output:', String(result.stdout || '').slice(0, 2000));
  const summary = normalizeSummary(parseJson(result.stdout));
  const idToGroup = new Map(messages.map((message) => [String(message.messageId), message.groupName]));
  const idToMessage = new Map(messages.map((message) => [String(message.messageId), message]));
  const enrich = (item) => {
    const sourceId = String((item.source_message_ids || [])[0]);
    const original = idToMessage.get(sourceId);
    return { ...item, group_name: item.group_name || idToGroup.get(sourceId) || '', source_time: original?.sentAt || null };
  };
  return {
    days, startAt: start, endAt: end,
    todos: (summary.todos || []).filter((x) => x.title && (x.source_message_ids || []).length).map(enrich),
    notices: (summary.notices || []).filter((x) => x.title && (x.source_message_ids || []).length).map(enrich),
    coverage: { groups: groups.length, failedGroups, messages: messages.length, candidates: candidates.length },
  };
}

module.exports = { summarizeWithWorkBuddy, resolveWorkBuddy, parseJson, normalizeSummary };
