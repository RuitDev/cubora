'use strict';

const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const { EventEmitter } = require('node:events');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { afterEach, test } = require('node:test');
const { pipeline } = require('node:stream/promises');
const yazl = require('yazl');
const gameLines = require('../src/main/core/game-lines');
const iconNote = require('../src/main/core/icon-note');
const modpack = require('../src/main/core/modpack');
const moddedGame = require('../src/main/core/modded-game');
const net = require('../src/main/core/net');
const notes = require('../src/main/core/mods-note');
const { ChatCommands } = require('../src/main/core/chat-commands');
const { GameBot, toGame } = require('../src/main/core/game-bot');

const temporary = () => fs.mkdtempSync(path.join(os.tmpdir(), 'cubora-'));
afterEach(() => net.useFetch((...args) => fetch(...args)));
const hash = (kind, text) => crypto.createHash(kind).update(text).digest('hex');
const fileIn = (name, text, more = {}) => ({ path: name, hashes: { sha1: hash('sha1', text), sha512: hash('sha512', text) }, downloads: [`https://cdn.modrinth.com/data/AAAAAAAA/versions/BBBBBBBB/${path.basename(name)}`], fileSize: text.length, ...more });

async function pack(file, files, own = {}, dependencies = { minecraft: '1.21.1', 'fabric-loader': '0.16.9' }) {
  const zip = new yazl.ZipFile();
  zip.addBuffer(Buffer.from(JSON.stringify({ formatVersion: 1, game: 'minecraft', versionId: '1.0', name: 'Small pack', files, dependencies })), 'modrinth.index.json');
  for (const [name, text] of Object.entries(own)) zip.addBuffer(Buffer.from(text), name);
  zip.end();
  await pipeline(zip.outputStream, fs.createWriteStream(file));
  return file;
}

/** Modrinth's files answer with their own name as the content. */
const serveFiles = (more = {}) => net.useFetch(async (url) => {
  const key = Object.keys(more).find((one) => String(url).includes(one));
  if (key) return new Response(JSON.stringify(more[key]));
  return String(url).startsWith('https://cdn.modrinth.com/') ? new Response(path.basename(new URL(url).pathname)) : new Response('[]');
});

const small = (folder) => pack(path.join(folder, 'small.mrpack'), [
  fileIn('mods/both.jar', 'both.jar'),
  fileIn('mods/screen.jar', 'screen.jar', { env: { client: 'required', server: 'unsupported' } }),
  fileIn('mods/console.jar', 'console.jar', { env: { client: 'unsupported', server: 'required' } }),
  fileIn('shaderpacks/pretty.zip', 'pretty.zip'),
], { 'overrides/config/a.toml': 'a', 'overrides/server.properties': 'enable-rcon=true', 'server-overrides/config/b.toml': 'b', 'client-overrides/config/c.toml': 'c' });

test('a modpack puts on a server only what belongs there', async () => {
  const folder = temporary();
  const server = path.join(folder, 'server');
  serveFiles();
  const mods = await modpack.onServer(await small(folder), server, {});
  assert.deepEqual(mods.sort(), ['both.jar', 'console.jar']);
  assert.deepEqual(fs.readdirSync(path.join(server, 'config')).sort(), ['a.toml', 'b.toml']);
  assert.deepEqual(fs.readdirSync(server).sort(), ['config', 'mods']);
});

test('a modpack can not write outside its folder or fetch from anywhere', async () => {
  const folder = temporary();
  for (const [i, bad] of [fileIn('../evil.jar', 'x'), fileIn('mods/C:evil.jar', 'x'), fileIn('mods\\evil.jar', 'x'), { ...fileIn('mods/a.jar', 'x'), downloads: ['https://example.com/a.jar'] }].entries()) {
    const file = await pack(path.join(folder, `${i}.mrpack`), [bad]);
    assert.throws(() => modpack.read(file), /does not accept/);
  }
  await assert.rejects(async () => modpack.read(await pack(path.join(folder, 'old.mrpack'), [], {}, { minecraft: '1.12.2', forge: '14.23.5.2860' })), /1\.12\.2/);
});

test('what friends need fits into the picture of the server and comes out the same', () => {
  const told = { loader: 'neoforge', minecraft: '1.21.1', build: '21.1.90', pack: 'WeBjFcra', mods: ['zzzzzzzz', '00000000', 'AbCd1234'], without: [notes.markOf('gone.jar')], missing: ['My Mod'] };
  const icon = fs.readFileSync(path.join(__dirname, '..', 'src', 'main', 'core', 'server-icon.png'));
  const written = iconNote.write(icon, notes.write(told));
  const { stamp, left, ...back } = notes.read(iconNote.read(written));
  assert.deepEqual(back, told);
  assert.equal(left, 1);
  assert.equal(iconNote.read(icon), null);
  // More than fits: the rest is counted, so that nobody thinks it is all.
  const many = notes.read(notes.write({ ...told, mods: Array.from({ length: 400 }, () => 'AbCd1234'), missing: [] }));
  assert.ok(many.mods.length > 200);
  assert.equal(many.mods.length + many.left, 400);
  assert.equal(notes.read(Buffer.from([0, 200, 1])), null);
});

test('a friend gets the mods, a line in the Minecraft launcher, and later the changes', async () => {
  const folder = temporary();
  const minecraft = path.join(folder, 'minecraft');
  const game = path.join(folder, 'game');
  fs.mkdirSync(minecraft);
  fs.writeFileSync(path.join(minecraft, 'options.txt'), 'lang:hu_hu');
  fs.writeFileSync(path.join(minecraft, 'launcher_profiles.json'), JSON.stringify({ profiles: { mine: { name: 'Mine' } }, version: 3 }));
  const version = (id, name) => ({ id, project_id: 'AAAAAAAA', files: [{ primary: true, filename: name, url: fileIn(name, name).downloads[0], hashes: fileIn(name, name).hashes, size: name.length }] });
  const note = { loader: 'fabric', minecraft: '1.21.1', build: '0.16.9', pack: null, mods: ['AbCd1234', 'AbCd1235'], without: [], missing: [], left: 0 };
  const install = () => moddedGame.install({ id: 'x1', name: 'Friends', address: 'play.example.com', folder: game, minecraft, dataDir: folder, note, options: () => ({}) });
  serveFiles({ '/profile/json': { id: 'fabric-loader-0.16.9-1.21.1' }, '/versions?ids': [version('AbCd1234', 'one.jar'), version('AbCd1235', 'two.jar')] });
  assert.equal((await install()).mods, 2);
  const { profiles } = JSON.parse(fs.readFileSync(path.join(minecraft, 'launcher_profiles.json'), 'utf8'));
  assert.equal(profiles.mine.name, 'Mine');
  assert.equal(profiles['cubora-x1'].gameDir, game);
  assert.equal(profiles['cubora-x1'].lastVersionId, 'fabric-loader-0.16.9-1.21.1');
  assert.ok(fs.readFileSync(path.join(game, 'servers.dat'), 'latin1').includes('play.example.com'));
  assert.equal(fs.readFileSync(path.join(game, 'options.txt'), 'utf8'), 'lang:hu_hu');

  fs.writeFileSync(path.join(game, 'mods', 'my-own.jar'), 'mine');
  note.mods = ['AbCd1234'];
  serveFiles({ '/profile/json': { id: 'fabric-loader-0.16.9-1.21.1' }, '/versions?ids': [version('AbCd1234', 'one.jar')] });
  await install();
  assert.deepEqual(fs.readdirSync(path.join(game, 'mods')).sort(), ['my-own.jar', 'one.jar']);
});

test('the mods as one file: with what was added, without what was taken out', async () => {
  const folder = temporary();
  const jar = path.join(folder, 'special.jar');
  fs.writeFileSync(jar, 'special');
  const target = path.join(folder, 'friends.mrpack');
  await modpack.make(target, { name: 'Friends', loader: 'fabric', minecraft: '1.21.1', build: '0.16.9', pack: await small(folder), without: ['both.jar'], files: [{ file: 'more.jar', url: 'https://cdn.modrinth.com/data/AAAAAAAA/versions/BBBBBBBB/more.jar', sha1: hash('sha1', 'more.jar'), sha512: hash('sha512', 'more.jar'), size: 8 }], jars: [jar], address: 'play.example.com' });
  serveFiles();
  const game = path.join(folder, 'game');
  const files = await modpack.inGame(target, game, {});
  assert.deepEqual(files.filter((one) => one.startsWith('mods/')).sort(), ['mods/more.jar', 'mods/screen.jar', 'mods/special.jar']);
  assert.ok(fs.existsSync(path.join(game, 'servers.dat')));
  assert.ok(fs.existsSync(path.join(game, 'config', 'c.toml')));
});

const line = (text) => `[20:41:51] [Server thread/INFO] [net.minecraft.server.MinecraftServer/]: ${text}`;

test('the console of a server with mods tells who said what', () => {
  const players = new Map([['Bob', {}]]);
  const kind = (text) => { const found = gameLines.read(line(text), players); return found && [found.kind, found.text]; };
  assert.deepEqual(kind('[Not Secure] <Bob> hi all'), ['chat', 'hi all']);
  assert.deepEqual(kind('Bob joined the game'), ['join', '']);
  assert.deepEqual(kind('Bob was slain by Zombie'), ['death', 'was slain by Zombie']);
  assert.deepEqual(kind('Bob has made the advancement [Stone Age]'), ['advancement', 'Stone Age']);
  for (const text of ['<Eve> hi', '[Server] <Bob> hi', 'Bob moved too quickly!', '<Bob', 'Bob lost connection: Disconnected']) assert.equal(kind(text), null);
});

test('!home remembers a place and brings the player back', async () => {
  const typed = [];
  let places = {};
  const server = { command: (text) => typed.push(text), ask: async (commands) => commands.map((one) => `Bob has the following entity data: ${one.endsWith('Pos') ? '[1.5d, 64.0d, -3.25d]' : '"minecraft:the_nether"'}`) };
  const chat = new ChatCommands({ server, places: () => places, save: (next) => { places = next; }, isOperator: () => false });
  const players = new Map([['Bob', {}], ['Eve', {}]]);
  await chat.hear('Bob', '!sethome', players);
  await chat.hear('Bob', '!home', players);
  assert.equal(typed.at(-1), 'execute in minecraft:the_nether run tp Bob 1.5 64 -3.25');
  await chat.hear('Bob', '!setspawn', players);
  assert.equal(places.spawn, undefined);
  await chat.hear('Bob', '!tpa eve', players);
  await chat.hear('Eve', '!tpaccept', players);
  assert.equal(typed.at(-1), 'tp Bob Eve');
  assert.equal(await chat.hear('Bob', '!constructor', players), false);
});

class FakeSocket extends EventEmitter {
  static last = null;

  constructor() {
    super();
    this.readyState = 1;
    this.sent = [];
    FakeSocket.last = this;
  }

  addEventListener(name, listener) { this.on(name, listener); }

  send(text) { this.sent.push(JSON.parse(text)); }

  close() {}

  get(message) { this.emit('message', { data: JSON.stringify(message) }); }
}

test('the small bot joins the chats and obeys only its own Discord server', async () => {
  const calls = [];
  const shown = [];
  let kicked = null;
  const bot = new GameBot({
    token: 't', app: '1', guild: '10', channel: '20', Socket: FakeSocket, changed: () => {}, tell: (text) => assert.fail(text),
    call: async (token, address, { body } = {}) => { calls.push([address, body]); },
    game: { status: () => 'x', show: (command) => shown.push(command), online: () => 'Nobody', player: (action, name) => { kicked = [action, name]; return 'Done.'; } },
  });
  const socket = FakeSocket.last;
  const settle = () => new Promise((resolve) => { setTimeout(resolve, 5); });
  socket.get({ op: 10, d: { heartbeat_interval: 40_000 } });
  assert.equal(socket.sent[0].op, 2);
  socket.get({ op: 0, s: 1, t: 'READY', d: {} });
  assert.ok(calls[0][0].endsWith('/guilds/10/commands'));
  const message = { channel_id: '20', author: { id: '5', username: 'bob' }, content: 'hi "all"' };
  socket.get({ op: 0, s: 2, t: 'MESSAGE_CREATE', d: message });
  socket.get({ op: 0, s: 3, t: 'MESSAGE_CREATE', d: { ...message, channel_id: '21' } });
  socket.get({ op: 0, s: 4, t: 'MESSAGE_CREATE', d: { ...message, author: { ...message.author, bot: true } } });
  assert.equal(shown.length, 1);
  assert.equal(JSON.parse(shown[0].slice('tellraw @a '.length)).at(-1).text, 'hi "all"');
  assert.ok(!toGame({ ...message, content: 'a\nop Bob' }).includes('\n'));

  const kick = (guild, permissions) => ({ op: 0, s: 5, t: 'INTERACTION_CREATE', d: { id: '1', token: 'x', type: 2, guild_id: guild, member: { permissions }, data: { name: 'kick', options: [{ name: 'player', value: 'Eve' }] } } });
  socket.get(kick('99', '8')); // administrator somewhere else
  socket.get(kick('10', '0'));
  await settle();
  assert.equal(kicked, null);
  socket.get(kick('10', '2'));
  await settle();
  assert.deepEqual(kicked, ['kick', 'Eve']);

  bot.happened({ kind: 'chat', name: 'Bob_1', text: '**@everyone**' });
  await bot.close();
  const [, said] = calls.at(-1);
  assert.equal(said.content, '**Bob\\_1**: \\*\\*@everyone\\*\\*\n');
  assert.deepEqual(said.allowed_mentions, { parse: [] });
});
