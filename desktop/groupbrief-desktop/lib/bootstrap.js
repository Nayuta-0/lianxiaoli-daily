'use strict';
const fs = require('node:fs');
const path = require('node:path');
const LAUNCHERS = ['launcher.bat', 'launcher-user.bat', 'launcher-win10.bat'];
function findLauncher(root) {
  if (!root) return null;
  for (const name of LAUNCHERS) {
    const candidate = path.join(root, name);
    if (fs.existsSync(candidate) && fs.statSync(candidate).isFile()) return candidate;
  }
  return null;
}
function directoriesIn(root, depth = 2) {
  const found = [];
  if (!root || !fs.existsSync(root)) return found;
  const visit = (dir, left) => {
    let entries = [];
    try { entries = fs.readdirSync(dir, { withFileTypes: true }); } catch { return; }
    for (const entry of entries) {
      if (!entry.isDirectory() || ['node_modules', '.git', 'cache', 'Windows', 'Program Files'].includes(entry.name)) continue;
      const full = path.join(dir, entry.name);
      found.push(full);
      if (left > 0) visit(full, left - 1);
    }
  };
  visit(root, depth);
  return found;
}
function scanNapCatCandidates({ savedRoot = '', homeDir = process.env.USERPROFILE, downloadsDir = '' } = {}) {
  const roots = [];
  const add = (value) => { if (value && !roots.includes(value)) roots.push(value); };
  add(savedRoot);
  add(path.join(homeDir || '', 'Desktop', 'NapCat.Shell'));
  add('D:\\NapCat.Shell');
  const downloads = downloadsDir || path.join(homeDir || '', 'Downloads');
  for (const dir of directoriesIn(downloads, 3)) {
    if (/napcat/i.test(path.basename(dir))) add(dir);
  }
  const candidates = roots.map((root) => ({ root, launcher: findLauncher(root) })).filter((item) => item.launcher);
  return { candidates, selectedRoot: candidates[0]?.root || null, launcher: candidates[0]?.launcher || null };
}
function bootstrapStatus({ root, launcher, port3001, port6099, qqLoggedIn, gateway = null, webuiUp = false, connectionReady = false }) {
  if ((connectionReady || port3001) && qqLoggedIn) return 'CONNECTED';
  if (gateway) {
    if (webuiUp) return 'LOGIN_REQUIRED';
    return root && (launcher || gateway) ? 'FOUND' : 'MISSING';
  }
  if (!root || !launcher) return 'MISSING';
  if (port6099 && !qqLoggedIn) return 'LOGIN_REQUIRED';
  if (port6099) return 'STARTING';
  return 'FOUND';
}
module.exports = { findLauncher, scanNapCatCandidates, bootstrapStatus };
