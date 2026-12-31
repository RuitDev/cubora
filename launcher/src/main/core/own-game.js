'use strict';

/**
 * The Minecraft somebody plays with on this computer: its singleplayer worlds, copies of them, and its list of
 * servers. Nothing is ever deleted here, and what is changed is copied first.
 */

const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { pipeline } = require('node:stream/promises');
const yazl = require('yazl');
const importing = require('./importing');
const nbt = require('./nbt');
const ping = require('./ping');
const { UserError } = require('./net');

const COMPOUND = 10;
const LIST = 9;
const STRING = 8;

/** Where Minecraft keeps its things unless told otherwise. */
function usual({ platform = process.platform, env = process.env, home = os.homedir() } = {}) {
  if (platform === 'win32') return path.join(env.APPDATA || path.join(home, 'AppData', 'Roaming'), '.minecraft');
  if (platform === 'darwin') return path.join(home, 'Library', 'Application Support', 'minecraft');
  return path.join(home, '.minecraft');
}

const isGame = (folder) => ['saves', 'options.txt'].some((name) => fs.existsSync(path.join(folder, name)));

function check(folder) {
  if (!isGame(folder)) throw new UserError('This is not the folder of a Minecraft game. It has a folder called saves in it.');
  return folder;
}

/** The singleplayer worlds, the one played last first. */
async function worlds(game) {
  const saves = path.join(game, 'saves');
  const out = [];
  for (const id of await fs.promises.readdir(saves).catch(() => [])) {
    try {
      const folder = path.join(saves, id);
      const data = nbt.read(await fs.promises.readFile(path.join(folder, 'level.dat'))).Data;
      out.push({ id, name: String(data.LevelName || id).replace(/§./g, '').slice(0, 60), played: Number(data.LastPlayed) || 0, version: String(data.Version?.Name || '').slice(0, 30) });
    } catch { /* not a world, or a damaged one */ }
  }
  return out.sort((a, b) => b.played - a.played);
}

/** The folder of one world. Only names that are really there, so nothing outside can be meant. */
async function worldFolder(game, id) {
  const saves = path.join(game, 'saves');
  if (!(await fs.promises.readdir(saves).catch(() => [])).includes(id)) throw new UserError('This world is not there any more.');
  return path.join(saves, id);
}

const two = (number) => String(number).padStart(2, '0');

/** A copy of one world as a zip in `target`. Resolves { file, size }. */
async function backUp(game, id, target, { onProgress = () => {}, now = new Date() } = {}) {
  const folder = await worldFolder(game, id);
  const files = await importing.files(folder, (inner) => path.basename(inner) === 'session.lock');
  const total = files.reduce((sum, file) => sum + file.size, 0);
  const date = `${now.getFullYear()}-${two(now.getMonth() + 1)}-${two(now.getDate())} ${two(now.getHours())}.${two(now.getMinutes())}.${two(now.getSeconds())}`;
  const file = path.join(target, `${id} ${date}.zip`);
  const part = `${file}.part`;
  try {
    await fs.promises.mkdir(target, { recursive: true });
    const zip = new yazl.ZipFile();
    let done = 0;
    const written = new Promise((resolve, reject) => {
      zip.on('error', reject);
      pipeline(zip.outputStream, fs.createWriteStream(part)).then(resolve, reject);
    });
    for (const one of files) zip.addFile(one.from, [id, ...one.to.split(path.sep)].join('/'), { compressionLevel: 1 });
    zip.outputStream.on('data', (chunk) => { done += chunk.length; onProgress(Math.min(done, total), total); });
    zip.end();
    await written;
    await fs.promises.rename(part, file);
    return { file, size: (await fs.promises.stat(file)).size };
  } catch (error) {
    await fs.promises.rm(part, { force: true });
    if (error.code === 'ENOSPC') throw new UserError('The disk is full. Free some space and try again.');
    throw new UserError('The world could not be copied. Leave the world in Minecraft and try again.', { cause: error });
  }
}

/** Puts a world beside the others, under a name that is free. Resolves with that name. */
async function putBack(game, folder, base = path.basename(folder)) {
  const saves = path.join(check(game), 'saves');
  let name = base;
  for (let i = 2; fs.existsSync(path.join(saves, name)); i++) name = `${base} (${i})`;
  await fs.promises.cp(folder, path.join(saves, name), { recursive: true });
  return name;
}

// ---- the list of servers in Minecraft ------------------------------------------------------------------

const text = (value) => {
  const bytes = Buffer.from(value, 'utf8');
  const length = Buffer.alloc(2);
  length.writeUInt16BE(bytes.length);
  return Buffer.concat([length, bytes]);
};
const entry = (name, value) => Buffer.concat([Buffer.from([STRING]), text(name), text(value)]);
const count = (number) => {
  const bytes = Buffer.alloc(4);
  bytes.writeInt32BE(number);
  return bytes;
};

/** servers.dat with one more server, or null when the address is in it. Everything that was there stays byte for byte. */
function withServer(raw, { name, address }) {
  const added = Buffer.concat([entry('name', name), entry('ip', address), Buffer.from([0])]);
  const fresh = Buffer.concat([Buffer.from([COMPOUND]), text(''), Buffer.from([LIST]), text('servers'), Buffer.from([COMPOUND]), count(1), added, Buffer.from([0])]);
  if (!raw?.length) return fresh;
  let place = null;
  const { servers } = nbt.read(raw, (depth, key, from, to) => { if (depth === 1 && key === 'servers') place = { from, to }; });
  if (!place) return Buffer.concat([raw.subarray(0, -1), fresh.subarray(3)]);
  if (servers.some((one) => String(one.ip).toLowerCase() === address)) return null;
  const head = place.from + 1 + text('servers').length; // its type and name; then the type and the number of what is inside
  return Buffer.concat([raw.subarray(0, head), Buffer.from([COMPOUND]), count(servers.length + 1), raw.subarray(head + 5, place.to), added, raw.subarray(place.to)]);
}

/** Puts a server into Minecraft's own list. False when it is there. The list from before is kept beside it. */
async function addServer(game, { name, address }) {
  const { text: clean } = ping.parseAddress(address);
  const file = path.join(check(game), 'servers.dat');
  const raw = await fs.promises.readFile(file).catch((error) => {
    if (error.code === 'ENOENT') return null;
    throw error;
  });
  let next;
  try {
    next = withServer(raw, { name: String(name || clean).slice(0, 60), address: clean });
    if (next) nbt.read(next); // never leave Minecraft with a list it can not read
  } catch (error) {
    throw new UserError('Minecraft’s list of servers could not be read. Copy the address and add it in Minecraft.', { cause: error });
  }
  if (!next) return false;
  if (raw) await fs.promises.writeFile(`${file}.before-cubora`, raw);
  await fs.promises.writeFile(`${file}.new`, next);
  await fs.promises.rename(`${file}.new`, file);
  return true;
}

module.exports = { addServer, backUp, check, isGame, putBack, usual, withServer, worldFolder, worlds };
