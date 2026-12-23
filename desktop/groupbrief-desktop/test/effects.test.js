'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const path = require('node:path');

function element(id = '') {
  return {
    id,
    className: '',
    dataset: {},
    title: '',
    hidden: false,
    children: [],
    textContent: '',
    setAttribute(name, value) { this[name] = value; },
    replaceChildren(...nodes) { this.children = nodes; },
    append(...nodes) { this.children.push(...nodes); },
  };
}

test('built-in effects controllers drive status and collection feedback', () => {
  const statusRoot = element('statusMarkRoot');
  const feedback = element('collectionFeedback');
  feedback.hidden = true;
  const loaderRoot = element('collectionLoaderRoot');
  const elements = { statusMarkRoot: statusRoot, collectionFeedback: feedback, collectionLoaderRoot: loaderRoot };
  global.document = {
    getElementById: (id) => elements[id] || null,
    createElement: () => element(),
  };
  global.window = {};
  try {
    require(path.join(__dirname, '..', 'public', 'effects.js'));
    assert.ok(global.window.StatusMarkController);
    assert.ok(global.window.LatticeLoaderController);
    assert.equal(statusRoot.dataset.status, 'running');
    global.window.StatusMarkController.setStatus('done');
    assert.equal(statusRoot.dataset.status, 'done');
    assert.equal(statusRoot.title, '已连接');

    assert.equal(feedback.hidden, true);
    global.window.LatticeLoaderController.show();
    assert.equal(feedback.hidden, false);
    assert.equal(loaderRoot.children[0].dataset.status, 'working');
    global.window.LatticeLoaderController.setStatus('done');
    assert.equal(loaderRoot.children[0].dataset.status, 'done');
    global.window.LatticeLoaderController.hide();
    assert.equal(feedback.hidden, true);
  } finally {
    delete global.document;
    delete global.window;
  }
});
