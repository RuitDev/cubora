'use strict';

/**
 * For servers that friends run in turns. Whoever runs one has all of its files, and nothing can limit what they do with
 * them. What can be limited is what comes back: with this on, the worlds and what the plugins saved are taken from a
 * friend, while operators, the list of who may join, programs and settings stay as they are on this computer.
 */

const fs = require('node:fs');
const path = require('node:path');
const backups = require('./backups');

/** Folders that hold programs or settings, so one with such a name is never a world. */
const RESERVED = new Set(['plugins', 'mods', 'config', 'libraries', 'versions', 'cache', 'logs', 'crash-reports', 'debug', 'bundler', 'old-worlds', 'datapacks', 'defaultconfigs', 'kubejs', 'scripts']);
const CODE = /\.(jar|class|so|dll|dylib|exe|bat|cmd|com|sh|ps1|vbs|js|mjs|py|lua|groovy|kts?|sk)$/i;
const NAMES = 'usercache.json'; // which player has which id, for the heads

const plain = (name) => name.toLowerCase().replace(/[. ]+$/, '');
/** Programs and main settings of plugins. */
const isOwn = (name) => CODE.test(plain(name)) || plain(name) === 'config.yml';

const inside = (folder) => fs.promises.readdir(folder, { withFileTypes: true }).catch(() => []);

async function isWorld(folder, entry) {
  return entry.isDirectory() && !RESERVED.has(plain(entry.name)) && fs.existsSync(path.join(folder, entry.name, 'level.dat'));
}

const drop = (file) => fs.promises.rm(file, { recursive: true, force: true });
const copy = (from, to) => fs.promises.cp(from, to, { recursive: true, preserveTimestamps: true });

/** Takes what is ours out of a folder of theirs, however deep. */
async function dropOwn(folder) {
  for (const entry of await inside(folder)) {
    const file = path.join(folder, entry.name);
    if (entry.isDirectory()) await dropOwn(file);
    else if (isOwn(entry.name)) await drop(file);
  }
}

/** And puts our own there. */
async function copyOwn(from, to) {
  for (const entry of await inside(from)) {
    const source = path.join(from, entry.name);
    const target = path.join(to, entry.name);
    if (entry.isDirectory()) await copyOwn(source, target);
    else if (isOwn(entry.name)) {
      await fs.promises.mkdir(to, { recursive: true });
      await copy(source, target);
    }
  }
}

/** `mine` is the server as it is here, `theirs` a folder with the one that came, which is changed. */
async function keepOwn(mine, theirs) {
  for (const entry of await inside(theirs)) {
    if (entry.name !== NAMES && plain(entry.name) !== 'plugins' && !(await isWorld(theirs, entry))) await drop(path.join(theirs, entry.name));
  }
  const [ours, came] = [mine, theirs].map((folder) => path.join(folder, 'plugins'));
  const known = new Map((await inside(ours)).filter((entry) => entry.isDirectory()).map((entry) => [entry.name, entry]));
  for (const entry of await inside(came)) {
    // Data of a plugin that is not here is of no use, and "update" is where Paper takes new programs from.
    const wanted = entry.isDirectory() && known.has(entry.name) && !entry.name.startsWith('.') && plain(entry.name) !== 'update';
    if (wanted) await dropOwn(path.join(came, entry.name));
    else await drop(path.join(came, entry.name));
  }
  for (const entry of await inside(ours)) {
    const [source, target] = [path.join(ours, entry.name), path.join(came, entry.name)];
    if (entry.name === '.paper-remapped') continue; // Paper makes it again
    if (entry.isDirectory() && fs.existsSync(target)) await copyOwn(source, target);
    else await fs.promises.cp(source, target, { recursive: true, preserveTimestamps: true, filter: (file) => !backups.isLeftOut(path.relative(mine, file)) });
  }
  for (const entry of await inside(mine)) {
    if (entry.name === NAMES || plain(entry.name) === 'plugins' || backups.isLeftOut(entry.name) || await isWorld(mine, entry)) continue;
    await copy(path.join(mine, entry.name), path.join(theirs, entry.name));
  }
}

module.exports = { keepOwn };
