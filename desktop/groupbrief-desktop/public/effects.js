(() => {
  'use strict';

  const STATUS_TEXT = {
    pending: '等待连接',
    running: '正在检测网关',
    done: '已连接',
    failed: '未连接',
    cancelled: '已取消',
  };

  const statusRoot = document.getElementById('statusMarkRoot');
  if (statusRoot) {
    const glyph = document.createElement('span');
    glyph.className = 'status-glyph';
    glyph.setAttribute('aria-hidden', 'true');
    statusRoot.replaceChildren(glyph);
    let status = 'running';
    const apply = () => {
      statusRoot.dataset.status = status;
      statusRoot.title = STATUS_TEXT[status] || status;
    };
    apply();
    window.StatusMarkController = {
      setStatus(next) {
        if (!Object.prototype.hasOwnProperty.call(STATUS_TEXT, next) || next === status) return;
        status = next;
        apply();
      },
      getStatus() { return status; },
    };
  }

  const feedback = document.getElementById('collectionFeedback');
  const loaderRoot = document.getElementById('collectionLoaderRoot');
  if (feedback && loaderRoot) {
    const card = document.createElement('div');
    card.className = 'collection-card';
    const spinner = document.createElement('span');
    spinner.className = 'collection-spinner';
    spinner.setAttribute('aria-hidden', 'true');
    const label = document.createElement('span');
    label.className = 'collection-label';
    card.append(spinner, label);
    loaderRoot.replaceChildren(card);
    const LABELS = {
      working: '正在收集并总结',
      done: '收集完成',
      error: '收集失败',
    };
    let visible = false;
    let status = 'working';
    const render = () => {
      feedback.hidden = !visible;
      card.dataset.status = status;
      label.textContent = LABELS[status] || LABELS.working;
    };
    render();
    window.LatticeLoaderController = {
      show() { visible = true; status = 'working'; render(); },
      setStatus(next) {
        if (!Object.prototype.hasOwnProperty.call(LABELS, next) || next === status) return;
        status = next;
        render();
      },
      hide() { visible = false; render(); },
    };
  }
})();
