(() => {
  const $ = (id) => document.getElementById(id);
  function setEnterButtonState(ready) {
    const button = $('enterAppBtn');
    if (!button) return;
    button.disabled = !ready;
    button.classList.toggle('ready', !!ready);
    button.setAttribute('aria-disabled', String(!ready));
    const label = button.querySelector('span');
    if (label) label.textContent = ready ? '进入连小理日报' : '等待 OneBot 网关连接';
  }
  const savedIds = JSON.parse(localStorage.getItem('groupbrief.selectedGroups') || '[]');
  const state = { groups: [], todos: [], notices: [], calendar: null, cursor: new Date() };
  let selectedIds = new Set(savedIds.map(String));
  let draftIds = new Set(selectedIds);
  const esc = (v) => String(v ?? '').replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
  const selectedNames = () => new Set(state.groups.filter(g => selectedIds.has(String(g.group_id))).map(g => g.group_name));
  const matchesSelection = (item) => !selectedIds.size || selectedNames().has(item?.source?.group_name || '');
  const motionReduced = () => !!(window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches);
  const wait = (ms) => new Promise(resolve => setTimeout(resolve, ms));
  function capturePositions(list, excludeId = '') {
    const positions = {};
    for (const el of list.children) {
      if (!el.classList.contains('item') || el.dataset.id === excludeId) continue;
      positions[el.dataset.id] = el.getBoundingClientRect().top;
    }
    return positions;
  }
  async function animateReflow(list, previousPositions, focusId) {
    const animations = [];
    for (const el of list.children) {
      if (!el.classList.contains('item')) continue;
      const before = previousPositions[el.dataset.id];
      if (before == null) continue;
      const delta = before - el.getBoundingClientRect().top;
      if (!delta) continue;
      animations.push(el.animate([{ transform: 'translateY(' + delta + 'px)' }, { transform: 'translateY(0)' }], { duration: motionReduced() ? 0 : 200, easing: 'cubic-bezier(.2,.75,.3,1)' }));
    }
    const focus = list.querySelector('.item[data-id="' + focusId + '"]');
    if (focus) restartMotion(focus, 'item-arrive-position');
    await Promise.all(animations.map(animation => animation.finished.catch(() => {})));
  }
  async function exitItem(list, item, request, reload) {
    const previousPositions = capturePositions(list, item.dataset.id);
    item.dataset.busy = '1';
    item.classList.add('item-leave-left');
    try {
      await Promise.all([request, wait(motionReduced() ? 0 : 230)]);
    } catch (error) {
      item.classList.remove('item-leave-left');
      delete item.dataset.busy;
      throw error;
    }
    await reload({ focusId: item.dataset.id, previousPositions });
  }
  async function api(path, options = {}) {
    const res = await fetch(path, { ...options, headers: { 'Content-Type': 'application/json', ...(options.headers || {}) } });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) throw new Error(data.error || `HTTP ${res.status}`);
    return data;
  }
  function restartMotion(el, className) { if (!el) return; el.classList.remove(className); void el.offsetWidth; el.classList.add(className); }
  function pulse(el) { restartMotion(el, 'badge-pulse'); }
  function toast(text) { const el = $('toast'); el.textContent = text; restartMotion(el, 'show'); setTimeout(() => el.classList.remove('show'), 2600); }
  function updatePickerLabel() { $('groupPickerBtn').textContent = selectedIds.size ? `已选 ${selectedIds.size} 个群聊` : '全部群聊'; }
  function renderPicker() {
    $('groupPickerList').innerHTML = state.groups.length ? state.groups.map(g => {
      const id = String(g.group_id);
      return `<label><input type="checkbox" value="${id}" ${draftIds.has(id) ? 'checked' : ''}> <span>${esc(g.group_name)}</span></label>`;
    }).join('') : '<p class="empty">没有群聊</p>';
    $('groupPickerList').querySelectorAll('input').forEach(cb => cb.onchange = () => cb.checked ? draftIds.add(cb.value) : draftIds.delete(cb.value));
  }
  function openPicker() { draftIds = new Set(selectedIds); renderPicker(); $('groupPicker').hidden = false; restartMotion($('groupPicker'), 'modal-enter'); }
  function closePicker() { $('groupPicker').hidden = true; }
  function applyPicker() { selectedIds = new Set(draftIds); localStorage.setItem('groupbrief.selectedGroups', JSON.stringify([...selectedIds])); updatePickerLabel(); closePicker(); loadTodos(); loadNotices(); loadCalendar({ animate: true }); }
  async function loadState() {
    try {
      const s = await api('/api/state');
      state.groups = s.groups || [];
      $('selfInfo').textContent = s.self ? `${s.self.nickname || 'QQ'} · ${state.groups.length} 个群` : '未连接';
      const gateway = s.gateway || s.napcat || {};
      $('status').innerHTML = `<i class="dot"></i><span>${gateway.connected ? "已连接" : "网关未连接"}</span>`;
      $('startNapcatBtn').hidden = !!gateway.connected;
      setEnterButtonState(!!(gateway.connected && s.self));
      try {
        const boot = await api('/api/bootstrap/status');
        const connected = boot.state === 'CONNECTED' || (gateway.connected && s.self);
        const markStatus = connected ? 'done' : (boot.state === 'MISSING' || boot.state === 'ERROR' ? 'failed' : 'running');
        window.StatusMarkController?.setStatus?.(markStatus);
        document.body.classList.toggle('connected', connected);
        document.body.classList.toggle('booting', !connected);
        setEnterButtonState(connected);
        $('napcatDownloadBtn').href = boot.downloadUrl || 'https://napneko.github.io/guide/napcat';
        const labels = {
          DETECTING: '正在检测 OneBot 网关…', MISSING: '未检测到 OneBot 网关，请安装 NapCat 或 SnowLuma',
          FOUND: boot.gateway ? `已找到 ${boot.gateway.name || 'OneBot 网关'}，等待连接` : '已找到 OneBot 网关配置',
          STARTING: 'OneBot 网关正在启动…', LOGIN_REQUIRED: '网关已启动，请在面板完成 QQ 登录/挂钩',
          CONNECTED: 'OneBot 已连接，QQ 已登录', ERROR: 'OneBot 网关检测异常'
        };
        $('bootstrapStatus').textContent = labels[boot.state] || '正在检测 OneBot 网关…';
        $('onboardingStartBtn').style.display = (boot.port6099 || boot.webuiUp) ? 'none' : '';
        $('onboardingSelectBtn').style.display = boot.state === 'MISSING' ? '' : 'none';
      } catch { }
      const valid = new Set(state.groups.map(g => String(g.group_id)));
      selectedIds = new Set([...selectedIds].filter(id => valid.has(id)));
      updatePickerLabel();
      await loadTodos(); await loadNotices(); await loadCalendar();
    } catch (e) { window.StatusMarkController?.setStatus?.('failed'); $('status').innerHTML = `<i class="dot"></i><span>${esc(e.message)}</span>`; }
  }
  async function loadTodos({ focusId = '', previousPositions = null } = {}) {
    const data = await api('/api/todos');
    state.todos = (data.todos || []).filter(matchesSelection).sort((a, b) => {
      if (a.done !== b.done) return a.done ? 1 : -1;
      if (a.done) return (a.doneAt || 0) - (b.doneAt || 0);
      return 0;
    });
    $('badgeTodo').textContent = state.todos.filter(t => !t.done).length; pulse($('badgeTodo'));
    $('todoList').innerHTML = state.todos.length ? state.todos.map(t => '<div class="item todo ' + (t.done ? 'done' : '') + '" data-id="' + t.id + '"><label><input type="checkbox" ' + (t.done ? 'checked' : '') + '> <b>' + esc(t.title) + '</b></label><small>' + esc(t.due || '未指定截止日') + ' ' + esc(t.source?.group_name || '') + '</small></div>').join('') : '<p class="empty">当前群聊没有待办</p>';
    $('todoList').querySelectorAll('input[type=checkbox]').forEach(cb => cb.onchange = async e => {
      const row = e.target.closest('.todo');
      if (!row || row.dataset.busy) return;
      const id = row.dataset.id;
      const done = e.target.checked;
      e.target.disabled = true;
      try {
        await exitItem($('todoList'), row, api('/api/todos/' + id, { method: 'PATCH', body: JSON.stringify({ done }) }), loadTodos);
      } catch (error) {
        toast('更新待办失败：' + error.message);
        await loadTodos();
      }
    });
    if (previousPositions) await animateReflow($('todoList'), previousPositions, focusId);
  }
  async function loadNotices({ focusId = '', previousPositions = null } = {}) {
    const data = await api('/api/notices');
    state.notices = (data.notices || []).filter(matchesSelection).sort((a, b) => {
      if (a.read !== b.read) return a.read ? 1 : -1;
      if (a.read) return (a.readAt || 0) - (b.readAt || 0);
      return (b.createdAt || 0) - (a.createdAt || 0);
    });
    $('badgeNotice').textContent = state.notices.filter(n => !n.read).length; pulse($('badgeNotice'));
    $('noticeList').innerHTML = state.notices.length ? state.notices.map(n => '<div class="item notice ' + (n.read ? 'read' : '') + '" data-id="' + n.id + '"><b>' + esc(n.title) + '</b><p>' + esc(n.body || '') + '</p><small>' + esc(n.source?.group_name || '') + '</small></div>').join('') : '<p class="empty">当前群聊没有通知</p>';
    $('noticeList').querySelectorAll('.notice[data-id]').forEach(el => el.onclick = async () => {
      if (el.dataset.busy) return;
      const id = el.dataset.id;
      const read = el.classList.contains('read');
      try {
        await exitItem($('noticeList'), el, api('/api/notices/' + id, { method: 'PATCH', body: JSON.stringify({ read: !read }) }), loadNotices);
      } catch (error) {
        toast('更新通知失败：' + error.message);
        await loadNotices();
      }
    });
    if (previousPositions) await animateReflow($('noticeList'), previousPositions, focusId);
  }
  async function resetNoticesUnread() { await api('/api/notices/reset-unread', { method: 'POST', body: '{}' }); }
  async function resetTodosDone() { await api('/api/todos/reset-done', { method: 'POST', body: '{}' }); }
  async function loadCalendar({ animate = false } = {}) {
    const y = state.cursor.getFullYear(), m = state.cursor.getMonth() + 1;
    const data = await api(`/api/calendar?year=${y}&month=${m}`);
    state.calendar = GroupBriefCalendarData.filterCalendar(data, selectedIds.size ? selectedNames() : null);
    renderCalendar(animate);
  }
  function renderCalendar(animate = false) {
    const y = state.cursor.getFullYear(), m = state.cursor.getMonth(); $('calTitle').textContent = `${y} 年 ${m + 1} 月`;
    const first = new Date(y, m, 1), leading = (first.getDay() + 6) % 7, days = new Date(y, m + 1, 0).getDate(); let html = '';
    let cellIndex = 0;
    for (let i = 0; i < leading; i++) html += `<div class="cal-day muted" style="--i:${cellIndex++}"></div>`;
    for (let d = 1; d <= days; d++) { const key = `${y}-${String(m + 1).padStart(2, '0')}-${String(d).padStart(2, '0')}`; const bucket = state.calendar.days?.[key]; const todoCount = bucket?.todos?.length || 0, noticeCount = bucket?.notices?.length || 0; const n = todoCount + noticeCount; html += `<button class="cal-day ${n ? 'has' : ''} ${todoCount ? 'has-todo' : ''}" style="--i:${cellIndex++}" data-date="${key}"><span class="day-date">${d}</span>${todoCount ? `<span class="day-count">${todoCount}</span>` : noticeCount ? '<span class="notice-dot" aria-hidden="true"></span>' : ''}</button>`; }
    const grid = $('calGrid'); grid.classList.remove('calendar-enter'); grid.innerHTML = html; grid.querySelectorAll('button').forEach(b => b.onclick = () => showDay(b.dataset.date)); if (animate) restartMotion(grid, 'calendar-enter');
  }
  function folderFloatMarkup(todos) {
    const activeTodos = todos.filter(todo => !todo.done);
    const doneCount = todos.length - activeTodos.length;
    const papers = activeTodos.map((todo, index) => '<button type="button" class="folder-paper" data-id="' + todo.id + '" data-title="' + esc(todo.title) + '" data-group="' + esc(todo.source?.group_name || '') + '" style="--i:' + index + ';--delay:' + (index * 45) + 'ms"><span>' + esc(todo.title) + '</span><small>' + (todo.due ? '截止 ' + esc(todo.due) : '未指定截止日') + '</small></button>').join('');
    return '<div class="day-folder-layout"><div class="folder-float" role="button" tabindex="0" aria-expanded="false" aria-label="展开当天待办"><div class="folder-papers">' + (papers || '<div class="folder-paper-empty">当天待办已全部完成</div>') + '</div><div class="folder-flap"></div><div class="folder-front"><span class="folder-label">当天待办</span><span class="folder-count">' + activeTodos.length + ' 项</span></div><span class="folder-hint">悬停展开 · 点击纸片完成待办</span></div><div class="folder-selection"><small>当天待办</small><b>' + (activeTodos.length ? '点击任意纸片即可完成并在右侧打勾' : '当天待办已全部完成') + '</b><span>' + (doneCount ? '已完成 ' + doneCount + ' 项。' : '') + '点击纸片后，它会收回文件夹并同步到右侧待办。</span></div></div>';
  }
  function setupFolderFloat(panel) {
    const folder = panel.querySelector('.folder-float');
    if (!folder) return;
    const papers = Array.from(folder.querySelectorAll('.folder-paper'));
    const selection = panel.querySelector('.folder-selection');
    const dayKey = panel.dataset.day;
    const setOpen = (open) => {
      folder.classList.toggle('is-open', open);
      folder.setAttribute('aria-expanded', String(open));
    };
    folder.addEventListener('click', event => {
      if (event.target.closest('.folder-paper')) return;
      setOpen(!folder.classList.contains('is-open'));
    });
    folder.addEventListener('keydown', event => {
      if (event.key !== 'Enter' && event.key !== ' ') return;
      event.preventDefault();
      setOpen(!folder.classList.contains('is-open'));
    });
    folder.addEventListener('pointermove', event => {
      if (motionReduced()) return;
      const rect = folder.getBoundingClientRect();
      const dx = (event.clientX - rect.left) / rect.width - 0.5;
      const dy = (event.clientY - rect.top) / rect.height - 0.5;
      folder.style.setProperty('--drift-x', (dx * 8).toFixed(1) + 'px');
      folder.style.setProperty('--drift-y', (dy * 4).toFixed(1) + 'px');
    });
    folder.addEventListener('pointerleave', () => {
      folder.style.setProperty('--drift-x', '0px');
      folder.style.setProperty('--drift-y', '0px');
    });
    papers.forEach(paper => {
      paper.addEventListener('click', async event => {
        event.stopPropagation();
        if (paper.dataset.busy) return;
        paper.dataset.busy = '1';
        paper.setAttribute('aria-busy', 'true');
        paper.classList.add('is-retracting');
        setOpen(true);
        const front = folder.querySelector('.folder-front');
        const paperRect = paper.getBoundingClientRect();
        const frontRect = front.getBoundingClientRect();
        const dx = frontRect.left + frontRect.width / 2 - (paperRect.left + paperRect.width / 2);
        const dy = frontRect.top + frontRect.height / 2 - (paperRect.top + paperRect.height / 2);
        folder.classList.add('is-receiving');
        selection.innerHTML = '<small>正在收回</small><b>' + esc(paper.dataset.title) + '</b><span>纸片正在进入文件夹，右侧待办将同步打勾。</span>';
        const retract = paper.animate([
          { transform: 'translate(0, 0) rotate(0deg) scale(1)', opacity: 1, offset: 0 },
          { transform: 'translate(' + (dx * 0.18).toFixed(1) + 'px, ' + Math.min(dy * 0.20, 18).toFixed(1) + 'px) rotate(-2deg) scale(.97)', opacity: 1, offset: 0.28 },
          { transform: 'translate(' + dx.toFixed(1) + 'px, ' + dy.toFixed(1) + 'px) rotate(0deg) scale(.12)', opacity: 0.15, offset: 1 }
        ], { duration: motionReduced() ? 360 : 560, easing: 'cubic-bezier(.4,0,.2,1)', fill: 'forwards' });
        try {
          await Promise.all([
            api('/api/todos/' + paper.dataset.id, { method: 'PATCH', body: JSON.stringify({ done: true }) }),
            retract.finished.catch(() => {}),
          ]);
          const todo = state.calendar?.days?.[dayKey]?.todos?.find(item => String(item.id) === String(paper.dataset.id));
          if (todo) todo.done = true;
          const remaining = Array.from(folder.querySelectorAll('.folder-paper')).filter(item => item !== paper);
          const before = new Map(remaining.map(item => [item, item.getBoundingClientRect().top]));
          paper.remove();
          for (const item of remaining) {
            const delta = before.get(item) - item.getBoundingClientRect().top;
            if (delta) item.animate([{ transform: 'translateY(' + delta + 'px)' }, { transform: 'translateY(0)' }], { duration: motionReduced() ? 0 : 200, easing: 'cubic-bezier(.2,.75,.3,1)' });
          }
          folder.querySelector('.folder-count').textContent = remaining.length + ' 项';
          if (!remaining.length) folder.querySelector('.folder-papers').innerHTML = '<div class="folder-paper-empty">当天待办已全部完成</div>';
          selection.innerHTML = '<small>已完成</small><b>' + esc(paper.dataset.title) + '</b><span>纸片已收回文件夹，右侧待办已同步打勾。</span>';
          await loadTodos({ focusId: paper.dataset.id });
        } catch (error) {
          paper.classList.remove('is-retracting');
          delete paper.dataset.busy;
          paper.removeAttribute('aria-busy');
          toast('完成待办失败：' + error.message);
        } finally {
          folder.classList.remove('is-receiving');
        }
      });
    });
  }

  function showDay(key) {
    const b = state.calendar?.days?.[key] || { todos: [], notices: [] };
    const todos = b.todos || [];
    const notices = b.notices || [];
    const panel = $('dayPanel');
    panel.dataset.day = key;
    let html = '<h3>' + key + '</h3>';
    if (todos.length) html += folderFloatMarkup(todos);
    if (notices.length) html += '<div class="day-notices"><h4>通知</h4>' + notices.map(n => '<div class="item notice ' + (n.read ? 'read' : '') + '"><b>🔔 ' + esc(n.title) + '</b></div>').join('') + '</div>';
    if (!todos.length && !notices.length) html += '<p class="empty">当天没有事项</p>';
    panel.innerHTML = html;
    setupFolderFloat(panel);
    restartMotion(panel, 'day-enter');
  }
  async function runWorkBuddy(days) {
    const ids = { all: 'summaryAll', 1: 'summary1d', 3: 'summary3d', 7: 'summary7d' };
    Object.values(ids).forEach(id => $(id).disabled = true);
    window.LatticeLoaderController?.show?.();
    toast('WorkBuddy 正在整理近 ' + days + ' 天信息…');
    try {
      const result = await api('/api/workbuddy/summarize', { method: 'POST', body: JSON.stringify({ days }) });
      window.LatticeLoaderController?.setStatus?.('done');
      await wait(650);
      await resetNoticesUnread();
      toast('已完成：' + result.added.todos + ' 条待办，' + result.added.notices + ' 条通知');
      await loadTodos(); await loadNotices(); await loadCalendar({ animate: true }); await loadState();
    } catch (e) {
      window.LatticeLoaderController?.setStatus?.('error');
      await wait(900);
      toast('WorkBuddy 总结失败：' + e.message);
    } finally {
      window.LatticeLoaderController?.hide?.();
      Object.values(ids).forEach(id => $(id).disabled = false);
    }
  }
  $('tabs').onclick = e => {
    const b = e.target.closest('.tab');
    if (!b) return;
    document.querySelectorAll('.tab').forEach(x => x.classList.toggle('active', x === b));
    const tab = b.dataset.tab;
    document.querySelectorAll('.col').forEach(x => x.style.display = 'none');
    const col = $(tab === 'todo' ? 'col-todo' : tab === 'notice' ? 'col-notice' : 'col-cal');
    if (col) { col.style.display = 'block'; restartMotion(col, 'panel-enter'); }
  };
  $('prevMonth').onclick = () => { state.cursor.setMonth(state.cursor.getMonth() - 1); loadCalendar({ animate: true }); };
  $('nextMonth').onclick = () => { state.cursor.setMonth(state.cursor.getMonth() + 1); loadCalendar({ animate: true }); };
  $('todayBtn').onclick = () => { state.cursor = new Date(); loadCalendar({ animate: true }); };
  $('refreshBtn').onclick = async () => {
    await Promise.all([resetNoticesUnread(), resetTodosDone()]);
    await loadState();
    const day = $('dayPanel').dataset.day;
    if (day) showDay(day);
  };
  $('addForm').onsubmit = async e => { e.preventDefault(); const title = $('addTitle').value.trim(); if (!title) return; await api('/api/todos', { method: 'POST', body: JSON.stringify({ title, due: $('addDue').value || null }) }); $('addTitle').value = ''; $('addDue').value = ''; toast('已添加待办'); await loadTodos(); await loadCalendar({ animate: true }); };
  $('summaryAll').onclick = () => runWorkBuddy(3); $('summary1d').onclick = () => runWorkBuddy(1); $('summary3d').onclick = () => runWorkBuddy(3); $('summary7d').onclick = () => runWorkBuddy(7);
  $('readAll').onclick = async () => { for (const n of state.notices.filter(x => !x.read)) await api('/api/notices/' + n.id, { method: 'PATCH', body: JSON.stringify({ read: true }) }); await loadNotices(); };
  $('startNapcatBtn').onclick = async () => {
    window.StatusMarkController?.setStatus?.('running');
    try {
      const result = await api('/api/napcat/start', { method: 'POST', body: '{}' });
      toast(result.message || 'OneBot 网关正在启动，请完成 QQ 登录');
      for (let i = 0; i < 60; i++) {
        await new Promise(r => setTimeout(r, 1000));
        const state = await api('/api/state');
        if ((state.gateway || state.napcat).connected) { toast('OneBot 网关已连接'); await loadState(); return; }
      }
    } catch (e) { toast('启动 OneBot 网关失败：' + e.message); }
  };
  $('settingsBtn').onclick = async () => {
    try {
      const s = await api('/api/settings');
      $('napcatRootInput').value = s.gatewayRoot || s.napcatRoot || '';
      $('launcherDetected').textContent = s.gateway ? `已识别：${s.gateway.name} · ${s.gateway.wsUrl || ''}` : (s.launcher ? `已找到：${s.launcher}` : '当前目录未找到 NapCat 或 SnowLuma 的 OneBot 配置');
      $('settingsPanel').hidden = false; restartMotion($('settingsPanel'), 'modal-enter');
    } catch (e) { toast('读取设置失败：' + e.message); }
  };
  $('settingsClose').onclick = () => { $('settingsPanel').hidden = true; };
  $('settingsPanel').onclick = e => { if (e.target === $('settingsPanel')) $('settingsPanel').hidden = true; };
  $('settingsSave').onclick = async () => {
    try {
      const result = await api('/api/settings', { method: 'POST', body: JSON.stringify({ gatewayRoot: $('napcatRootInput').value.trim() }) });
      $('launcherDetected').textContent = result.gateway ? `已识别：${result.gateway.name} · ${result.gateway.wsUrl || ''}` : `已找到：${result.launcher}`;
      toast('网关目录已保存');
      $('settingsPanel').hidden = true;
      await loadState();
    } catch (e) { $('launcherDetected').textContent = e.message; toast('保存失败：' + e.message); }
  };
  $('enterAppBtn').onclick = () => {
    if ($('enterAppBtn').disabled) { toast('OneBot 网关尚未连接'); return; }
    document.body.classList.add('entered');
    document.body.classList.remove('booting');
  };
  $('onboardingStartBtn').onclick = () => $('startNapcatBtn').click();
  $('onboardingSelectBtn').onclick = () => $('settingsBtn').click();
  $('onboardingScanBtn').onclick = async () => {
    window.StatusMarkController?.setStatus?.('running');
    try {
      const result = await api('/api/bootstrap/scan', { method: 'POST', body: '{}' });
      toast(result.selectedRoot ? '已找到 OneBot 网关，正在连接' : '暂未找到 NapCat 或 SnowLuma');
      await loadState();
    } catch (e) { toast('检测失败：' + e.message); }
  };
  $('groupPickerBtn').onclick = openPicker; $('groupPickerClose').onclick = closePicker; $('groupApply').onclick = applyPicker;
  $('groupSelectAll').onclick = () => { draftIds = new Set(state.groups.map(g => String(g.group_id))); renderPicker(); };
  $('groupClearAll').onclick = () => { draftIds = new Set(); renderPicker(); };
  $('groupPicker').onclick = e => { if (e.target === $('groupPicker')) closePicker(); };
  loadState(); setInterval(loadState, 30000);
  setInterval(async () => { if (!document.body.classList.contains('connected')) { try { await api('/api/bootstrap/scan', { method: 'POST', body: '{}' }); await loadState(); } catch { } } }, 3000);
})();
