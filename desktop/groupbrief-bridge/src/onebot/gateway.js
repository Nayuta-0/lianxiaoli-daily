import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';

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
  const suffix = !pathname || pathname === '/' ? '' : (pathname.startsWith('/') ? pathname : `/${pathname}`);
  return `ws://${localHost(host)}:${Number(port) || 3001}${suffix}`;
}

function findLauncher(root) {
  if (!root) return null;
  for (const name of ['launcher.bat', 'launcher-user.bat', 'launcher-win10.bat']) {
    const candidate = path.join(root, name);
    if (isFile(candidate)) return candidate;
  }
  return null;
}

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
      type: 'napcat', name: 'NapCat', root: path.resolve(root),
      wsUrl: wsUrlFor(server.host, port, server.path || '/'),
      token: String(server.token || ''), source: file,
    };
  }
  return null;
}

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
    const port = Number(server.port) || 3001;
    return {
      type: 'snowluma', name: 'SnowLuma', root: path.resolve(root),
      wsUrl: wsUrlFor(server.host, port, server.path || '/'),
      token: String(server.accessToken ?? server.access_token ?? server.token ?? ''),
      uin: /^onebot_(\d+)\.json$/i.exec(entry.name)?.[1] || '',
      source: entry.file,
    };
  }
  return null;
}

export function detectGateway(root) {
  if (!root) return null;
  const resolved = path.resolve(root);
  return readSnowLumaGateway(resolved) || readNapCatGateway(resolved) || null;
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

export function scanGatewayCandidates({ savedRoot = '', env = process.env, homeDir = '', downloadsDir = '' } = {}) {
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
  roots.push(...childrenMatching(downloadsDir || path.join(home, 'Downloads'), /snowluma|napcat/i, 2));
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

export function resolveGateway({ settings = {}, env = process.env, homeDir = '', downloadsDir = '' } = {}) {
  const envWs = String(env.ONEBOT_WS || env.NAPCAT_WS || '').trim();
  if (envWs) {
    const root = String(env.ONEBOT_ROOT || settings.gatewayRoot || settings.snowlumaRoot || settings.napcatRoot || '');
    const detected = detectGateway(root);
    return {
      ...(detected || {}),
      type: detected?.type || 'env', name: detected?.name || 'OneBot（环境变量）',
      root: detected?.root || root,
      wsUrl: envWs,
      token: String(env.ONEBOT_TOKEN || env.NAPCAT_TOKEN || detected?.token || ''),
      source: 'environment',
    };
  }
  for (const root of [settings.gatewayRoot, settings.snowlumaRoot, settings.napcatRoot, env.ONEBOT_ROOT]) {
    const gateway = detectGateway(root);
    if (gateway) return gateway;
  }
  return scanGatewayCandidates({ env, homeDir, downloadsDir }).gateway;
}

export function publicGateway(gateway) {
  if (!gateway) return null;
  return {
    type: gateway.type, name: gateway.name, root: gateway.root, wsUrl: gateway.wsUrl,
    uin: gateway.uin || '',
  };
}

export { findLauncher };
