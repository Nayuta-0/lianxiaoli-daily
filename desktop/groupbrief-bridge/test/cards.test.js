import test from 'node:test';
import assert from 'node:assert/strict';
import { parseCard } from '../src/domain/cards.js';

test('extracts title and description from nested card JSON', () => {
  const card = parseCard('{"meta":{"news":{"title":"招新通知","desc":"报名截止周五","jumpUrl":"https://example.test"}}}');
  assert.equal(card.title, '招新通知');
  assert.equal(card.description, '报名截止周五');
  assert.equal(card.url, 'https://example.test');
  assert.match(card.hint, /QQ/);
});

test('malformed card data stays inert', () => {
  const card = parseCard('{not-json}');
  assert.equal(card.title, '');
  assert.equal(card.url, null);
  assert.match(card.hint, /QQ/);
  assert.doesNotThrow(() => parseCard(null));
});
