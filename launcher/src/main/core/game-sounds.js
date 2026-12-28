'use strict';

/**
 * The game's own sounds, so that whoever records one can hear and see what to copy. They come from Mojang, as the game
 * itself fetches them, one at a time when asked for, and are kept in the launcher's folder. Nothing of them is part of
 * the launcher.
 */

const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const sounds = require('./sounds');
const { UserError, getJson, request } = require('./net');
const sources = require('./sources');

const HASH = /^[0-9a-f]{40}$/;
const MAX = 5 * 1024 * 1024;

const problem = () => new UserError('Mojang answered with something else than expected. Try again later.');

async function file(hash, get) {
  if (!HASH.test(hash)) throw problem();
  const response = await get(`${sources.mojangFiles}/${hash.slice(0, 2)}/${hash}`, { signal: AbortSignal.timeout(20_000) });
  if (!response.ok) throw new UserError(`The original sound could not be fetched (${response.status}).`);
  const data = Buffer.from(await response.arrayBuffer());
  if (data.length > MAX || crypto.createHash('sha1').update(data).digest('hex') !== hash) throw problem();
  return data;
}

class GameSounds {
  constructor({ folder, get = request, json = getJson }) {
    Object.assign(this, { folder, get, json, index: null });
  }

  /** Which file each sound of the list is: { pig: '<sha1>', ... }. Looked up once. */
  async files() {
    const kept = path.join(this.folder, 'files.json');
    try {
      const known = JSON.parse(await fs.promises.readFile(kept, 'utf8'));
      if (sounds.list.every((group) => group.sounds.every((one) => HASH.test(known[one.id])))) return known;
    } catch { /* the first time */ }
    const versions = await this.json(sources.mojangVersions);
    const version = await this.json(versions.versions.find((one) => one.id === versions.latest.release).url);
    const { objects } = await this.json(version.assetIndex.url);
    const events = JSON.parse(await file(objects['minecraft/sounds.json'].hash, this.get));
    const nameOf = (event, deep = 0) => {
      const [first] = events[event]?.sounds || [];
      if (typeof first !== 'object') return first;
      return first.type === 'event' && deep < 5 ? nameOf(first.name.replace(/^minecraft:/, ''), deep + 1) : first.name;
    };
    const out = {};
    for (const one of sounds.list.flatMap((group) => group.sounds)) {
      const hash = one.events.map((event) => objects[`minecraft/sounds/${String(nameOf(event)).replace(/^minecraft:/, '')}.ogg`]?.hash).find(Boolean);
      if (hash) out[one.id] = hash;
    }
    await fs.promises.mkdir(this.folder, { recursive: true });
    await fs.promises.writeFile(kept, JSON.stringify(out));
    return out;
  }

  /** The bytes of an ogg file. */
  async read(id) {
    sounds.find(id);
    this.index ||= this.files().catch((error) => { this.index = null; throw error; });
    const hash = (await this.index)[id];
    if (!hash) throw new UserError('Minecraft has no file for this sound.');
    const kept = path.join(this.folder, `${hash}.ogg`);
    try {
      return await fs.promises.readFile(kept);
    } catch { /* not here yet */ }
    const data = await file(hash, this.get);
    await fs.promises.writeFile(kept, data);
    return data;
  }
}

module.exports = { GameSounds };
