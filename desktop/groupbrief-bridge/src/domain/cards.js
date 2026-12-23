const CARD_HINT = '需打开 QQ 或原应用查看卡片内容';

export function parseCard(input) {
  let data = input;
  if (typeof data === 'string') {
    try { data = JSON.parse(data); } catch { data = null; }
  }
  if (data && typeof data === 'object' && typeof data.data === 'string') {
    try { data = JSON.parse(data.data); } catch { /* keep object */ }
  }
  const meta = data && typeof data === 'object' && data.meta && typeof data.meta === 'object'
    ? data.meta
    : {};
  const candidates = [meta.news, meta.detail_1, meta.detail, meta, data]
    .filter((value) => value && typeof value === 'object');
  const value = (key) => {
    for (const candidate of candidates) {
      const found = candidate[key];
      if (typeof found === 'string' && found.trim()) return found.trim();
    }
    return '';
  };
  const title = value('title') || value('prompt');
  return {
    title: title.slice(0, 300),
    description: (value('desc') || value('description') || value('summary')).slice(0, 1000),
    url: value('jumpUrl') || value('url') || null,
    thumbnailUrl: value('preview') || value('thumbnailUrl') || null,
    hint: CARD_HINT,
  };
}
