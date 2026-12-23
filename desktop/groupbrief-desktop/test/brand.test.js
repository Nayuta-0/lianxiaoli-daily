'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const read = (name) => fs.readFileSync(path.join(__dirname, '..', name), 'utf8');
test('brand surfaces use Lianxiaoli and DUT subtitle', () => {
  assert.match(read('public/index.html'), /<title>连小理日报/);
  assert.match(read('public/index.html'), /大连理工大学/);
  assert.match(read('VERSION.txt'), /1\.3\.1-lianxiaoli\.1/);
  assert.match(read('README.md'), /海纳百川/);
});









