'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { resolveWorkBuddy, parseJson, normalizeSummary } = require('../lib/workbuddy');

test('finds LearnBuddy CLI in a standard install layout', () => {
  const fakeProgramFiles = fs.mkdtempSync(path.join(os.tmpdir(), 'lianxiaoli-buddy-'));
  const cli = path.join(fakeProgramFiles, 'LearnBuddy', 'resources', 'app.asar.unpacked', 'cli', 'bin', 'codebuddy');
  fs.mkdirSync(path.dirname(cli), { recursive: true });
  fs.writeFileSync(cli, '#!/usr/bin/env node\n', 'utf8');
  const resolved = resolveWorkBuddy({
    env: { ProgramFiles: fakeProgramFiles, LOCALAPPDATA: path.join(fakeProgramFiles, 'local'), USERPROFILE: path.join(fakeProgramFiles, 'home') },
  });
  assert.equal(resolved.available, true);
  assert.equal(resolved.cli, cli);
});

test('honors explicit WORKBUDDY_CLI and falls back gracefully when missing', () => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'lianxiaoli-buddy-env-'));
  const cli = path.join(root, 'codebuddy');
  fs.writeFileSync(cli, '#!/usr/bin/env node\n', 'utf8');
  const resolved = resolveWorkBuddy({
    env: { WORKBUDDY_CLI: cli, WORKBUDDY_NODE: process.execPath, WORKBUDDY_MODEL: 'test-model' },
  });
  assert.equal(resolved.available, true);
  assert.equal(resolved.cli, cli);
  assert.equal(resolved.node, process.execPath);
  assert.equal(resolved.model, 'test-model');
  assert.equal(resolveWorkBuddy({ env: { WORKBUDDY_CLI: cli } }).model, 'kimi-k2.5');

  const missing = resolveWorkBuddy({
    env: { ProgramFiles: path.join(root, 'nope'), LOCALAPPDATA: path.join(root, 'nope2'), USERPROFILE: path.join(root, 'nope3') },
  });
  assert.equal(missing.available, false);
  assert.equal(missing.cli, '');
});

test('accepts fenced arrays and typed items from WorkBuddy models', () => {
  const raw = '```json\n[\n  {"type":"todo","content":"周五前交作业","deadline":"2026-12-25","source_message_ids":[1]},\n  {"type":"notice","content":"班会通知","source_message_ids":"2"}\n]\n```';
  const summary = normalizeSummary(parseJson(raw));
  assert.equal(summary.todos.length, 1);
  assert.equal(summary.todos[0].title, '周五前交作业');
  assert.deepEqual(summary.todos[0].source_message_ids, ['1']);
  assert.equal(summary.notices.length, 1);
  assert.equal(summary.notices[0].title, '班会通知');
  assert.deepEqual(summary.notices[0].source_message_ids, ['2']);
});

test('accepts the documented todos/notices object shape', () => {
  const summary = normalizeSummary({ todos: [{ title: 'A' }], notices: [] });
  assert.equal(summary.todos.length, 1);
  assert.equal(summary.todos[0].title, 'A');
});

test('normalizes model-specific content/channel/announcements fields', () => {
  const summary = normalizeSummary({
    todos: [{ type: 'todo', content: '周五前交作业', channel: '测试群', source_message_ids: ['1'], note: 'n' }],
    announcements: [{ type: 'notice', content: '班会通知', source_message_ids: ['2'] }],
  });
  assert.equal(summary.todos[0].title, '周五前交作业');
  assert.equal(summary.todos[0].group_name, '测试群');
  assert.equal(summary.todos[0].detail, 'n');
  assert.equal(summary.notices[0].title, '班会通知');
  assert.equal(summary.notices[0].body, '班会通知');
});
