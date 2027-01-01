'use strict';

/** Reading the logs of a server, also the packed ones of earlier days: searching them, and finding what goes wrong often. */

const fs = require('node:fs');
const path = require('node:path');
const { promisify } = require('node:util');
const gunzip = promisify(require('node:zlib').gunzip);

const MAX_FILES = 60;
const MAX_BYTES = 40 * 1024 * 1024; // of one log, unpacked
const MAX_FOUND = 400;
const DATED = /^(\d{4}-\d\d-\d\d)-\d+\.log(?:\.gz)?$/;
const LEVEL = /^\[[^\]]*?\b(WARN|ERROR|FATAL)\]|^\[[^\]]+\] \[[^\]]+\/(WARN|ERROR|FATAL)\]/;
/* What Cubora answers to the launcher. */
const OURS = /\]: (?:\[Cubora\] )?Cubora (?:lag|load|load world|history|history entry): [{\d]/;
const TRACE = /^\s+(?:at |\.\.\. \d+ more)|^Caused by: /;

/** The logs, the newest first: { name, day, latest, changed, size }. */
function list(serverDir) {
  const dir = path.join(serverDir, 'logs');
  let names;
  try { names = fs.readdirSync(dir); } catch { return []; }
  return names.flatMap((name) => {
    const day = DATED.exec(name)?.[1];
    if (!day && name !== 'latest.log') return [];
    const stat = fs.statSync(path.join(dir, name), { throwIfNoEntry: false });
    return stat?.isFile() ? [{ name, day: day || null, latest: !day, changed: stat.mtimeMs, size: stat.size }] : [];
  }).sort((a, b) => b.latest - a.latest || b.name.localeCompare(a.name, 'en', { numeric: true })).slice(0, MAX_FILES);
}

/** The lines of one log. One that can not be read, or is far too large, has none. */
async function lines(serverDir, log) {
  try {
    const bytes = log.size > MAX_BYTES ? null : await fs.promises.readFile(path.join(serverDir, 'logs', log.name));
    if (!bytes) return [];
    const text = log.name.endsWith('.gz') ? await gunzip(bytes, { maxOutputLength: MAX_BYTES }) : bytes;
    return text.toString('utf8').split(/\r?\n/);
  } catch {
    return [];
  }
}

/** warn, error or null. */
function level(line) {
  const found = LEVEL.exec(line);
  const kind = found?.[1] || found?.[2];
  return kind ? (kind === 'WARN' ? 'warn' : 'error') : TRACE.test(line) ? 'error' : null;
}

/** Lines with all the words in them. `only`: all, warn (with errors) or error. The newest come first. */
async function search(serverDir, { text = '', only = 'all', log = null } = {}) {
  const words = String(text).toLowerCase().split(/\s+/).filter(Boolean);
  const wanted = list(serverDir).filter((one) => !log || one.name === log);
  const found = [];
  for (const one of wanted) {
    const all = await lines(serverDir, one);
    for (let at = all.length - 1; at >= 0; at--) {
      const line = all[at];
      if (!line || OURS.test(line)) continue;
      if (words.length) {
        const low = line.toLowerCase();
        if (!words.every((word) => low.includes(word))) continue;
      }
      if (only !== 'all') {
        const kind = level(line);
        if (!kind || (only === 'error' && kind !== 'error')) continue;
      }
      found.push({ log: one.name, day: one.day, line: at, text: line.slice(0, 1000) });
      if (found.length >= MAX_FOUND) return { found, more: true };
    }
  }
  return { found, more: false };
}

/** The lines before and after one, to see what led to it. */
async function around(serverDir, name, at) {
  const log = list(serverDir).find((one) => one.name === name);
  if (!log) return [];
  const all = await lines(serverDir, log);
  return all.slice(Math.max(0, at - 15), at + 40).map((line) => line.slice(0, 1000));
}

/** What is said again and again, with numbers, ids and places left out, so that the same problem counts as one. */
const alike = (line) => line.replace(/^\[[^\]]*\](?: \[[^\]]*\])*:?\s*/, '').replace(/[0-9a-f]{8}-[0-9a-f-]{27}|0x[0-9a-f]+|@[0-9a-f]{5,}/gi, '#').replace(/-?\d+(?:[.,]\d+)*/g, '#').trim();

/** The warnings and errors of the last days in groups: { text, level, count, log, line }, the most frequent first. */
async function problems(serverDir, files = 5) {
  const groups = new Map();
  for (const one of list(serverDir).slice(0, files)) {
    const all = await lines(serverDir, one);
    for (let at = all.length - 1; at >= 0; at--) {
      if (!LEVEL.test(all[at])) continue;
      const key = alike(all[at]).slice(0, 200);
      if (!/\p{L}{3}/u.test(key)) continue; // only a line of stars
      const known = groups.get(key);
      if (known) known.count++;
      else groups.set(key, { text: all[at].slice(0, 500), level: level(all[at]), count: 1, log: one.name, line: at });
    }
  }
  return [...groups.values()].sort((a, b) => (b.level === 'error') - (a.level === 'error') || b.count - a.count).slice(0, 40);
}

module.exports = { around, level, lines, list, problems, search };
