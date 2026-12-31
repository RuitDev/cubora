'use strict';

/**
 * The Files page: looking around in the folder of a server, and changing what is in it. Every path is relative to that
 * folder and can not leave it. What a saved file replaces is kept, so that a mistake can be taken back.
 */

const fs = require('node:fs');
const path = require('node:path');
const { UserError } = require('./net');

const MAX_TEXT = 1024 * 1024;
const MAX_LISTED = 2000;
const KEPT = 10; // older versions of one file
const TEXT = /\.(?:ya?ml|json5?|jsonc|properties|toml|txt|md|cfg|conf|ini|log|csv|xml|mcmeta|mcfunction|sh|bat|cmd|sk|js|lang|html|css|secret)$/i;

const VERSIONED = /^(\d{13})$/;

/** The place on the disk. Links that lead out of the server's folder are refused too. */
function inside(root, given) {
  const relative = String(given ?? '').replace(/\\/g, '/');
  if (relative.includes('\0')) throw new UserError('This is not in the folder of the server.');
  const file = path.resolve(root, `./${relative}`);
  const within = (base, one) => one === base || one.startsWith(base + path.sep);
  if (!within(path.resolve(root), file)) throw new UserError('This is not in the folder of the server.');
  const real = fs.realpathSync(root);
  // What does not exist yet is judged by the folder it would be in.
  for (let at = file; ; at = path.dirname(at)) {
    if (fs.lstatSync(at, { throwIfNoEntry: false })) {
      let target;
      try { target = fs.realpathSync(at); } catch { throw new UserError('This link leads nowhere.'); }
      if (!within(real, target)) throw new UserError('This leads out of the folder of the server.');
      return file;
    }
    if (at === path.dirname(at)) throw new UserError('This folder is gone.');
  }
}

const relativeTo = (root, file) => path.relative(path.resolve(root), file).split(path.sep).join('/');

/** A name for something new: one that every system takes. */
function goodName(given) {
  const name = String(given ?? '').trim();
  // eslint-disable-next-line no-control-regex
  if (!name || name.length > 120 || /[\\/:*?"<>|\u0000-\u001f]/.test(name) || /^\.{1,2}$|[. ]$/.test(name) || /^(?:con|prn|aux|nul|com\d|lpt\d)(?:\.|$)/i.test(name)) {
    throw new UserError('This name does not work for a file. Use letters, numbers, dots and dashes.');
  }
  return name;
}

function list(root, folder) {
  const dir = inside(root, folder);
  let found;
  try {
    found = fs.readdirSync(dir, { withFileTypes: true });
  } catch {
    throw new UserError('This folder can not be opened.');
  }
  const entries = found.slice(0, MAX_LISTED).flatMap((one) => {
    const stat = fs.statSync(path.join(dir, one.name), { throwIfNoEntry: false });
    if (!stat) return [];
    return [{ name: one.name, folder: stat.isDirectory(), size: stat.isDirectory() ? null : stat.size, changed: stat.mtimeMs, text: stat.isFile() && TEXT.test(one.name) }];
  });
  entries.sort((a, b) => b.folder - a.folder || a.name.localeCompare(b.name, 'en', { numeric: true, sensitivity: 'base' }));
  return { folder: relativeTo(root, dir), entries, more: Math.max(0, found.length - MAX_LISTED) };
}

function read(root, given) {
  const file = inside(root, given);
  const stat = fs.statSync(file, { throwIfNoEntry: false });
  if (!stat?.isFile()) throw new UserError('This file is gone.');
  if (stat.size > MAX_TEXT) throw new UserError('This file is too large to open here. Use "Show in folder".');
  const bytes = fs.readFileSync(file);
  const text = bytes.toString('utf8');
  // Anything that would not come out the same when it is saved is left alone.
  if (bytes.includes(0) || !Buffer.from(text, 'utf8').equals(bytes)) throw new UserError('This is not a text file, so it can not be opened here.');
  return { file: relativeTo(root, file), text, changed: stat.mtimeMs };
}

/** Where older versions of a file are kept: beside the server's folder, so that no plugin finds them. */
const keptIn = (kept, relative) => path.join(kept, ...relative.split('/').map(encodeURIComponent));

function versions(root, kept, given) {
  const dir = keptIn(kept, relativeTo(root, inside(root, given)));
  try {
    return fs.readdirSync(dir).filter((name) => VERSIONED.test(name)).map(Number).sort((a, b) => b - a);
  } catch {
    return [];
  }
}

function readVersion(root, kept, given, at) {
  if (!versions(root, kept, given).includes(Number(at))) throw new UserError('This version is gone.');
  return fs.readFileSync(path.join(keptIn(kept, relativeTo(root, inside(root, given))), String(Number(at))), 'utf8');
}

/** Saves a text file. `changed` is when it was last changed when it was opened; null makes a new one. */
function write(root, kept, given, text, changed) {
  const file = inside(root, given);
  if (typeof text !== 'string' || Buffer.byteLength(text) > MAX_TEXT) throw new UserError('This is too much text for one file.');
  const stat = fs.statSync(file, { throwIfNoEntry: false });
  if (changed === null ? stat : !stat?.isFile()) throw new UserError(stat ? 'There is already something with this name.' : 'This file is gone.');
  if (stat && Math.abs(stat.mtimeMs - changed) > 1) throw new UserError('The file was changed by something else since you opened it, perhaps by the server. Copy your text, then open the file again.');
  if (stat) {
    const dir = keptIn(kept, relativeTo(root, file));
    fs.mkdirSync(dir, { recursive: true });
    fs.copyFileSync(file, path.join(dir, String(Date.now())));
    for (const old of versions(root, kept, given).slice(KEPT)) fs.rmSync(path.join(dir, String(old)), { force: true });
  }
  const real = stat ? fs.realpathSync(file) : file;
  fs.writeFileSync(`${real}.tmp`, text, stat ? { mode: stat.mode } : {});
  fs.renameSync(`${real}.tmp`, real);
  return fs.statSync(real).mtimeMs;
}

function free(file) {
  if (fs.lstatSync(file, { throwIfNoEntry: false })) throw new UserError('There is already something with this name.');
  return file;
}

function makeFolder(root, folder, name) {
  fs.mkdirSync(free(path.join(inside(root, folder), goodName(name))));
}

function rename(root, given, name) {
  const file = inside(root, given);
  if (file === path.resolve(root)) throw new UserError('This is the folder of the server itself.');
  const target = path.join(path.dirname(file), goodName(name));
  // Only other capitals: on Windows and macOS that is the same file.
  if (target.toLowerCase() !== file.toLowerCase()) free(target);
  fs.renameSync(file, target);
  return relativeTo(root, target);
}

/** Copies files or folders from elsewhere on the computer in here. Nothing is replaced. */
async function add(root, folder, sources) {
  const dir = inside(root, folder);
  const targets = sources.map((from) => [from, free(path.join(dir, goodName(path.basename(from))))]);
  for (const [from, to] of targets) {
    if (path.resolve(root).startsWith(path.resolve(from) + path.sep) || dir === path.resolve(from) || dir.startsWith(path.resolve(from) + path.sep)) throw new UserError('A folder can not be copied into itself.');
    await fs.promises.cp(from, to, { recursive: true, errorOnExist: true, force: false });
  }
  return targets.length;
}

/** What must not be moved while the server uses it: only loose text files are safe then. */
function onlyWhenOff(root, given) {
  const file = inside(root, given);
  if (file === path.resolve(root)) throw new UserError('This is the folder of the server itself.');
  return fs.statSync(file).isDirectory() || !TEXT.test(file);
}

module.exports = { add, inside, list, makeFolder, onlyWhenOff, read, readVersion, rename, versions, write };
