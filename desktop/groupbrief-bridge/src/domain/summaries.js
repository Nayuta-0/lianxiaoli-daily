const BUCKETS = new Map([
  ['todos', 'todo'],
  ['notices', 'important_notice'],
  ['questions', 'question'],
  ['worth_reading', 'worth_reading'],
]);
const CATEGORIES = new Set(BUCKETS.values());

function normalizedTitle(value) {
  return String(value || '')
    .replace(/[\s，。！？!?、,.：:；;（）()\[\]【】“”‘’'"_-]/g, '')
    .trim();
}

export function validateSummary(payload) {
  const errors = [];
  const items = [];
  if (!payload || typeof payload !== 'object') {
    return { ok: false, errors: ['summary payload must be an object'] };
  }
  for (const [bucket, defaultCategory] of BUCKETS) {
    const list = Array.isArray(payload[bucket]) ? payload[bucket] : [];
    list.forEach((item, index) => {
      const prefix = `${bucket}[${index}]`;
      if (!item || typeof item !== 'object') {
        errors.push(`${prefix} must be an object`);
        return;
      }
      const title = String(item.title || '').trim();
      const compact = normalizedTitle(title);
      if (compact.length < 4) {
        errors.push(`${prefix}.title is too short or contains only a person name`);
      }
      const sourceIds = item.source_message_ids ?? item.sourceMessageIds;
      if (!Array.isArray(sourceIds) || sourceIds.filter((id) => String(id).trim()).length === 0) {
        errors.push(`${prefix}.source_message_ids is required`);
      }
      const category = String(item.category || defaultCategory);
      if (!CATEGORIES.has(category)) errors.push(`${prefix}.category is invalid`);
      const deadline = item.deadline ?? null;
      if (deadline != null) {
        if (!/^\d{4}-\d{2}-\d{2}T/.test(String(deadline)) || Number.isNaN(Date.parse(String(deadline)))) {
          errors.push(`${prefix}.deadline must be an ISO-8601 date-time`);
        }
      }
      const incomplete = item.incomplete_fields ?? item.incompleteFields ?? [];
      items.push({
        category,
        title,
        detail: String(item.detail || ''),
        deadline,
        groupId: item.group_id != null ? String(item.group_id) : (item.groupId != null ? String(item.groupId) : null),
        groupName: String(item.group_name || item.groupName || ''),
        sourceMessageIds: Array.isArray(sourceIds) ? sourceIds.map(String) : [],
        incompleteFields: Array.isArray(incomplete) ? incomplete.map(String) : [],
      });
    });
  }
  const incompleteFields = payload.incomplete_fields ?? payload.incompleteFields ?? [];
  return errors.length
    ? { ok: false, errors }
    : { ok: true, value: { items, incompleteFields: Array.isArray(incompleteFields) ? incompleteFields.map(String) : [] } };
}
