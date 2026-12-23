'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { calendarDateForItem } = require('../lib/calendar-item-date.js');

test('todo uses the day its source message was collected, not its due date', () => {
  const collectedAt = new Date(2026, 9, 22, 14, 30).getTime();
  const todo = {
    due: '2026-11-05',
    createdAt: new Date(2026, 9, 23, 9, 0).getTime(),
    source: { time: collectedAt, message_id: 'm1' },
  };

  assert.equal(calendarDateForItem(todo), '2026-10-22');
});

test('todo falls back to creation time when source time is unavailable', () => {
  const createdAt = new Date(2026, 10, 3, 8, 0).getTime();
  assert.equal(calendarDateForItem({ due: '2026-12-01', createdAt, source: null }), '2026-11-03');
});
