'use strict';

const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');

/** What the launcher remembers about one server. */
const DEFAULTS = {
  id: null,
  name: 'Minecraft server', // only used in the launcher
  root: null, // the folder the user chose; holds server/ and backups/
  from: null, // the folder an existing server is being copied from
  installed: false,
  loader: null, // fabric, neoforge or forge on a server for mods; null: Paper with Cubora
  paper: null, // { version, build, jar, javaMinimum, flags }; with mods { loader, version, build, launch, javaMinimum, flags }
  plugin: null, // { version, sha256 }
  pack: null, // the modpack on it: { version, name, number, mods: file names }
  botPlace: null, // { guild, channel, name } where the bot of a server with mods writes, see game-bot.js
  chatCommands: true, // !home and the like on a server with mods, see chat-commands.js
  places: {}, // the homes and the spawn of those
  friendMods: null, // what was last written for friends: { mods, missing }, see mods-note.js
  javaPath: null,
  memoryMb: 0,
  restartAfterCrash: true,
  dailyBackup: true,
  sleepAfter: 0, // minutes without players until it sleeps; 0: never
  restartAt: '', // time of the daily restart, such as 04:30
  takesRequests: true, // people may ask the owner for access, see core/access.js
  webMap: false, // a map in the browser for anybody with the link, see core/web-map.js
  mapAdded: false, // the launcher put BlueMap there, so it switches it off too
  autoUpdate: false, // move to a newer Minecraft by itself at a start
  token: null, // encrypted by the operating system where it can
  bot: null, // { id, name }
  pendingCommands: [], // console lines for the next start
  pendingSettings: {}, // Cubora settings changed while the server was off
  pendingForBot: {}, // the same for parts of the bot, once there is one
  pendingWorlds: [], // { type, name } to make at the next start
  pendingGames: false, // the lobby still gets its minigame arenas
  pendingArenas: '', // only these of them; '' is all
  pendingImports: [], // { id, from } worlds the user brought, waiting for their place
  owner: null, // the Minecraft name of who set the server up
  pendingNoLobby: false, // one world that is not survival: players join straight into it
  pendingMainName: null, // the survival world gets this name once there are worlds
  pendingCloseMain: false, // set up without Survival: the first world is closed once the others are made
  pendingProfile: null,
  online: false, // friends can reach it over the internet, through playit
  tunnel: null, // { id, address } at playit; the address stays the same
  bedrockTunnel: null, // the same for phones and consoles
  bedrockStale: false, // the settings copied from playit.gg belong to a Bedrock address that is gone
  bedrockLooked: 0, // when a newer Geyser was last looked for
  pendingAntiCheat: null, // { on, files } the same for the anti-cheat plugin
  pendingBedrock: null, // { on, files } phones and consoles, switched while the server was on
  startMs: null, // how long it took until players could join, the last time
  features: null, // what Cubora last said about its modules
  worlds: null, // what Cubora last said about its worlds
  pendingInWorlds: [], // { id, set } switches and rules of single worlds, for once those are made
  deck: null, // the buttons on the phone, see deck.js; null: the ones it comes with
  shared: null, // { place, me, turn, nonce, changed } when friends run it in turns, see turns.js
};

const newId = () => crypto.randomBytes(6).toString('hex');

/** The launcher's own memory: one small JSON file, written in one step so a crash can't leave half of it. */
class Store {
  constructor(file) {
    this.file = file;
    this.data = { servers: [] };
    let read;
    try {
      read = JSON.parse(fs.readFileSync(file, 'utf8'));
      if (!read || typeof read !== 'object' || Array.isArray(read)) throw new Error('Not a settings file');
    } catch (error) {
      if (error.code !== 'ENOENT') {
        // Unreadable: keep it for a look, start fresh. The server folders are not touched.
        try { fs.renameSync(file, `${file}.broken`); } catch { /* nothing more to do */ }
      }
      return;
    }
    if (Array.isArray(read.servers)) this.data = read;
    else if (read.root) this.data.servers.push({ ...read, id: newId() }); // from before there could be several servers
    this.data.servers = this.data.servers.map((server) => ({ ...structuredClone(DEFAULTS), ...server }));
  }

  save() {
    fs.mkdirSync(path.dirname(this.file), { recursive: true });
    const temporary = `${this.file}.tmp`;
    fs.writeFileSync(temporary, JSON.stringify(this.data, null, 2), { mode: 0o600 });
    fs.renameSync(temporary, this.file);
  }

  records() {
    return this.data.servers.map((server) => new ServerRecord(this, server));
  }

  add(values) {
    const server = { ...structuredClone(DEFAULTS), ...values, id: newId() };
    this.data.servers.push(server);
    this.save();
    return new ServerRecord(this, server);
  }

  remove(id) {
    this.data.servers = this.data.servers.filter((server) => server.id !== id);
    this.save();
  }

  /** Servers the user took off the list. All that is known about them stays, for when they come back. */
  hidden() {
    return this.data.hidden || [];
  }

  hide(id) {
    const server = this.data.servers.find((one) => one.id === id);
    if (server) this.data.hidden = [...this.hidden().filter((one) => one.id !== id), server];
    this.remove(id);
  }

  dropHidden(id) {
    this.data.hidden = this.hidden().filter((one) => one.id !== id);
    this.save();
  }

  unhide(id) {
    const server = { ...structuredClone(DEFAULTS), ...this.hidden().find((one) => one.id === id) };
    this.data.servers.push(server);
    this.dropHidden(id);
    return new ServerRecord(this, server);
  }
}

/** The part of the store that belongs to one server. */
class ServerRecord {
  constructor(store, data) {
    this.store = store;
    this.data = data;
  }

  set(values) {
    Object.assign(this.data, values);
    this.store.save();
  }

  get serverDir() {
    return path.join(this.data.root, 'server');
  }

  get backupDir() {
    return path.join(this.data.root, 'backups');
  }
}

module.exports = { Store, DEFAULTS };
