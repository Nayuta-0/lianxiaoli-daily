'use strict';

(function initCalendarData(root, factory) {
  const api = factory();
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.GroupBriefCalendarData = api;
})(typeof globalThis !== 'undefined' ? globalThis : this, function calendarDataFactory() {
  function filterCalendar(calendar, selectedGroupNames) {
    const selected = selectedGroupNames instanceof Set
      ? selectedGroupNames
      : new Set(selectedGroupNames || []);
    if (!selected.size) return calendar;

    const days = {};
    for (const [date, bucket] of Object.entries(calendar?.days || {})) {
      const keep = (item) => selected.has(item?.source?.group_name || '');
      const todos = (bucket?.todos || []).filter(keep);
      const notices = (bucket?.notices || []).filter(keep);
      if (todos.length || notices.length) days[date] = { todos, notices };
    }
    return { ...calendar, days };
  }

  return { filterCalendar };
});
