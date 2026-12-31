'use strict';

/**
 * Modpacks from modrinth.com (.mrpack files): finding one, and putting one into the folder of a server or of a game. A
 * pack is a list of downloads with their checksums, and a few files of its own.
 */

const fs = require('node:fs');
const path = require('node:path');
const { pipeline } = require('node:stream/promises');
const yazl = require('yazl');
const archive = require('./archive');
const loaders = require('./loaders');
const modrinth = require('./modrinth');
const ownGame = require('./own-game');
const { OLDEST, compareVersions } = require('./paper');
const { UserError, download } = require('./net');
const { withZip } = require('./zip');

const INDEX = 'modrinth.index.json';
const MAX_INDEX = 16 * 1024 * 1024;
/* The only places a pack may name, as modrinth.com lays down. */
const HOSTS = ['cdn.modrinth.com', 'github.com', 'raw.githubusercontent.com', 'gitlab.com'];
const NAMES = { 'fabric-loader': 'fabric', neoforge: 'neoforge', forge: 'forge' };
const AT_ONCE = 6;
/* A server has no screen, and its own settings are the launcher's business. */
const NOT_ON_SERVERS = /^(resourcepacks|shaderpacks|screenshots|saves|libraries|versions)\/|^(server\.properties|eula\.txt|options\.txt|servers\.dat|ops\.json|whitelist\.json|banned-[a-z]+\.json|usercache\.json|[^/]*\.(jar|bat|cmd|sh|ps1|exe))$/i;
const NOT_IN_GAMES = /^(saves|libraries|versions)\/|^[^/]*\.(jar|bat|cmd|sh|ps1|exe)$/i;

/** Whether this path stays inside the folder it is put into, on every system. */
const isInside = (name) => typeof name === 'string' && name.length > 0 && name.length < 400 && !/[\\:*?"<>|\u0000-\u001f]/.test(name)
  && name.split('/').every((part) => part && part !== '.' && part !== '..' && !/[. ]$/.test(part));

function checkFile(one) {
  const url = one?.downloads?.find((each) => {
    try {
      const { protocol, host } = new URL(each);
      return protocol === 'https:' && HOSTS.includes(host);
    } catch {
      return false;
    }
  });
  if (!isInside(one?.path) || !url || !/^[0-9a-f]{128}$/i.test(one.hashes?.sha512 || '')) throw new UserError('This modpack has a file in it that the launcher does not accept.');
  return { path: one.path, url, sha1: String(one.hashes.sha1 || ''), sha512: one.hashes.sha512, size: Number(one.fileSize) || 0, client: one.env?.client || 'required', server: one.env?.server || 'required' };
}

/** What a pack says about itself: { name, number, loader, minecraft, build, files }. */
function read(file) {
  let index;
  try {
    index = JSON.parse(withZip(file, (entry) => entry(INDEX), { most: MAX_INDEX }));
  } catch (error) {
    throw new UserError(`${path.basename(file)} is not a modpack from Modrinth, or it is damaged.`, { cause: error });
  }
  if (!index || index.formatVersion !== 1 || index.game !== 'minecraft' || !Array.isArray(index.files)) throw new UserError(`${path.basename(file)} is not a modpack from Modrinth, or it is damaged.`);
  const { minecraft, ...others } = index.dependencies || {};
  const [key, build] = Object.entries(others).find(([one]) => NAMES[one]) || [];
  if (!key) throw new UserError('This modpack is not made for Fabric, NeoForge or Forge.');
  return { name: String(index.name || 'Modpack').slice(0, 80), number: String(index.versionId || '').slice(0, 40), ...checkProgram({ loader: NAMES[key], minecraft, build }), files: index.files.map(checkFile) };
}

/** The three words that become parts of addresses and folders. */
function checkProgram({ loader, minecraft, build }) {
  loaders.find(loader);
  if (!/^\d+(\.\d+)+$/.test(minecraft || '') || !/^[\w.+-]{1,40}$/.test(build || '')) throw new UserError('This modpack does not say which Minecraft it is for.');
  if (compareVersions(minecraft, OLDEST) < 0) throw new UserError(`This modpack is for Minecraft ${minecraft}. The launcher can run ${OLDEST} and newer.`);
  if (loader === 'neoforge' && minecraft === '1.20.1') throw new UserError('This modpack is for NeoForge on Minecraft 1.20.1, which the launcher can not run.');
  return { loader, minecraft, build };
}

/** Works on many at the same time, and gives up on all of them when one fails. */
async function each(all, work) {
  const left = [...all];
  await Promise.all(Array.from({ length: Math.min(AT_ONCE, left.length) }, async () => {
    try {
      while (left.length) await work(left.shift());
    } catch (error) {
      left.length = 0;
      throw error;
    }
  }));
}

/** Downloads files of the kind `read` gives into `folder`. What is there and right stays. */
async function fetchAll(files, folder, { signal, onProgress = () => {} } = {}) {
  const total = files.reduce((sum, one) => sum + one.size, 0);
  let done = 0;
  onProgress(0, total);
  await each(files, async (one) => {
    await download(one.url, path.join(folder, ...one.path.split('/')), { sha512: one.sha512, size: one.size, signal });
    done += one.size;
    onProgress(done, total);
  });
}

/** Copies the pack's own files over. `keep` leaves what is there already. Returns their paths. */
async function copyOwn(unpacked, folder, sides, leftOut, keep = false) {
  const copied = new Set();
  for (const side of sides) {
    const from = path.join(unpacked, side);
    const names = await fs.promises.readdir(from, { recursive: true, withFileTypes: true }).catch(() => []);
    for (const entry of names) {
      if (!entry.isFile()) continue;
      const source = path.join(entry.parentPath, entry.name);
      const name = path.relative(from, source).split(path.sep).join('/');
      if (!isInside(name) || leftOut.test(name)) continue;
      const target = path.join(folder, ...name.split('/'));
      copied.add(name);
      if (keep && fs.existsSync(target)) continue;
      await fs.promises.mkdir(path.dirname(target), { recursive: true });
      await fs.promises.copyFile(source, target);
    }
  }
  return [...copied];
}

/** Unpacks a pack for as long as `work` needs it. */
async function unpacked(file, signal, work) {
  const folder = `${file}.unpacked`;
  await fs.promises.rm(folder, { recursive: true, force: true });
  try {
    await archive.unpack(file, folder, { signal });
    return await work(folder);
  } finally {
    await fs.promises.rm(folder, { recursive: true, force: true });
  }
}

const PROJECT = /^https:\/\/cdn\.modrinth\.com\/data\/([A-Za-z0-9]{8})\//;

/** Mods that only work in a player's own game stop many servers. Not every pack says which ones those are, but Modrinth does. */
async function forServers(files) {
  const wanted = files.filter((one) => one.server !== 'unsupported' && !NOT_ON_SERVERS.test(one.path));
  const sides = await modrinth.sides(wanted.map((one) => PROJECT.exec(one.url)?.[1]).filter(Boolean)).catch(() => new Map());
  return wanted.filter((one) => sides.get(PROJECT.exec(one.url)?.[1])?.server !== 'unsupported');
}

/** The pack on a server. Returns the mods it put there. */
async function onServer(file, serverDir, options) {
  const pack = read(file);
  const files = await forServers(pack.files);
  await fetchAll(files, serverDir, options);
  const own = await unpacked(file, options.signal, (folder) => copyOwn(folder, serverDir, ['overrides', 'server-overrides'], NOT_ON_SERVERS));
  return [...files.map((one) => one.path), ...own].filter((one) => /^mods\/[^/]+\.jar$/i.test(one)).map((one) => one.slice('mods/'.length));
}

/** The pack in a game of its own. `without(name)` says which mods the server does not have any more. Returns the paths. */
async function inGame(file, folder, { without = () => false, keep = false, ...options }) {
  const wanted = (name) => !NOT_IN_GAMES.test(name) && !(name.startsWith('mods/') && without(name.slice('mods/'.length)));
  const files = read(file).files.filter((one) => one.client !== 'unsupported' && wanted(one.path));
  await fetchAll(files, folder, options);
  const own = await unpacked(file, options.signal, async (from) => copyOwn(from, folder, ['overrides', 'client-overrides'], NOT_IN_GAMES, keep));
  const gone = own.filter((name) => !wanted(name));
  for (const name of gone) await fs.promises.rm(path.join(folder, ...name.split('/')), { force: true });
  return [...files.map((one) => one.path), ...own.filter((name) => !gone.includes(name))];
}

/**
 * Makes a pack for friends: the one the server was made from, if any, with what was added and without what was taken
 * out. Mods that Modrinth does not have go in as they are.
 */
async function make(target, { name, loader, minecraft, build, pack, without, files, jars, address, signal }) {
  const zip = new yazl.ZipFile();
  const gone = (one) => one.startsWith('mods/') && without.includes(one.slice('mods/'.length));
  const original = pack ? JSON.parse(withZip(pack, (entry) => entry(INDEX), { most: MAX_INDEX })).files.filter((one) => !gone(one.path)) : [];
  const more = files.map((one) => ({ path: `mods/${one.file}`, hashes: { sha1: one.sha1, sha512: one.sha512 }, env: { client: 'required', server: 'required' }, downloads: [one.url], fileSize: one.size }));
  const [key] = Object.entries(NAMES).find(([, one]) => one === loader);
  const index = { formatVersion: 1, game: 'minecraft', versionId: new Date().toISOString().slice(0, 10), name, files: [...original, ...more], dependencies: { minecraft, [key]: build } };
  const part = `${target}.part`;
  const write = async (from) => {
    zip.addBuffer(Buffer.from(JSON.stringify(index)), INDEX);
    for (const side of from ? ['overrides', 'client-overrides'] : []) {
      for (const one of await fs.promises.readdir(path.join(from, side), { recursive: true, withFileTypes: true }).catch(() => [])) {
        const source = path.join(one.parentPath, one.name);
        const inner = path.relative(path.join(from, side), source).split(path.sep).join('/');
        if (one.isFile() && isInside(inner) && !gone(inner) && inner !== 'servers.dat') zip.addFile(source, `${side}/${inner}`);
      }
    }
    for (const jar of jars) zip.addFile(jar, `overrides/mods/${path.basename(jar)}`);
    if (address) zip.addBuffer(ownGame.withServer(null, { name, address }), 'overrides/servers.dat');
    zip.end();
    await new Promise((resolve, reject) => {
      zip.on('error', reject);
      pipeline(zip.outputStream, fs.createWriteStream(part), { signal }).then(resolve, reject);
    });
    await fs.promises.rename(part, target);
  };
  try {
    await (pack ? unpacked(pack, signal, write) : write(null));
  } finally {
    await fs.promises.rm(part, { force: true });
  }
}

module.exports = { checkProgram, fetchAll, inGame, isInside, make, onServer, read };
