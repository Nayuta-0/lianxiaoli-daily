'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { filterCalendar } = require('../public/calendar-data.js');

test('calendar keeps only items from selected groups', () => {
  const calendar = {
    year: 2026,
    month: 10,
    days: {
      '2026-10-22': {
        todos: [
          { id: 'a', source: { group_name: '已选群' } },
          { id: 'b', source: { group_name: '未选群' } },
        ],
        notices: [
          { id: 'c', source: { group_name: '已选群' } },
          { id: 'd', source: { group_name: '未选群' } },
        ],
      },
      '2026-10-23': {
        todos: [{ id: 'e', source: { group_name: '未选群' } }],
        notices: [],
      },
    },
  };

  const actual = filterCalendar(calendar, new Set(['已选群']));

  assert.deepEqual(actual.days, {
    '2026-10-22': {
      todos: [{ id: 'a', source: { group_name: '已选群' } }],
      notices: [{ id: 'c', source: { group_name: '已选群' } }],
    },
  });
});
