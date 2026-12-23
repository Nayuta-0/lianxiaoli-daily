'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { findLauncher, scanNapCatCandidates, bootstrapStatus } = require('../lib/bootstrap');
function dirWith(files) { const root = fs.mkdtempSync(path.join(os.tmpdir(), 'lianxiaoli-')); for (const f of files) fs.writeFileSync(path.join(root, f), ''); return root; }
test('finds launcher.bat before compatibility launchers', () => {
  const root = dirWith(['launcher-user.bat', 'launcher.bat']);
  assert.equal(path.basename(findLauncher(root)), 'launcher.bat');
});
test('scans desktop NapCat.Shell', () => {
  const home = fs.mkdtempSync(path.join(os.tmpdir(), 'lianxiaoli-home-'));
  const root = path.join(home, 'Desktop', 'NapCat.Shell');
  fs.mkdirSync(root, { recursive: true }); fs.writeFileSync(path.join(root, 'launcher.bat'), '');
  const result = scanNapCatCandidates({ homeDir: home, downloadsDir: path.join(home, 'Downloads') });
  assert.equal(result.selectedRoot, root);
});
test('reports missing, login and connected states', () => {
  assert.equal(bootstrapStatus({ root: '', launcher: null }), 'MISSING');
  assert.equal(bootstrapStatus({ root: 'D:\\NapCat.Shell', launcher: 'launcher.bat', port3001: false, port6099: true, qqLoggedIn: false }), 'LOGIN_REQUIRED');
  assert.equal(bootstrapStatus({ root: 'D:\\NapCat.Shell', launcher: 'launcher.bat', port3001: true, port6099: true, qqLoggedIn: true }), 'CONNECTED');
});
test('accepts non-NapCat OneBot gateways', () => {
  const gateway = { type: 'snowluma', name: 'SnowLuma', root: 'D:\\SnowLuma', launcher: 'launcher.bat' };
  assert.equal(bootstrapStatus({ root: gateway.root, launcher: null, gateway, webuiUp: false }), 'FOUND');
  assert.equal(bootstrapStatus({ root: gateway.root, launcher: null, gateway, webuiUp: true }), 'LOGIN_REQUIRED');
  assert.equal(bootstrapStatus({ root: gateway.root, launcher: null, gateway, webuiUp: false, connectionReady: true, qqLoggedIn: true }), 'CONNECTED');
});
