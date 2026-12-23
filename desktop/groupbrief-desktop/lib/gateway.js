'use strict';

/**
 * OneBot v11 网关发现。
 *
 * 连小理日报本身只依赖 OneBot v11，不绑定某个具体网关。这里支持：
 * - NapCat：config/onebot11_*.json -> network.websocketServers
 * - SnowLuma：config/onebot_<QQ>.json -> networks.wsServers
 *
 * 查找顺序：显式环境变量 > 已保存的目录 > 常见目录扫描。
 * Token 只在进程内使用，不会通过 HTTP API 返回。
 */
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');

const NAPCAT_LAUNCHERS = ['launcher.bat', 'launcher-user.bat', 'launcher-win10.bat'];
const NAPCAT_WEBUI_PORT = 6099;
const SNOWLUMA_WEBUI_PORT = 5099;

function isFile(file) {
  try { return fs.statSync(file).isFile(); } catch { return false; }
}

function isDirectory(dir) {
  try { return fs.statSync(dir).isDirectory(); } catch { return false; }
}

function readJson(file) {
  try { return JSON.parse(fs.readFileSync(file, 'utf8').replace(/^\uFEFF/, '')); } catch { return null; }
}

function readDir(dir, options) {
  try { return fs.readdirSync(dir, options); } catch { return []; }
}

function localHost(host) {
  const value = String(host || '').trim();
  if (!value || value === '0.0.0.0' || value === '::' || value === '[::]') return '127.0.0.1';
  if (value === 'localhost') return '127.0.0.1';
  return value.includes(':') && !value.startsWith('[') ? `[${value}]` : value;
}

function wsUrlFor(host, port, pathname = '/') {
  let suffix = '';
  if (pathname && pathname !== '/') suffix = pathname.startsWith('/') ? pathname : `/${pathname}`;
  return `ws://${localHost(host)}:${Number(port) || 3001}${suffix}`;
}

function findLauncher(root) {
  if (!root) return null;
  for (const name of NAPCAT_LAUNCHERS) {
    const candidate = path.join(root, name);
    if (isFile(candidate)) return candidate;
  }
  return null;
}

/** 读取 NapCat 的 OneBot WebSocket 配置。 */
function readNapCatGateway(root) {
  if (!root || !isDirectory(root)) return null;
  const configDir = path.join(root, 'config');
  const files = readDir(configDir, { withFileTypes: true })
    .filter((entry) => entry.isFile() && /^onebot11_.*\.json$/i.test(entry.name))
    .map((entry) => path.join(configDir, entry.name));
  for (const file of files) {
    const config = readJson(file);
    const servers = config?.network?.websocketServers;
    if (!Array.isArray(servers)) continue;
    const server = servers.find((item) => item && item.enable !== false && item.enable !== 'false');
    if (!server) continue;
    const port = Number(server.port) || 3001;
    return {
      type: 'napcat',
      name: 'NapCat',
      root: path.resolve(root),
      wsUrl: wsUrlFor(server.host, port, server.path || '/'),
      wsPort: port,
      token: String(server.token || ''),
      webuiUrl: `http://127.0.0.1:${NAPCAT_WEBUI_PORT}/webui/`,
      launcher: findLauncher(root),
      source: file,
    };
  }
  return null;
}

/** 读取 SnowLuma 的 OneBot WebSocket 配置。每个账号一个 onebot_<QQ>.json。 */
function readSnowLumaGateway(root) {
  if (!root || !isDirectory(root)) return null;
  const configDir = path.join(root, 'config');
  const files = readDir(configDir, { withFileTypes: true })
    .filter((entry) => entry.isFile() && /^onebot_\d+\.json$/i.test(entry.name))
    .map((entry) => ({ file: path.join(configDir, entry.name), name: entry.name }))
    .sort((a, b) => {
      try { return fs.statSync(b.file).mtimeMs - fs.statSync(a.file).mtimeMs; } catch { return 0; }
    });
  for (const entry of files) {
    const config = readJson(entry.file);
    const servers = config?.networks?.wsServers;
    if (!Array.isArray(servers)) continue;
    const server = servers.find((item) => item && item.enable !== false && item.enable !== 'false');
    if (!server) continue;
    const runtime = readJson(path.join(configDir, 'runtime.json'));
    const webuiPort = Number(runtime?.webuiPort) || SNOWLUMA_WEBUI_PORT;
    const uin = /^onebot_(\d+)\.json$/i.exec(entry.name)?.[1] || '';
    const port = Number(server.port) || 3001;
    return {
      type: 'snowluma',
      name: 'SnowLuma',
      root: path.resolve(root),
      wsUrl: wsUrlFor(server.host, port, server.path || '/'),
      wsPort: port,
      token: String(server.accessToken ?? server.access_token ?? server.token ?? ''),
      webuiUrl: `http://127.0.0.1:${webuiPort}/`,
      launcher: isFile(path.join(root, 'launcher.bat')) ? path.join(root, 'launcher.bat') : null,
      uin,
      source: entry.file,
    };
  }
  return null;
}

/** 自动识别一个目录是 NapCat 还是 SnowLuma。 */
function detectGateway(root) {
  if (!root) return null;
  try {
    const resolved = path.resolve(root);
    return readSnowLumaGateway(resolved) || readNapCatGateway(resolved) || null;
  } catch {
    return null;
  }
}

function childrenMatching(dir, pattern, depth = 0) {
  const found = [];
  if (!dir || !isDirectory(dir)) return found;
  for (const entry of readDir(dir, { withFileTypes: true })) {
    if (!entry.isDirectory()) continue;
    const full = path.join(dir, entry.name);
    if (pattern.test(entry.name)) found.push(full);
    if (depth > 0) found.push(...childrenMatching(full, pattern, depth - 1));
  }
  return found;
}

function scanGatewayCandidates({ savedRoot = '', env = process.env, homeDir = '', downloadsDir = '', extraRoots = [] } = {}) {
  const home = homeDir || env.USERPROFILE || env.HOME || os.homedir();
  const localAppData = env.LOCALAPPDATA || '';
  const roots = [];
  const add = (value) => {
    const text = String(value || '').trim();
    if (!text) return;
    const resolved = path.resolve(text);
    if (!roots.includes(resolved)) roots.push(resolved);
  };
  add(savedRoot);
  add(env.ONEBOT_ROOT);
  add(env.SNOWLUMA_HOME);
  add(env.NAPCAT_ROOT);
  for (const extra of extraRoots) add(extra);
  add(path.join(home, 'Desktop', 'NapCat.Shell'));
  add('D:\\NapCat.Shell');
  add('C:\\NapCat.Shell');
  add(path.join(home, 'Desktop', 'SnowLuma'));
  add('D:\\SnowLuma');
  add('C:\\SnowLuma');
  if (localAppData) {
    add(path.join(localAppData, 'NapCat.Shell'));
    add(path.join(localAppData, 'SnowLuma'));
  }
  const downloads = downloadsDir || path.join(home, 'Downloads');
  roots.push(...childrenMatching(downloads, /snowluma|napcat/i, 2));
  roots.push(...childrenMatching(path.join(home, 'Desktop'), /snowluma|napcat/i, 1));
  roots.push(...childrenMatching(path.join(home, 'Documents'), /snowluma|napcat/i, 1));
  const candidates = [];
  const seen = new Set();
  for (const root of roots) {
    const key = root.toLowerCase();
    if (seen.has(key)) continue;
    seen.add(key);
    const gateway = detectGateway(root);
    if (gateway) candidates.push(gateway);
  }
  return { candidates, selectedRoot: candidates[0]?.root || null, gateway: candidates[0] || null };
}

/**
 * 解析当前应使用的网关。环境变量优先，其次设置里的目录，最后扫描。
 * 返回 null 表示没有发现任何网关，此时由调用方决定是否回退到默认 ws 地址。
 */
function resolveGateway({ settings = {}, env = process.env, homeDir = '', downloadsDir = '', extraRoots = [] } = {}) {
  const envWs = String(env.ONEBOT_WS || env.NAPCAT_WS || '').trim();
  if (envWs) {
    const envToken = String(env.ONEBOT_TOKEN || env.NAPCAT_TOKEN || '');
    const root = String(env.ONEBOT_ROOT || settings.gatewayRoot || settings.snowlumaRoot || settings.napcatRoot || '');
    const detected = detectGateway(root);
    return {
      ...(detected || {}),
      type: detected?.type || 'env',
      name: detected?.name || 'OneBot（环境变量）',
      root: detected?.root || root,
      wsUrl: envWs,
      wsPort: (() => { try { return Number(new URL(envWs).port) || 3001; } catch { return 3001; } })(),
      token: envToken || detected?.token || '',
      webuiUrl: detected?.webuiUrl || '',
      launcher: detected?.launcher || null,
      source: 'environment',
    };
  }
  const savedRoots = [settings.gatewayRoot, settings.snowlumaRoot, settings.napcatRoot, env.ONEBOT_ROOT]
    .filter(Boolean);
  for (const root of savedRoots) {
    const gateway = detectGateway(root);
    if (gateway) return gateway;
  }
  return scanGatewayCandidates({ env, homeDir, downloadsDir, extraRoots }).gateway;
}

function publicGateway(gateway) {
  if (!gateway) return null;
  return {
    type: gateway.type,
    name: gateway.name,
    root: gateway.root,
    wsUrl: gateway.wsUrl,
    wsPort: gateway.wsPort,
    webuiUrl: gateway.webuiUrl,
    launcher: gateway.launcher,
    uin: gateway.uin || '',
  };
}

module.exports = {
  readNapCatGateway,
  readSnowLumaGateway,
  detectGateway,
  scanGatewayCandidates,
  resolveGateway,
  publicGateway,
  findLauncher,
  isDirectory,
  isFile,
  readJson,
};
