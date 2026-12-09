#!/usr/bin/env node
'use strict';
// Builds the APK's read-only catalog from the REAL ECC sources (no hand-written lists).
// Output: app/src/main/assets/catalog.json + copied markdown under assets/ecc/.
const fs = require('fs');
const path = require('path');

const root = path.resolve(__dirname, '..', '..');
const outAssets = path.resolve(__dirname, '..', 'app', 'src', 'main', 'assets');

function frontmatter(text) {
  const m = text.match(/^---\r?\n([\s\S]*?)\r?\n---/);
  const fm = {};
  if (!m) return fm;
  for (const line of m[1].split(/\r?\n/)) {
    const kv = line.match(/^([A-Za-z0-9_-]+):\s*(.*)$/);
    if (kv) fm[kv[1]] = kv[2].replace(/^["']|["']$/g, '').trim();
  }
  return fm;
}

function copy(src, dst) {
  fs.mkdirSync(path.dirname(dst), { recursive: true });
  fs.copyFileSync(src, dst);
}

fs.rmSync(path.join(outAssets, 'ecc'), { recursive: true, force: true });
const catalog = { version: fs.readFileSync(path.join(root, 'VERSION'), 'utf8').trim(), agents: [], commands: [], skills: [] };

for (const f of fs.readdirSync(path.join(root, 'agents')).filter(n => n.endsWith('.md')).sort()) {
  const fm = frontmatter(fs.readFileSync(path.join(root, 'agents', f), 'utf8'));
  catalog.agents.push({ id: f.replace(/\.md$/, ''), description: fm.description || '', model: fm.model || '' });
  copy(path.join(root, 'agents', f), path.join(outAssets, 'ecc', 'agents', f));
}
for (const f of fs.readdirSync(path.join(root, 'commands')).filter(n => n.endsWith('.md')).sort()) {
  const fm = frontmatter(fs.readFileSync(path.join(root, 'commands', f), 'utf8'));
  catalog.commands.push({ id: f.replace(/\.md$/, ''), description: fm.description || '' });
  copy(path.join(root, 'commands', f), path.join(outAssets, 'ecc', 'commands', f));
}
for (const d of fs.readdirSync(path.join(root, 'skills'), { withFileTypes: true }).filter(e => e.isDirectory()).sort((a, b) => a.name.localeCompare(b.name))) {
  const skillFile = path.join(root, 'skills', d.name, 'SKILL.md');
  if (!fs.existsSync(skillFile)) continue;
  const fm = frontmatter(fs.readFileSync(skillFile, 'utf8'));
  catalog.skills.push({ id: d.name, description: fm.description || '' });
  copy(skillFile, path.join(outAssets, 'ecc', 'skills', d.name + '.md'));
}

fs.writeFileSync(path.join(outAssets, 'catalog.json'), JSON.stringify(catalog));
console.log(`catalog: agents=${catalog.agents.length} commands=${catalog.commands.length} skills=${catalog.skills.length} version=${catalog.version}`);
if (catalog.agents.length !== 72 || catalog.commands.length !== 99 || catalog.skills.length !== 328) {
  console.error('WARNING: counts differ from the expected 72/99/328');
  process.exitCode = 2;
}
