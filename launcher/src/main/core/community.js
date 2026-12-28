'use strict';

/**
 * Worlds that players sent in for everyone: community/worlds/<id>.zip in the repository, published on the website with a
 * list. In each zip is a world.json that says what it is. The launcher downloads them, checks them against the list and
 * brings them in like a world of one's own; it also makes such a file from a world, ready to send in.
 */

const fs = require('node:fs');
const path = require('node:path');
const { pipeline } = require('node:stream/promises');
const yauzl = require('yauzl');
const yazl = require('yazl');
const nbt = require('./nbt');
const sources = require('./sources');
const { UserError, download, getJson } = require('./net');

const ABOUT = 'world.json';
const ID = /^[a-z0-9]+(?:-[a-z0-9]+)*$/;
const VERSION = /^\d+(?:\.\d+)+$/;
const MAX_FILE = 25 * 1024 * 1024; // what GitHub's website takes
const MAX_UNPACKED = 300 * 1024 * 1024;

/** What people make, and how such a world is set when it comes in. Maps to look at or to jump through stay as they are. */
const KEEP = { monsters: 'off', explosions: 'off', 'mob-damage': 'off', 'spawn-protection': '128' };
const TYPES = [
  { id: 'parkour', name: 'Parkour', rules: { ...KEEP, 'always-day': 'on' } },
  { id: 'building', name: 'Something built', rules: { ...KEEP, 'always-day': 'on' } },
  { id: 'adventure', name: 'Adventure', rules: { explosions: 'off', 'mob-damage': 'off', 'spawn-protection': '128' } },
  { id: 'survival', name: 'Survival', rules: {} },
];

/** Only what a map is made of: no data packs, no players, nothing that runs or says who played. */
const PART = /^(?:(?:DIM-1|DIM1|dimensions\/minecraft\/(?:overworld|the_nether|the_end))\/)?(?:region|entities|poi)\/r\.-?\d+\.-?\d+\.mca$/;
const fits = (name) => name === ABOUT || name === 'level.dat' || PART.test(name);

const line = (value, most) => String(value ?? '').replace(/[\u0000-\u001f\u007f§<>]/g, ' ').replace(/\s+/g, ' ').trim().slice(0, most);
const toId = (name) => line(name, 40).normalize('NFKD').toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '').slice(0, 40);

/** What a world.json says, cleaned. Throws with a sentence for whoever made it. */
function about(value) {
  const spawn = Array.isArray(value?.spawn) && value.spawn.length === 3 && value.spawn.every((one) => Number.isInteger(one) && Math.abs(one) < 30_000_000) ? value.spawn : null;
  const out = { name: line(value?.name, 32), by: line(value?.by, 32), text: line(value?.text, 120), type: String(value?.type || ''), minecraft: String(value?.minecraft || ''), spawn };
  if (!out.name || !toId(out.name)) throw new UserError('Give the world a name with at least one letter from A to Z.');
  if (!out.by) throw new UserError('Say who made it, so that people know whom to thank.');
  if (!out.text) throw new UserError('Describe the world in a sentence.');
  if (!TYPES.some((one) => one.id === out.type)) throw new UserError('Choose what kind of world it is.');
  if (!VERSION.test(out.minecraft)) throw new UserError('It is not known which Minecraft this world is from. Open it once in Minecraft and save it.');
  return out;
}

/** The place where players arrive, from a level.dat, or null. */
function spawnOf(folder) {
  try {
    const { Data } = nbt.read(fs.readFileSync(path.join(folder, 'level.dat')));
    const found = Data.spawn?.pos || [Data.SpawnX, Data.SpawnY, Data.SpawnZ];
    return found.length === 3 && found.every(Number.isInteger) ? found : null;
  } catch {
    return null;
  }
}

/** What to do with a world once it is in: { spawn, rules }. Also for a world of one's own, which only has a spawn. */
function wishes(folder) {
  let told = null;
  try {
    told = about(JSON.parse(fs.readFileSync(path.join(folder, ABOUT), 'utf8')));
  } catch { /* an ordinary world */ }
  return { spawn: told?.spawn || spawnOf(folder), rules: told ? TYPES.find((one) => one.id === told.type).rules : {} };
}

/**
 * Makes the file to send in. `level` is the folder with level.dat, `parts` are [folder, where it goes] for each part of
 * the map. Returns { file, id, size }.
 */
async function pack({ level, parts, told, target }) {
  const said = about({ ...told, spawn: told.spawn || spawnOf(level) });
  const id = toId(said.name);
  const zip = new yazl.ZipFile();
  const file = path.join(target, `${id}.zip`);
  let land = false;
  zip.addBuffer(Buffer.from(JSON.stringify(said, null, 2)), ABOUT);
  // Whoever played it alone is in the level.dat, with everything they carried.
  zip.addBuffer(nbt.without(await fs.promises.readFile(path.join(level, 'level.dat')), ['Player', 'singleplayer_uuid']), 'level.dat');
  for (const [folder, to] of parts) {
    for (const kind of ['region', 'entities', 'poi']) {
      for (const name of await fs.promises.readdir(path.join(folder, kind)).catch(() => [])) {
        const at = `${to}${kind}/${name}`;
        const from = path.join(folder, kind, name);
        if (!PART.test(at) || !(await fs.promises.stat(from)).size) continue;
        land ||= kind === 'region';
        zip.addFile(from, at);
      }
    }
  }
  if (!land) throw new UserError('This world has no land in it yet. Play it once, then send it in.');
  zip.end();
  await fs.promises.mkdir(target, { recursive: true });
  await pipeline(zip.outputStream, fs.createWriteStream(file));
  return { file, id, name: path.basename(file), size: (await fs.promises.stat(file)).size, small: (await fs.promises.stat(file)).size <= MAX_FILE };
}

/** Looks through a file somebody sent in, without unpacking it, and returns what its world.json says. Throws with what is wrong. */
async function inspect(file) {
  if ((await fs.promises.stat(file)).size > MAX_FILE) throw new UserError('It is larger than 25 MB.');
  const zip = await yauzl.openPromise(file, { lazyEntries: true, autoClose: false }).catch(() => { throw new UserError('It is not a zip file.'); });
  try {
    const small = {};
    const seen = new Set();
    let unpacked = 0;
    for await (const entry of zip.eachEntry()) {
      const name = entry.fileName;
      if (name.endsWith('/')) continue;
      if (!fits(name)) throw new UserError(`${name} does not belong in it. Only the map goes in: world.json, level.dat and the folders region, entities and poi.`);
      if (seen.has(name)) throw new UserError(`${name} is in it twice.`);
      seen.add(name);
      unpacked += entry.uncompressedSize;
      if (unpacked > MAX_UNPACKED) throw new UserError('It is larger than 300 MB when unpacked.');
      if (name.endsWith('.mca')) continue;
      if (entry.uncompressedSize > 1024 * 1024) throw new UserError(`${name} is too large.`);
      const parts = [];
      for await (const part of await zip.openReadStreamPromise(entry)) parts.push(part);
      small[name] = Buffer.concat(parts);
    }
    if (!small[ABOUT]) throw new UserError('It has no world.json.');
    if (!small['level.dat'] || ![...seen].some((name) => /(?:^|overworld\/)region\//.test(name))) throw new UserError('It has no level.dat, or no land.');
    let level;
    try {
      level = nbt.read(small['level.dat']);
    } catch {
      throw new UserError('Its level.dat can not be read.');
    }
    if (level.Data?.Player) throw new UserError('A player is still in its level.dat. Make the file with the launcher, which leaves them out.');
    let told;
    try {
      told = JSON.parse(small[ABOUT].toString('utf8'));
    } catch {
      throw new UserError('Its world.json can not be read.');
    }
    return about(told);
  } finally {
    zip.close();
  }
}

/** The list on the website. What does not look right in it is left out. */
async function list() {
  const { worlds } = await getJson(`${sources.communityWorlds}list.json`);
  return (Array.isArray(worlds) ? worlds : []).flatMap((one) => {
    try {
      if (!ID.test(one.id) || !/^[0-9a-f]{64}$/.test(one.sha256) || !(one.size > 0 && one.size <= MAX_FILE)) return [];
      return [{ id: one.id, sha256: one.sha256, size: one.size, ...about(one) }];
    } catch {
      return [];
    }
  });
}

/** Downloads one of them into `folder`, and looks whether it is only a map. */
async function fetch(one, folder, options = {}) {
  const file = await download(`${sources.communityWorlds}${one.id}.zip`, path.join(folder, `${one.id}.zip`), { ...options, sha256: one.sha256, size: one.size });
  await inspect(file);
  return file;
}

module.exports = { ABOUT, ID, MAX_FILE, MAX_UNPACKED, TYPES, about, fetch, fits, inspect, list, pack, spawnOf, toId, wishes };
