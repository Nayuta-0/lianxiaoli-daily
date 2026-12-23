import test from 'node:test';
import assert from 'node:assert/strict';
import { validateSummary } from '../src/domain/summaries.js';

const valid = {
  todos: [{ category: 'todo', title: '周五前提交报名表', source_message_ids: ['10'], group_id: '1' }],
  notices: [{ category: 'important_notice', title: '明天停课一天', source_message_ids: ['11'], group_id: '1' }],
  questions: [{ category: 'question', title: '实验报告在哪里提交', source_message_ids: ['12'], group_id: '1' }],
  worth_reading: [{ category: 'worth_reading', title: '校园招聘活动介绍', source_message_ids: ['13'], group_id: '1' }],
  incomplete_fields: [],
};

test('accepts a complete four-section summary', () => {
  const result = validateSummary(valid);
  assert.equal(result.ok, true);
  assert.equal(result.value.items.length, 4);
});

test('rejects name-only entries and missing source ids', () => {
  const result = validateSummary({
    ...valid,
    todos: [{ category: 'todo', title: '小明', source_message_ids: [] }],
  });
  assert.equal(result.ok, false);
  assert.match(result.errors.join(' '), /标题|source/i);
});

test('rejects invalid deadline strings', () => {
  const result = validateSummary({
    ...valid,
    todos: [{ category: 'todo', title: '周五前提交完整材料', source_message_ids: ['10'], deadline: '明天下午' }],
  });
  assert.equal(result.ok, false);
  assert.match(result.errors.join(' '), /deadline|ISO/i);
});
