'use strict';

/**
 * The same mods as a server in the Minecraft of this computer. Each server gets a game folder of its own and a line in
 * the Minecraft launcher, so worlds, settings and other mods of the player stay as they are.
 */

const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const loaders = require('./loaders');
const modpack = require('./modpack');
const modrinth = require('./modrinth');
const notes = require('./mods-note');
const ownGame = require('./own-game');
const sources = require('./sources');
const { UserError, download, getJson } = require('./net');
const { ensureJava } = require('./java');

const LIST = 'cubora-mods.json';
/* The Minecraft launcher has one of these, or the other when it comes from the Microsoft Store. */
const PROFILES = ['launcher_profiles.json', 'launcher_profiles_microsoft_store.json'];

const readJson = async (file) => {
  try {
    return JSON.parse(await fs.promises.readFile(file, 'utf8'));
  } catch {
    return null;
  }
};

async function writeJson(file, value) {
  await fs.promises.mkdir(path.dirname(file), { recursive: true });
  await fs.promises.writeFile(`${file}.new`, JSON.stringify(value, null, 2));
  await fs.promises.rename(`${file}.new`, file);
}

/** How much memory the game gets, by its number of mods: Minecraft's usual 2 GB are too little for most packs. */
function memory(mods, total = os.totalmem()) {
  const wanted = mods > 150 ? 8 : mods > 60 ? 6 : 4;
  return Math.max(2, Math.min(wanted, Math.floor(total / 1024 ** 3 / 2)));
}

/** Puts a line into the Minecraft launcher, or takes it out with null. False when there is no Minecraft launcher. */
async function setProfile(minecraft, id, profile) {
  let found = false;
  for (const name of PROFILES) {
    const file = path.join(minecraft, name);
    const all = await readJson(file);
    if (!all || typeof all !== 'object') continue;
    found = true;
    all.profiles = { ...all.profiles };
    if (profile) all.profiles[id] = { ...all.profiles[id], ...profile };
    else delete all.profiles[id];
    await writeJson(file, all);
  }
  return found;
}

/** Fabric, NeoForge or Forge for the player's own game. Resolves with the name of the version. */
async function addLoader({ loader, minecraft, build }, game, { dataDir, options }) {
  if (loader === 'fabric') {
    const version = await getJson(`${sources.fabric}/versions/loader/${minecraft}/${build}/profile/json`);
    if (!/^[\w.+-]+$/.test(version.id)) throw new UserError('Fabric could not be installed.');
    await writeJson(path.join(game, 'versions', version.id, `${version.id}.json`), version);
    return version.id;
  }
  const java = await ensureJava(await loaders.javaMinimum(minecraft), path.join(dataDir, 'java'), options('java'));
  // Their installers add a line of their own to the Minecraft launcher, and want its first file to be there.
  const file = path.join(game, PROFILES[0]);
  const before = await fs.promises.readFile(file).catch(() => null);
  if (!before) await writeJson(file, { profiles: {} });
  try {
    return await loaders.installClient(loader, minecraft, build, game, { java, cache: path.join(dataDir, 'cache', 'loaders'), ...options('loader') });
  } finally {
    if (before) await fs.promises.writeFile(file, before);
    else await fs.promises.rm(file, { force: true });
  }
}

/** The pack a version id stands for, kept for the next time. */
async function fetchPack(version, cache, options) {
  const [found] = await modrinth.byVersion([version]);
  if (!found || !/\.mrpack$/i.test(found.file)) throw new UserError('The modpack of this server is not on Modrinth any more. Ask the owner to send you the mods as a file.');
  const file = path.join(cache, `${version}.mrpack`);
  await download(found.url, file, { sha512: found.sha512, size: found.size, ...options });
  return file;
}

/**
 * Sets up a game with the mods in `note` (see mods-note.js) or in a pack `file`. Can be done again: only what changed is
 * fetched, and mods the player added stay. `options(step)` gives { signal, onProgress }.
 * @returns {Promise<{ mods: number, missing: string[], left: number }>}
 */
async function install({ id, name, folder, minecraft: game, dataDir, note = null, file = null, address = null, options }) {
  ownGame.check(game);
  if (!PROFILES.some((one) => fs.existsSync(path.join(game, one)))) {
    throw new UserError('The Minecraft launcher was never opened on this computer. Open it once, then try again. For another launcher, such as Prism, ask the owner for the mods as a file.');
  }
  const program = note || modpack.read(file);
  const before = (await readJson(path.join(folder, LIST))) || { files: [], pack: null };
  const version = await addLoader(program, game, { dataDir, options });

  await fs.promises.mkdir(path.join(folder, 'saves'), { recursive: true });
  const settings = path.join(folder, 'options.txt');
  // Keys and language as in the game the player has.
  if (!fs.existsSync(settings)) await fs.promises.copyFile(path.join(game, 'options.txt'), settings).catch(() => {});

  const files = [];
  const pack = file || (note.pack && await fetchPack(note.pack, path.join(dataDir, 'cache', 'packs'), options('addon')));
  const packName = note?.pack || (file && path.basename(file));
  if (pack) {
    const gone = new Set(note?.without);
    files.push(...await modpack.inGame(pack, folder, { without: (one) => gone.has(notes.markOf(one)), keep: before.pack === packName, ...options('modpack') }));
  }
  let left = note?.left || 0;
  if (note?.mods.length) {
    const found = (await modrinth.byVersion(note.mods)).filter((one) => /\.jar$/i.test(one.file) && modpack.isInside(one.file));
    left += new Set(note.mods).size - found.length;
    const jars = found.map((one) => ({ ...one, path: `mods/${one.file}` }));
    await modpack.fetchAll(jars, folder, options('mods'));
    files.push(...jars.map((one) => one.path));
  }
  // Mods that were in the list before and are not in it now. Settings of the player stay.
  for (const old of before.files) {
    if (!files.includes(old) && old.startsWith('mods/') && modpack.isInside(old)) await fs.promises.rm(path.join(folder, ...old.split('/')), { force: true });
  }
  await writeJson(path.join(folder, LIST), { files, pack: packName || null });
  if (address) await ownGame.addServer(folder, { name, address });

  const mods = files.filter((one) => /^mods\/.+\.jar$/i.test(one)).length;
  const now = new Date().toISOString();
  await setProfile(game, `cubora-${id}`, { name: `${name} (Cubora)`, type: 'custom', created: now, lastUsed: now, icon: 'Grass', lastVersionId: version, gameDir: folder, javaArgs: `-Xmx${memory(mods)}G` });
  return { mods, missing: note?.missing || [], left };
}

async function remove({ id, folder, minecraft }) {
  await setProfile(minecraft, `cubora-${id}`, null);
  await fs.promises.rm(folder, { recursive: true, force: true });
}

module.exports = { install, memory, remove, setProfile };
