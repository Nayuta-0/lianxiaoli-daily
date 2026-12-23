'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const html = fs.readFileSync(path.join(__dirname, '..', 'public', 'index.html'), 'utf8');
const css = fs.readFileSync(path.join(__dirname, '..', 'public', 'styles.css'), 'utf8');
const appJs = fs.readFileSync(path.join(__dirname, '..', 'public', 'app.js'), 'utf8');
const serverJs = fs.readFileSync(path.join(__dirname, '..', 'server.js'), 'utf8');
test('contains DUT onboarding and OneBot gateway elements', () => {
  assert.match(html, /onboardingView/);
  assert.match(html, /打开 NapCat 官方下载页/);
  assert.match(html, /选择网关目录/);
  assert.match(html, /SnowLuma/);
  assert.match(html, /OneBot v11 网关/);
  assert.match(html, /海纳百川/); assert.match(html, /自强不息/); assert.match(html, /厚德笃学/); assert.match(html, /知行合一/);
  assert.match(html, /一键收集并总结/);
});

test('pending items use white text and confirmed items use gray text', () => {
  assert.match(css, /--item-active-text:\s*#fff/i);
  assert.match(css, /--item-complete-text:\s*#[0-9a-f]{6}/i);
  assert.match(css, /\.item\.todo:not\(\.done\),\s*\.item\.notice:not\(\.read\)\s*\{[^}]*color:\s*var\(--item-active-text\)/is);
  assert.match(css, /\.item\.todo\.done,\s*\.item\.notice\.read\s*\{[^}]*color:\s*var\(--item-complete-text\)/is);
  assert.doesNotMatch(css, /\.item\.done\s*\{[^}]*opacity/is);
  assert.doesNotMatch(css, /\.item\.notice\.read\s*\{[^}]*opacity/is);
});
test('calendar uses larger cells and distinct date and todo-count styles', () => {
  assert.match(html, /calendar-card/);
  assert.match(appJs, /class="day-date"/);
  assert.match(appJs, /class="day-count"/);
  assert.match(appJs, /class="folder-paper" data-id="' \+ todo\.id \+ '"/);
  assert.match(appJs, /class="item notice ' \+ \(n\.read \? 'read' : ''\)/);
  assert.match(css, /--calendar-date-text:\s*var\(--text\)/i);
  assert.match(css, /--calendar-count-text:\s*#[0-9a-f]{6}/i);
  assert.match(css, /\.calendar-card\s*\{[^}]*padding:\s*(?:1[6-9]|2\d)px/is);
  assert.match(css, /\.cal-day\s*\{[^}]*min-height:\s*(?:9\d|1\d{2})px/is);
  assert.match(css, /\.day-date\s*\{[^}]*font-size:\s*(?:1[6-9]|2\d)px/is);
  assert.match(css, /\.day-date\s*\{[^}]*color:\s*var\(--calendar-date-text\)/is);
  assert.match(css, /\.day-count\s*\{[^}]*color:\s*var\(--calendar-count-text\)/is);
});
test('calendar header text uses readable date color', () => {
  assert.match(css, /\.calendar-card \.day-panel h3\s*\{[^}]*color:\s*var\(--calendar-date-text\)/is);
  assert.match(css, /\.calendar-card \.card-head h2,\s*\.calendar-card \.cal-title,\s*\.calendar-card \.weekdays span\s*\{[^}]*color:\s*var\(--calendar-date-text\)/is);
});
test('calendar filtering is wired with app-wide motion', () => {
  assert.match(appJs, /GroupBriefCalendarData\.filterCalendar/);
  assert.match(appJs, /loadTodos\(\); loadNotices\(\); loadCalendar\(\{ animate: true \}\);/);
  assert.match(appJs, /panel-enter/);
  assert.match(appJs, /calendar-enter/);
  assert.match(appJs, /day-enter/);
  assert.match(css, /@keyframes app-rise/);
  assert.match(css, /@keyframes panel-in/);
  assert.match(css, /@keyframes calendar-cell-in/);
  assert.match(css, /@keyframes day-panel-in/);
  assert.match(css, /@media \(prefers-reduced-motion: reduce\)/);
});
test('confirming items uses exit and reflow motion without replaying calendar', () => {
  assert.match(appJs, /async function loadCalendar\(\{ animate = false \} = \{\}\)/);
  assert.match(appJs, /renderCalendar\(animate\);/);
  assert.match(appJs, /function renderCalendar\(animate = false\)/);
  assert.match(appJs, /if \(animate\) restartMotion\(grid, 'calendar-enter'\)/);
  assert.match(appJs, /item-leave-left/);
  assert.match(appJs, /item-arrive-position/);
  assert.match(appJs, /capturePositions/);
  assert.match(appJs, /animateReflow/);
  assert.match(css, /@keyframes item-leave-left/);
  assert.match(css, /@keyframes item-arrive-position/);
});
test('restoring confirmed items reverses exit with positional reflow', () => {
  assert.match(appJs, /read: !read/);
  assert.match(appJs, /capturePositions/);
  assert.match(appJs, /animateReflow/);
  assert.match(appJs, /item-arrive-position/);
  assert.doesNotMatch(appJs, /if \(el\.classList\.contains\('read'\) \|\| el\.dataset\.busy\) return;/);
  assert.match(css, /@keyframes item-arrive-position/);
});
test('calendar todos use a blue folder float with fan interaction', () => {
  assert.match(appJs, /folder-float/);
  assert.match(appJs, /folder-paper/);
  assert.match(appJs, /folder-selection/);
  assert.match(appJs, /is-open/);
  assert.match(css, /\.folder-float\s*\{/);
  assert.match(css, /--folder-front:\s*#[0-9a-f]{6}/i);
  assert.match(css, /--folder-paper:\s*#[0-9a-f]{6}/i);
  assert.match(css, /\.folder-float\.is-open \.folder-paper/);
  assert.match(css, /@keyframes folder-paper-float/);
});
test('folder papers complete todos and refresh resets done state', () => {
  assert.match(appJs, /is-retracting/);
  assert.match(appJs, /resetTodosDone/);
  assert.match(appJs, /reset-done/);
  assert.match(appJs, /data-id="' \+ todo\.id \+ '"/);
  assert.match(css, /\.folder-papers\s*\{[^}]*grid-template-columns/is);
  assert.match(css, /\.folder-paper\.is-retracting/);
  assert.match(appJs, /paper\.animate\(/);
  assert.match(appJs, /animation\.finished/);
  assert.match(appJs, /duration: motionReduced\(\) \? 360 : 560/);
  assert.match(appJs, /is-receiving/);
  assert.match(css, /\.folder-float\.is-receiving \.folder-front/);
  assert.match(serverJs, /\/api\/todos\/reset-done/);
  assert.match(appJs, /showDay\(day\);/);
});
test('onboarding uses the built-in status indicator and a connection-gated entry button', () => {
  assert.match(html, /id="statusMarkRoot"/);
  assert.match(html, /id="enterAppBtn"/);
  assert.match(html, /effects\.js/);
  assert.match(appJs, /StatusMarkController/);
  assert.match(appJs, /enterAppBtn/);
  assert.match(appJs, /classList\.add\('entered'\)/);
  assert.match(css, /\.enter-app-btn:disabled/);
  assert.match(css, /\.enter-app-btn\.ready/);
  assert.match(css, /body\.entered #onboardingView/);
  assert.ok(fs.existsSync(path.join(__dirname, '..', 'public', 'effects.js')));
  assert.ok(fs.existsSync(path.join(__dirname, '..', 'public', 'app-icon.svg')));
});
test('post-login uses the built-in dot backdrop', () => {
  assert.match(css, /body\.entered::before/);
  assert.match(css, /body\.entered \.tabs/);
  assert.match(css, /body\.entered \.layout/);
  assert.match(css, /body\.entered \.topbar/);
  assert.doesNotMatch(html, /ghostFibersRoot/);
});
test('entered app swaps dark background with light cards for visible particles', () => {
  assert.match(css, /body\.entered\s*\{[^}]*--card:\s*#[0-9a-f]{6}/is);
  assert.match(css, /body\.entered\s*\{[^}]*linear-gradient\([^}]*#0/is);
  assert.match(css, /body\.entered \.card\s*\{[^}]*background:\s*rgba\(/is);
  assert.match(css, /body\.entered \.topbar\s*\{[^}]*background:\s*rgba\(/is);
});
test('topbar uses the project icon asset', () => {
  assert.match(html, /<img class="logo" src="\.\/app-icon\.svg"/);
  assert.match(html, /alt="连小理日报图标"/);
  assert.ok(fs.existsSync(path.join(__dirname, '..', 'public', 'app-icon.svg')));
  assert.match(css, /img\.logo\s*\{[^}]*object-fit:\s*contain/is);
});
test('gateway detection uses the built-in status indicator', () => {
  assert.match(html, /id="statusMarkRoot"/);
  assert.match(appJs, /StatusMarkController/);
  const effects = fs.readFileSync(path.join(__dirname, '..', 'public', 'effects.js'), 'utf8');
  assert.match(effects, /status-glyph/);
  assert.match(css, /@keyframes status-spin/);
});
test('group picker keeps readable dark text in the entered theme', () => {
  assert.match(css, /body\.entered \.modal-card\s*\{[^}]*color:\s*#102a43/is);
  assert.match(css, /body\.entered \.picker-list label\s*\{[^}]*color:\s*#102a43/is);
});
test('collection uses the built-in loading feedback and removes it after completion', () => {
  assert.match(html, /id="collectionFeedback"/);
  assert.match(html, /id="collectionLoaderRoot"/);
  assert.match(appJs, /LatticeLoaderController\?\.show/);
  assert.match(appJs, /LatticeLoaderController\?\.hide/);
  const effects = fs.readFileSync(path.join(__dirname, '..', 'public', 'effects.js'), 'utf8');
  assert.match(effects, /collection-spinner/);
  assert.match(css, /\.collection-spinner/);
  assert.match(css, /\.collection-feedback/);
});

test('publishable frontend does not ship restricted third-party demo assets', () => {
  for (const dir of ['aero-src', 'ghost-src', 'cursor-src', 'status-src', 'lattice-src', 'public/aero-build', 'public/ghost-build']) {
    assert.equal(fs.existsSync(path.join(__dirname, '..', dir)), false, dir);
  }
  assert.doesNotMatch(html, /aero-build|ghost-build|dut-logo/);
  const pkg = JSON.parse(fs.readFileSync(path.join(__dirname, '..', 'package.json'), 'utf8'));
  assert.equal(pkg.devDependencies, undefined);
});
