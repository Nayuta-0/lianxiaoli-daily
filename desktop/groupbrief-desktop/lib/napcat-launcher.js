'use strict';
const net = require('node:net');
const path = require('node:path');
const fs = require('node:fs');
const { spawn } = require('node:child_process');

function canConnect(port, timeout = 700) {
  return new Promise((resolve) => {
    const socket = net.createConnection({ host: '127.0.0.1', port });
    const finish = (value) => { socket.destroy(); resolve(value); };
    socket.setTimeout(timeout);
    socket.once('connect', () => finish(true));
    socket.once('timeout', () => finish(false));
    socket.once('error', () => finish(false));
  });
}

function openUrl(url) {
  const child = spawn('powershell.exe', ['-NoProfile', '-Command', `Start-Process '${url}'`], {
    detached: true, stdio: 'ignore', windowsHide: true,
  });
  child.unref();
}

function findLauncher(root) {
  for (const name of ['launcher.bat', 'launcher-user.bat', 'launcher-win10.bat']) {
    const candidate = path.join(root, name);
    if (fs.existsSync(candidate)) return candidate;
  }
  return null;
}

async function launchNapCat({ root = process.env.NAPCAT_ROOT || 'D:\\NapCat.Shell' } = {}) {
  if (await canConnect(3001)) return { status: 'already_connected', root };
  const webui = 'http://127.0.0.1:6099/webui/';
  if (await canConnect(6099)) {
    openUrl(webui);
    return { status: 'login_required', root, message: 'NapCat 正在运行但 QQ 未登录，已打开登录页' };
  }
  const launcher = findLauncher(root);
  if (!launcher) throw new Error(`在目录中找不到 launcher.bat：${root}`);
  const child = spawn(launcher, [], {
    cwd: root, detached: true, stdio: 'ignore', windowsHide: false, shell: true,
  });
  child.unref();
  for (let i = 0; i < 30; i++) {
    await new Promise((resolve) => setTimeout(resolve, 500));
    if (await canConnect(6099)) {
      openUrl(webui);
      return { status: 'starting', root, launcher, message: 'NapCat 已启动，请在登录页扫码或快速登录' };
    }
  }
  return { status: 'starting', root, launcher, message: 'NapCat 正在启动，请稍候查看登录窗口' };
}

async function launchSnowLuma({ root = '', webuiPort = 5099 } = {}) {
  const webui = `http://127.0.0.1:${webuiPort}/`;
  if (!root) throw new Error('未配置 SnowLuma 目录');
  if (await canConnect(3001)) return { status: 'already_connected', root };
  if (await canConnect(webuiPort)) {
    openUrl(webui);
    return { status: 'login_required', root, message: 'SnowLuma 正在运行，请在面板中完成 QQ 挂钩/登录' };
  }
  const nodeExe = path.join(root, 'node.exe');
  const entry = path.join(root, 'index.mjs');
  if (fs.existsSync(nodeExe) && fs.existsSync(entry)) {
    const child = spawn(nodeExe, [entry], {
      cwd: root, detached: true, stdio: 'ignore', windowsHide: true,
    });
    child.unref();
  } else {
    const launcher = findLauncher(root);
    if (!launcher) throw new Error(`在目录中找不到 SnowLuma launcher.bat：${root}`);
    const child = spawn(launcher, [], {
      cwd: root, detached: true, stdio: 'ignore', windowsHide: false, shell: true,
    });
    child.unref();
  }
  for (let i = 0; i < 40; i++) {
    await new Promise((resolve) => setTimeout(resolve, 500));
    if (await canConnect(webuiPort)) {
      openUrl(webui);
      return { status: 'starting', root, message: 'SnowLuma 已启动，请在面板中登录并挂钩 QQ' };
    }
  }
  return { status: 'starting', root, message: 'SnowLuma 正在启动，请稍候查看面板' };
}

async function launchGateway({ gateway } = {}) {
  if (!gateway) throw new Error('未找到 OneBot 网关');
  if (gateway.type === 'snowluma') {
    let webuiPort = 5099;
    try { webuiPort = Number(new URL(gateway.webuiUrl).port) || 5099; } catch { /* default */ }
    return launchSnowLuma({ root: gateway.root, webuiPort });
  }
  if (gateway.type === 'napcat') return launchNapCat({ root: gateway.root });
  return { status: 'manual', root: gateway.root, message: `${gateway.name} 由环境变量配置，请自行启动并登录 QQ` };
}

module.exports = { launchNapCat, launchSnowLuma, launchGateway, canConnect, findLauncher };
