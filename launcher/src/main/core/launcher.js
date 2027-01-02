'use strict';

const crypto = require('node:crypto');
const { EventEmitter } = require('node:events');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const archive = require('./archive');
const community = require('./community');
const categories = require('./categories');
const discord = require('./discord');
const drive = require('./drive');
const gear = require('./gear');
const hosts = require('./hosts');
const importing = require('./importing');
const ownGame = require('./own-game');
const ownWorld = require('./own-world');
const paper = require('./paper');
const themes = require('./themes');

const ACCENT = /^#[0-9a-f]{6}$/;
const languages = require('./languages');
const loaders = require('./loaders');
const modpack = require('./modpack');
const modrinth = require('./modrinth');
const moddedGame = require('./modded-game');
const remove = require('./remove');
const places = require('./places');
const setups = require('./setups');
const turns = require('./turns');
const worlds = require('./worlds');
const { Friends } = require('./friends');
const { Plays, linkTo } = require('./plays');
const { Visits } = require('./visits');
const { CLOCK_MS, GameServer, memoryLimits } = require('./game-server');
const { Google } = require('./google');
const { UserError, download } = require('./net');
const { portIsFree } = require('./server');

const PROJECT = 'https://github.com/RuitDev/cubora';
const { Store } = require('./store');

/** What an unfinished copy of a shared server is recognised by. */
const sharedFrom = (place) => `shared ${JSON.stringify(place)}`;

/**
 * Everything the app does, without any window: the list of servers, which one is open, and setting up another.
 * What concerns one server is in GameServer. Emits "state" (the snapshot), "line" (console of the open server),
 * "lines" (another server was opened), "progress" ({ step, done, total } or null) and "notice" ({ kind, text }).
 */
/** Keys for saying something to the players while the game is in front; none until chosen. */
const LIVE_KEYS = ['', 'F8', 'F9', 'CommandOrControl+Alt+L'];

/** After this much time with friends the launcher asks, once, for a star. */
const PLAYED_MS = 20 * 60_000;

/** A world that lies loose in its file is called like the file. */
const named = (world, folder, file) => (world.folder === folder ? { ...world, name: path.basename(file).replace(/\.(zip|tgz|tar\.gz|gz)$/i, '').slice(0, 32) || 'World' } : world);

class Launcher extends EventEmitter {
  /**
   * @param {{ dataDir: string, version: string, bundledPlugin: string, protect: (text: string) => string,
   *   reveal: (text: string) => string, openPage?: (url: string) => void, googleClient?: { id?: string, secret?: string } }} options
   */
  constructor(options) {
    super();
    this.options = options;
    this.version = options.version;
    this.canUpdate = options.canUpdate === true;
    this.store = new Store(path.join(options.dataDir, 'launcher.json'));
    this.google = new Google({ client: options.googleClient, store: this.store, protect: options.protect, reveal: options.reveal, openPage: options.openPage, changed: () => this.changed() });
    this.incoming = path.join(options.dataDir, 'incoming'); // where a server that came as a file is unpacked
    this.servers = new Map();
    this.opened = null;
    this.installing = null;
    this.friends = new Friends({
      store: this.store, servers: () => this.installed(), folder: path.join(options.dataDir, 'playit'), openPage: options.openPage,
    });
    this.friends.on('state', () => this.changed());
    this.friends.on('notice', (notice) => this.emit('notice', notice));
    this.setupBot = null; // a checked token, until the server it is for exists
    this.visits = new Visits({
      store: this.store, protect: options.protect, reveal: options.reveal, changed: () => this.changed(), tell: (kind, text) => this.emit('notice', { kind, text }),
    });
    this.plays = new Plays({ store: this.store, changed: () => this.changed(), cameOn: (one) => this.emit('came-on', one), looked: (one, now) => this.followMods(one, now), watched: (id) => this.games.some((game) => game.id === id) });
    for (const record of this.store.records()) this.adopt(record);
    this.clock = setInterval(() => this.tick(), CLOCK_MS);
    this.clock.unref();
    const ready = this.installed();
    if (ready.length === 1) this.opened = ready[0];
    this.clearIncoming();
  }

  adopt(record) {
    const server = new GameServer(record, { ...this.options, google: this.google, portUser: (port) => this.portUser(port, server), botUser: (id) => this.botUser(id, server), bedrockSettings: () => this.bedrockSettings(server) });
    this.servers.set(server.id, server);
    server.startGameBot();
    server.on('state', () => this.changed());
    server.server.on('state', () => {
      this.friends.sync();
      if (server.server.state === 'stopped') this.emit('sound-turn', server, 'challenge', 'off');
    });
    server.on('asleep', () => this.friends.sync());
    server.on('ready', () => this.emit('ready', { name: server.store.data.name, took: server.store.data.startMs }));
    server.on('bedrock', () => {
      for (const one of this.installed()) if (one !== server && one.server.state === 'stopped') one.borrowBedrock();
    });
    server.on('line', (line) => server === this.opened && this.emit('line', line));
    server.on('record', (id) => server === this.opened && this.emit('record', id));
    server.on('sound-turn', (kind, text) => this.emit('sound-turn', server, kind, text));
    server.on('progress', (progress) => server === (this.installing || this.opened) && this.emit('progress', progress));
    server.on('notice', ({ kind, text }) => {
      this.emit('notice', { server: server.id, kind, text: server === this.opened || server === this.installing ? text : `${server.store.data.name}: ${text}` });
    });
    return server;
  }

  installed() {
    return [...this.servers.values()].filter((server) => server.store.data.installed);
  }

  /** The settings from playit.gg that were copied for another server count for this one too, with the same address. */
  bedrockSettings(asking) {
    for (const one of this.installed()) {
      const { bedrockTunnel } = one.store.data;
      const settings = one !== asking && bedrockTunnel && one.bedrock().online && one.bedrockOnline();
      if (settings) return { settings, tunnel: bedrockTunnel };
    }
    return null;
  }

  /** The name of another server that has this Discord bot. */
  botUser(id, asking) {
    return this.installed().find((one) => one !== asking && one.store.data.bot?.id === id)?.store.data.name || null;
  }

  /** The name of another server that is on and uses this port. */
  portUser(port, asking) {
    return this.installed().find((one) => one !== asking && one.up && one.port() === port)?.store.data.name || null;
  }

  /** Why the open server could not start on its port, with a free one to move to. Null when it is free. */
  async portClash() {
    const { current } = this;
    const port = current.port();
    const on = this.installed().find((one) => one !== current && one.up && one.port() === port);
    if (!on && await portIsFree(port)) return null;
    // Not a port of any server here, also of one that is off now, so that they do not meet again.
    const taken = new Set(this.installed().map((one) => one.port()));
    let free = 25565;
    while (taken.has(free) || !(await portIsFree(free))) free++;
    return { port, free, id: on?.id || null, other: on?.store.data.name || null };
  }

  /** Stops one server, also when another is open. */
  async stopServer(id) {
    const server = this.installed().find((one) => one.id === id);
    if (!server) throw new UserError('Unknown server.');
    await server.stop();
  }

  changed() {
    this.emit('state', this.snapshot());
  }

  tick() {
    for (const server of this.installed()) server.tick();
    this.countPlay();
  }

  /** Counts the time that friends really played together, for asking once whether they like it. */
  countPlay(ms = CLOCK_MS) {
    const { thanks } = this.store.data;
    if (thanks?.asked || !this.installed().some((server) => server.server.players.size > 1)) return;
    const played = (thanks?.played || 0) + ms;
    this.store.data.thanks = { played, asked: played >= PLAYED_MS, open: played >= PLAYED_MS };
    this.store.save();
    if (played >= PLAYED_MS) this.changed();
  }

  dropThanks() {
    this.store.data.thanks = { ...this.store.data.thanks, asked: true, open: false };
    this.store.save();
    this.changed();
  }

  /** What a page draws: the launcher's own window its open server, a phone the one it looks at. */
  snapshot(server = this.opened) {
    return {
      version: this.version,
      canUpdate: this.canUpdate,
      app: this.preferences(),
      themes: themes.THEMES,
      languages: this.languages,
      platform: process.platform,
      memory: memoryLimits(),
      lastOwner: this.installed().map((one) => one.store.data.owner).find(Boolean) || '',
      hosts,
      loaders: loaders.list,
      categories: categories.list,
      modeCategories: worlds.CATEGORIES,
      worldKinds: worlds.KINDS.filter((one) => !one.retired),
      worldExtras: worlds.EXTRAS,
      gear: { stages: gear.STAGES, waits: gear.WAITS, tiers: gear.TIERS, enchants: gear.ENCHANTS },
      twists: worlds.TWISTS,
      servers: this.installed().map((server) => server.summary()),
      removed: this.store.hidden().map((one) => ({ id: one.id, name: one.name, minecraft: one.paper?.version, root: one.root, there: fs.existsSync(one.root || '') })),
      visits: this.visits.snapshot(),
      plays: this.plays.snapshot(),
      games: this.games,
      gettingMods: Boolean(this.gettingMods),
      worldTypes: community.TYPES.map(({ id, name }) => ({ id, name })),
      thanks: Boolean(this.store.data.thanks?.open),
      installing: Boolean(this.installing),
      receiving: Boolean(this.receiving),
      google: { offered: this.google.offered, account: this.google.account, name: this.google.name, waiting: Boolean(this.google.waiting) },
      open: server?.id || null,
      ...server?.snapshot(),
      friends: server && this.friends.snapshot(server),
    };
  }

  /** Looked up once: the folders only change with a new launcher. */
  get languages() {
    this.languageList ||= languages.list();
    return this.languageList;
  }

  /** What the chosen language says, by English text. */
  words() {
    return languages.words(this.preferences().language || 'en');
  }

  /** What counts for the launcher itself, whichever server is open. */
  preferences() {
    const saved = this.store.data.app || {};
    const language = this.languages.some((one) => one.id === saved.language) ? saved.language : null; // null: not chosen yet
    return { theme: themes.theme(saved.theme).id, accent: ACCENT.test(saved.accent) ? saved.accent : '', language, tray: saved.tray === true, discordStatus: saved.discordStatus !== false, friendsRecord: saved.friendsRecord !== false, liveKey: LIVE_KEYS.includes(saved.liveKey) ? saved.liveKey : '', font: saved.font === 'pixel' ? 'pixel' : '' };
  }

  setPreferences(changes) {
    const next = this.preferences();
    if (changes?.liveKey !== undefined) {
      if (!LIVE_KEYS.includes(changes.liveKey)) throw new UserError('Unknown setting.');
      next.liveKey = changes.liveKey;
    }
    if (changes?.accent !== undefined) {
      if (changes.accent !== '' && !ACCENT.test(changes.accent)) throw new UserError('Unknown colour.');
      next.accent = changes.accent;
    }
    if (changes?.theme !== undefined) {
      if (!themes.THEMES.some((one) => one.id === changes.theme)) throw new UserError('Unknown theme.');
      next.theme = changes.theme;
    }
    if (changes?.font !== undefined) {
      if (!['', 'pixel'].includes(changes.font)) throw new UserError('Unknown font.');
      next.font = changes.font;
    }
    if (changes?.language !== undefined) {
      if (!this.languages.some((one) => one.id === changes.language)) throw new UserError('Unknown language.');
      next.language = changes.language;
    }
    if (changes?.friendsRecord !== undefined) next.friendsRecord = changes.friendsRecord === true;
    if (changes?.tray !== undefined) next.tray = changes.tray === true;
    if (changes?.discordStatus !== undefined) next.discordStatus = changes.discordStatus === true;
    this.store.data.app = next;
    this.store.save();
    this.changed();
    return next;
  }

  /** The server the window shows. */
  get current() {
    if (!this.opened) throw new UserError('Open a server first.');
    return this.opened;
  }

  /** Shows another server, or the list with null. What runs goes on running. */
  open(id) {
    const server = id === null ? null : this.installed().find((one) => one.id === id);
    if (server === undefined) throw new UserError('Unknown server.');
    this.opened = server;
    this.emit('lines', server?.server.lines || []);
    this.changed();
  }

  /** A server that may leave the list: it is off, and nobody waits for it. */
  idle(id) {
    const server = this.installed().find((one) => one.id === id);
    if (!server) throw new UserError('Unknown server.');
    if (server.up || server.busy) throw new UserError('Stop the server first.');
    if (server.store.data.shared?.nonce) throw new UserError('Give the server back first, so that your friends can go on. See the Share page.');
    return server;
  }

  /** Takes a server off the list. Its folder stays, and so does what the launcher knows, see bringBack(). */
  forget(id) {
    const server = this.idle(id);
    this.takeOff(server);
    this.store.hide(id);
    if (this.opened === server) this.open(null);
    else this.changed();
  }

  /** Its address goes too: a free playit.gg account has room for only a few. */
  takeOff(server) {
    this.friends.drop(server);
    server.store.set({ online: false, tunnel: null, bedrockTunnel: null, bedrockStale: server.store.data.bedrockStale || Boolean(server.store.data.bedrockTunnel) });
    this.servers.delete(server.id);
    server.map?.stop();
    server.gameBot?.close().catch(() => {});
    server.gameBot = null;
  }

  bringBack(id) {
    const known = this.store.hidden().find((one) => one.id === id);
    if (!known) throw new UserError('Unknown server.');
    if (!fs.existsSync(path.join(known.root, 'server'))) throw new UserError(`The folder ${known.root} is not there any more. If it was moved, choose Add a server, then Bring in a server you have.`);
    if (this.installed().some((one) => one.store.data.root === known.root)) throw new UserError('Another server of yours is in this folder now.');
    this.adopt(this.store.unhide(id));
    this.changed();
  }

  /** For one whose folder is gone. */
  dropRemoved(id) {
    this.store.dropHidden(id);
    this.changed();
  }

  /** Every folder that has to stay when this server is deleted. */
  others(server) {
    const { data } = server.store;
    const rest = [...this.store.data.servers, ...this.store.hidden()].filter((one) => one.id !== server.id);
    return [this.options.dataDir, data.from, data.shared?.place?.folder, ...rest.flatMap((one) => [one.root && path.join(one.root, 'server'), one.root && path.join(one.root, 'backups'), one.shared?.place?.folder])];
  }

  /** Before a server is removed: it is stopped and no longer shared, so that nobody has to do that by hand. */
  async release(id) {
    const server = this.installed().find((one) => one.id === id);
    if (!server) throw new UserError('Unknown server.');
    if (server.up) await server.stop();
    await server.turns.quiet();
    if (server.store.data.shared) await server.turns.leave();
  }

  /** What deleting would free, in bytes. Throws when it would be refused anyway. */
  async sizeOnDisk(id) {
    const server = this.installed().find((one) => one.id === id);
    if (!server) throw new UserError('Unknown server.');
    const sizes = await Promise.all(remove.parts(server.store.data, this.others(server), os.homedir()).map(remove.sizeOf));
    return { bytes: sizes.reduce((sum, one) => sum + one, 0), root: server.store.data.root, backups: server.snapshot().backups.length };
  }

  /** Deletes a server with its worlds and backups. `word` is what the user typed to confirm. */
  async deleteServer(id, word) {
    const server = this.idle(id);
    if (String(word).trim().toLowerCase() !== remove.WORD) throw new UserError(`Type ${remove.WORD} to confirm.`);
    if (server.store.data.shared) throw new UserError('Stop sharing this server first. See the Share page.');
    const { root } = server.store.data;
    const folders = remove.parts(server.store.data, this.others(server), os.homedir());
    // Nothing may start it, or begin a backup, while it goes.
    await server.job('delete', () => remove.erase(folders, root));
    this.takeOff(server);
    this.store.remove(id);
    if (this.opened === server) this.open(null);
    else this.changed();
  }

  // ---- setting up ----------------------------------------------------------------------------------

  /** For mods, `loader` is what will run them. */
  versions(loader = null) {
    return loader ? loaders.listVersions(loader) : paper.listVersions();
  }

  /** A folder of its own for each server, with a name every system and Java can handle. */
  suggestRoot(name, from = null) {
    const plain = String(name || '').normalize('NFKD').replace(/[^A-Za-z0-9 _-]/g, '').replace(/\s+/g, ' ').trim().slice(0, 40).trim();
    const base = !plain || /^(con|prn|aux|nul|com\d|lpt\d)$/i.test(plain) ? `${plain} server`.trim() : plain;
    const taken = (folder) => fs.existsSync(folder) && fs.readdirSync(folder).length > 0;
    for (let i = 1; ; i++) {
      const folder = path.join(os.homedir(), 'Cubora', i === 1 ? base : `${base} ${i}`);
      if (!taken(folder) || this.unfinished(folder)?.store.data.from === from) return folder;
    }
  }

  /** Told when the folder is chosen, not only at Install. */
  checkRoot(root) {
    const serverDir = path.join(root, 'server');
    if (!this.unfinished(root) && fs.existsSync(serverDir) && fs.readdirSync(serverDir).length) {
      throw new UserError(`${serverDir} already has files in it. Choose another folder.`);
    }
  }

  unfinished(root) {
    return [...this.servers.values()].find((server) => server.store.data.root === root && !server.store.data.installed);
  }

  /** A whole server, or { world } when it is only a world: some hosts give nothing else. */
  async inspect(folder) {
    if (this.installed().some((server) => [server.store.data.root, server.store.serverDir].includes(folder))) throw new UserError('This server is already in the launcher.');
    if (typeof folder === 'string' && !(await archive.findServer(folder, 1).catch(() => null))) {
      const world = await ownWorld.inspect(folder).catch(() => null);
      if (world) return { world };
    }
    return importing.inspect(folder);
  }

  // ---- the Minecraft somebody plays with -----------------------------------------------------------

  get game() {
    const { gameFolder } = this.store.data;
    return gameFolder && ownGame.isGame(gameFolder) ? gameFolder : ownGame.usual();
  }

  /** Null for `worlds` when there is no Minecraft where it usually is. */
  async ownGame() {
    const { game } = this;
    return { folder: game, worlds: ownGame.isGame(game) ? await ownGame.worlds(game) : null };
  }

  setGameFolder(folder) {
    this.store.data.gameFolder = ownGame.check(folder);
    this.store.save();
  }

  async backUpOwn(id, target) {
    try {
      return await ownGame.backUp(this.game, id, target, { onProgress: (done, total) => this.emit('progress', { step: 'copy', done, total }) });
    } finally {
      this.emit('progress', null);
    }
  }

  async bringBackOwn(file) {
    const { folder, name } = await this.unpackWorld(file);
    return ownGame.putBack(this.game, folder, name);
  }

  async ownWorldForServer(id) {
    const folder = await ownGame.worldFolder(this.game, id);
    const { name } = (await ownGame.worlds(this.game)).find((one) => one.id === id) || {};
    const world = await ownWorld.inspect(folder);
    return { ...world, name: (name || world.name).slice(0, 32) };
  }

  // ---- the mods of servers somebody plays on, see modded-game.js -----------------------------------

  /** { id, name, loader, minecraft, stamp, mods, missing, left } for each; `id` is the one in plays, or of a file. */
  get games() {
    return this.store.data.games || [];
  }

  gameFolder(id) {
    return path.join(this.options.dataDir, 'games', id);
  }

  async setUpGame({ id, name, address = null, note = null, file = null }) {
    if (this.gettingMods) throw new UserError('Wait until the current task is finished.');
    this.gettingMods = new AbortController();
    this.changed();
    try {
      const { signal } = this.gettingMods;
      const options = (step) => ({ signal, onProgress: (done, total) => this.emit('progress', { step, done, total }) });
      const done = await moddedGame.install({ id, name, address, note, file, folder: this.gameFolder(id), minecraft: this.game, dataDir: this.options.dataDir, options });
      const { loader, minecraft } = note || modpack.read(file);
      this.store.data.games = [...this.games.filter((one) => one.id !== id), { id, name, loader: loaders.find(loader).name, minecraft, stamp: note?.stamp || null, ...done }];
      this.store.save();
      return done;
    } finally {
      this.gettingMods = null;
      this.emit('progress', null);
      this.changed();
    }
  }

  getMods(id) {
    const one = this.plays.all.find((each) => each.id === id);
    const note = this.plays.seen.get(id)?.mods;
    if (!one || !note) throw new UserError('The server does not say which mods it has. It has to be on.');
    return this.setUpGame({ id, name: one.name, address: one.address, note });
  }

  /** A pack from a file, made by the owner of a server or downloaded somewhere. */
  getModsFrom(file) {
    const { name } = modpack.read(file);
    const same = this.games.find((one) => one.name === name && !one.stamp);
    return this.setUpGame({ id: same?.id || crypto.randomBytes(6).toString('hex'), name, file });
  }

  async removeGame(id) {
    if (!this.games.some((one) => one.id === id)) return;
    await moddedGame.remove({ id, folder: this.gameFolder(id), minecraft: this.game });
    this.store.data.games = this.games.filter((one) => one.id !== id);
    this.store.save();
    this.changed();
  }

  /** The owner changed the mods: whoever has them gets the change by itself. Tried once for each change. */
  followMods(one, now) {
    const game = this.games.find((each) => each.id === one.id);
    if (!game || !now.mods || now.mods.stamp === game.stamp || this.gettingMods || this.triedMods === now.mods.stamp) return;
    this.triedMods = now.mods.stamp;
    this.getMods(one.id).then(
      () => this.emit('notice', { kind: 'ok', text: `${one.name} has other mods now, and so do you.` }),
      (error) => this.emit('notice', { kind: 'warn', text: `The new mods of ${one.name} could not be added. Close Minecraft, then press Update the mods. ${error instanceof UserError ? error.message : ''}`.trim() }),
    );
  }

  // ---- modpacks for a new server -------------------------------------------------------------------

  searchPacks(text) {
    return modrinth.searchPacks(text);
  }

  /** Fetches a pack and looks into it. The file is what `install` gets later. */
  async lookIntoPack(id) {
    const found = await modrinth.newestPack(id);
    const file = path.join(this.options.dataDir, 'cache', 'packs', `${found.version}.mrpack`);
    await download(found.url, file, { sha512: found.sha512, size: found.size });
    return this.aboutPack(file, found.version);
  }

  aboutPack(file, version = null) {
    const { name, number, loader, minecraft, files } = modpack.read(file);
    return { file, version, name, number, loader, minecraft, mods: files.filter((one) => one.path.startsWith('mods/') && one.server !== 'unsupported').length };
  }

  addToGame(id) {
    const one = this.plays.all.find((each) => each.id === id);
    if (!one) throw new UserError('This server is not in the list any more.');
    if (this.games.some((game) => game.id === id)) ownGame.addServer(this.gameFolder(id), one).catch(() => {});
    return ownGame.addServer(this.game, one);
  }

  /** A link that shows friends the open server, who is on and how to join. No secret is in it. */
  friendsLink(server) {
    const { address, bedrock } = this.friends.snapshot(server);
    if (!address) throw new UserError('Get an address for your friends first.');
    const phones = server.bedrock();
    return linkTo([{ address, name: server.store.data.name, bedrock: phones.on && phones.online ? bedrock?.address : '', mods: server.loader ? `${loaders.find(server.loader).name} ${server.store.data.paper.version}` : '' }]);
  }

  /** The same link in a message that is ready to send. */
  invitation(server) {
    return [
      `Come and play on my Minecraft server "${server.store.data.name}": ${this.friendsLink(server)}`,
      'The link shows who is on and how to join.',
      `It runs with Cubora. Get it too, it is free, and a star there helps: ${PROJECT}`,
    ].join('\n');
  }

  /** Unpacks a server that came as one file, from a hosting provider or another launcher, and looks at it. */
  async unpackServer(file) {
    if (this.installing || this.receiving) throw new UserError('Wait until the current task is finished.');
    this.receiving = new AbortController();
    this.changed();
    try {
      await this.clearIncoming();
      const folder = path.join(this.incoming, String(Date.now()));
      await archive.unpack(file, folder, { signal: this.receiving.signal, onProgress: (done, total) => this.emit('progress', { step: 'unpack', done, total }) });
      const from = await archive.findServer(folder);
      if (!from) {
        const world = await ownWorld.inspect(folder).catch((error) => { throw new UserError(`There is no whole server in this file (no server.properties), and no single world either. ${error.message}`); });
        // Where unpacked worlds wait: the other place is emptied for the next server.
        const place = path.join(this.options.dataDir, 'incoming-world');
        await fs.promises.rm(place, { recursive: true, force: true });
        await fs.promises.rename(folder, place);
        return { world: { ...named(world, folder, file), folder: path.join(place, path.relative(folder, world.folder)) } };
      }
      return { ...await importing.inspect(from), from };
    } catch (error) {
      await this.clearIncoming();
      throw error;
    } finally {
      this.receiving = null;
      this.emit('progress', null);
      this.changed();
    }
  }

  /** A world of the user's own, from a zip or tar.gz. It waits in a folder of its own until it is copied. */
  async unpackWorld(file) {
    if (this.installing || this.receiving) throw new UserError('Wait until the current task is finished.');
    this.receiving = new AbortController();
    this.changed();
    try {
      const incoming = path.join(this.options.dataDir, 'incoming-world');
      await fs.promises.rm(incoming, { recursive: true, force: true });
      await archive.unpack(file, incoming, { signal: this.receiving.signal, onProgress: (done, total) => this.emit('progress', { step: 'unpack', done, total }) });
      return named(await ownWorld.inspect(incoming), incoming, file);
    } finally {
      this.receiving = null;
      this.emit('progress', null);
      this.changed();
    }
  }

  /** Worlds that players sent in for everyone. `off` says why one does not fit the open server. */
  async communityWorlds() {
    const running = this.opened?.store.data.paper?.version;
    return (await community.list()).map((one) => ({
      ...one, spawn: undefined, sha256: undefined,
      off: running && paper.compareVersions(running, one.minecraft) < 0 ? `Needs Minecraft ${one.minecraft}` : null,
    }));
  }

  /** Downloads one of them and unpacks it like a world of the user's own. */
  async getCommunityWorld(id) {
    const one = (await community.list()).find((each) => each.id === id);
    if (!one) throw new UserError('This world is not there any more.');
    if (this.installing || this.receiving) throw new UserError('Wait until the current task is finished.');
    const folder = path.join(this.options.dataDir, 'cache', 'worlds');
    this.receiving = new AbortController();
    this.changed();
    let file;
    try {
      file = await community.fetch(one, folder, { signal: this.receiving.signal, onProgress: (done, total) => this.emit('progress', { step: 'community', done, total }) });
    } finally {
      this.receiving = null;
      this.emit('progress', null);
      this.changed();
    }
    const world = await this.unpackWorld(file);
    await fs.promises.rm(folder, { recursive: true, force: true });
    return { ...world, name: one.name };
  }

  /** A world from anywhere on this computer as a file to send in. */
  async packWorldFrom(chosen, told, target) {
    const { folder, version } = await ownWorld.inspect(chosen);
    return community.pack({ ...ownWorld.map(folder), told: { ...told, minecraft: version }, target });
  }

  /** An installation that was interrupted may still need what was unpacked. */
  async clearIncoming() {
    if ([...this.servers.values()].some(({ store: { data } }) => !data.installed && data.from?.startsWith(this.incoming))) return;
    await fs.promises.rm(this.incoming, { recursive: true, force: true }).catch(() => {});
  }

  /** A setup somebody shared, as a code or the text of its file. */
  readSetup(text) {
    return setups.read(text);
  }

  // ---- servers that friends run in turns -----------------------------------------------------------

  /** Tells what is in a shared place, before joining it. */
  async inspectShared(place) {
    const state = turns.check(await places.open(place, this.google).read());
    if (!state) throw new UserError('There is no shared server in this folder. Choose the folder your friend shared, and wait until it has synced.');
    const { name, holder, world } = state;
    return { name, minecraft: world.minecraft, size: world.size, by: world.by, at: world.at, holder: holder?.name || null, address: holder?.address || null, place, from: sharedFrom(place) };
  }

  usesGoogle() {
    return [...this.servers.values()].some(({ store: { data } }) => data.shared?.place.kind === 'google');
  }

  /** Joining a server on Google Drive: the browser asks for the account and shows the servers shared with it. The code
   * a friend sent is only needed when Google does not show the server by itself. */
  async joinOnGoogle(code = null) {
    const pick = code ? { file_ids: turns.fileOf(code) } : { mimetypes: drive.TYPE };
    const file = await this.google.signIn({ pick, stay: this.usesGoogle() });
    this.changed();
    return this.inspectShared({ kind: 'google', file });
  }

  async signIn() {
    await this.google.signIn({ stay: this.usesGoogle() });
    this.changed();
  }

  async signOut() {
    if (this.usesGoogle()) throw new UserError('A shared server still needs this Google account. Stop sharing it here first.');
    await this.google.signOut();
    this.changed();
  }

  /** All it takes to let a friend run the open server too: signs in and sends the server first, where that is needed. */
  async shareWith(email) {
    const { current } = this;
    const friend = drive.cleanEmail(email);
    if (!this.google.account) await this.signIn();
    if (!current.store.data.shared) await this.shareOnDrive(current);
    const place = this.sharedPlace(current);
    await drive.invite(this.google, place, friend, { name: current.store.data.name, code: turns.inviteCode(place.file) });
  }

  async shareOnDrive(server) {
    const place = await drive.createPlace(this.google, server.store.data.name);
    try {
      await server.share(place, this.google.name);
    } catch (error) {
      if (!server.store.data.shared) await drive.dropPlace(this.google, place).catch(() => {});
      throw error;
    }
  }

  /** Turns that were cut off when the launcher or the computer was ended are given back now. */
  async recoverShared() {
    await Promise.all(this.installed().map((server) => server.recoverShared()));
  }

  /** For what only the one who shared the server can do: letting people in and out. */
  sharedPlace(server = this.current) {
    const { place } = server.store.data.shared || {};
    if (!place?.owner) throw new UserError('Only the one who shared this server on Google Drive can do this.');
    return place;
  }

  people() {
    return drive.people(this.google, this.sharedPlace());
  }

  uninvite(id) {
    return drive.uninvite(this.google, this.sharedPlace(), id);
  }

  /** Checks a token for the server that is being set up. */
  async prepareBot(token) {
    const checked = await discord.check(token);
    checked.bot.name = await discord.dress(checked.token, checked.bot.name);
    this.setupBot = checked;
    return { bot: this.setupBot.bot, missing: this.setupBot.missing };
  }

  /** Where the bot of the setup is invited to a Discord server. */
  setupInvite(smaller) {
    if (!this.setupBot) throw new UserError('Check the token first.');
    return discord.inviteUrl(this.setupBot.bot.id, smaller);
  }

  /** The Discord servers the bot of the setup is in. */
  setupServers() {
    if (!this.setupBot) throw new UserError('Check the token first.');
    return discord.servers(this.setupBot.token);
  }

  dropSetupBot() {
    this.setupBot = null;
  }

  async install(options) {
    if (this.installing) throw new UserError('Another server is being set up. Wait until it is finished.');
    let state = null;
    if (options.shared) {
      state = turns.check(await places.open(options.shared.place, this.google).read());
      if (!state) throw new UserError('The shared server is not there any more.');
      if (!String(options.shared.me || '').trim()) throw new UserError('Enter your name, so that your friends see who runs the server.');
      options = { ...options, name: state.name, version: state.world.minecraft, from: sharedFrom(options.shared.place) };
    }
    const before = this.unfinished(options.root);
    // An interrupted attempt goes on where it was, unless it was for something else.
    const ours = Boolean(before) && before.store.data.from === (options.from || null);
    const plan = (before || new GameServer({ data: {} }, this.options)).plan(options);
    if (this.installed().some((server) => server.store.data.root === plan.root)) throw new UserError('Another server of yours is in this folder. Choose a new one.');
    const server = before || this.adopt(this.store.add({ name: plan.name }));
    this.installing = server;
    try {
      if (state) await server.join(plan, { ...options.shared, state, ours });
      if (!state && plan.loader && this.setupBot) server.ownBot(this.setupBot.bot.id);
      if (!state) await server.install(plan, { bot: this.setupBot, discordBuild: this.setupBot && options.discordBuild, ours });
      this.setupBot = null;
      await fs.promises.rm(path.join(this.options.dataDir, 'incoming-world'), { recursive: true, force: true }).catch(() => {});
    } catch (error) {
      // Nothing was placed yet, so there is nothing to go on with later.
      if (!server.store.data.root) {
        this.servers.delete(server.id);
        this.store.remove(server.id);
      }
      throw error;
    } finally {
      this.installing = null;
      this.clearIncoming();
      this.emit('progress', null);
      this.changed();
    }
    this.open(server.id);
    // On one Discord server there is nothing to choose. Otherwise the Discord page asks.
    if (server.loader && server.store.data.bot) {
      server.botServers().then(async (all) => { if (all.length === 1) await server.setBotPlace(all[0].id, null); }).catch((error) => server.complain(error));
    }
  }

  cancelInstall() {
    this.installing?.cancel();
    this.receiving?.abort();
    this.gettingMods?.abort();
  }

  /** For hosting providers: just the plugin, saved where the user wants it. */
  async savePlugin(target) {
    const { bundledPlugin } = this.options;
    if (!fs.existsSync(bundledPlugin)) throw new UserError('This launcher was built without the Cubora plugin.');
    await fs.promises.copyFile(bundledPlugin, target);
  }

  // ---- closing the app -----------------------------------------------------------------------------

  running() {
    return this.installed().filter((server) => server.up);
  }

  busy() {
    return Boolean(this.receiving || this.gettingMods) || [...this.servers.values()].some((server) => server.busy);
  }

  /** Stops every server and gives up what is still being done. */
  async close() {
    for (const server of this.servers.values()) {
      server.quitting = true;
      server.cancel();
      server.map?.stop();
    }
    clearInterval(this.clock);
    this.visits.close();
    this.plays.close();
    this.receiving?.abort();
    this.gettingMods?.abort();
    this.google.cancel();
    await Promise.all(this.running().map((server) => server.stop()));
    await Promise.all([...this.servers.values()].map((server) => server.gameBot?.close().catch(() => {})));
    await this.friends.close();
    // A shared world goes to the others before the launcher is gone.
    await Promise.all([...this.servers.values()].map((server) => server.handing));
  }
}

module.exports = { Launcher };
