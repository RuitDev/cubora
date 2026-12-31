'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const zlib = require('node:zlib');
const { afterEach, test } = require('node:test');
const loaders = require('../src/main/core/loaders');
const mods = require('../src/main/core/mods');
const net = require('../src/main/core/net');
const { Launcher } = require('../src/main/core/launcher');
const { Server } = require('../src/main/core/server');

const temporary = () => fs.mkdtempSync(path.join(os.tmpdir(), 'cubora-'));
const launcherIn = (dataDir) => new Launcher({ dataDir, version: '1.0.0', bundledPlugin: 'none', protect: (x) => x, reveal: (x) => x });
afterEach(() => net.useFetch((...args) => fetch(...args)));

function zip(file, entries) {
  const locals = [];
  const directory = [];
  let at = 0;
  for (const [name, text] of Object.entries(entries)) {
    const data = zlib.deflateRawSync(Buffer.from(text));
    const local = Buffer.alloc(30);
    local.writeUInt32LE(0x04034b50, 0);
    local.writeUInt16LE(8, 8);
    local.writeUInt32LE(data.length, 18);
    local.writeUInt16LE(name.length, 26);
    const central = Buffer.alloc(46);
    central.writeUInt32LE(0x02014b50, 0);
    central.writeUInt16LE(8, 10);
    central.writeUInt32LE(data.length, 20);
    central.writeUInt16LE(name.length, 28);
    central.writeUInt32LE(at, 42);
    locals.push(local, Buffer.from(name), data);
    directory.push(central, Buffer.from(name));
    at += 30 + name.length + data.length;
  }
  const end = Buffer.alloc(22);
  end.writeUInt32LE(0x06054b50, 0);
  end.writeUInt32LE(Buffer.concat(directory).length, 12);
  end.writeUInt32LE(at, 16);
  fs.writeFileSync(file, Buffer.concat([...locals, ...directory, end]));
  return file;
}

/** Answers with JSON by the end of the address. */
const serve = (answers) => net.useFetch(async (url) => {
  const key = Object.keys(answers).find((one) => url.endsWith(one));
  return key ? new Response(JSON.stringify(answers[key])) : new Response('', { status: 404 });
});

test('NeoForge says in its own number which Minecraft it is for', () => {
  assert.deepEqual(['21.1.90', '21.0.5-beta', '20.4.1', '26.1.0.3', '26.1.2.7-beta', 'x.y.z'].map(loaders.neoMinecraft), ['1.21.1', '1.21', '1.20.4', '26.1', '26.1.2', null]);
});

test('each loader offers its finished versions, newest first', async () => {
  serve({
    '/versions/game': [{ version: '26w01a', stable: false }, { version: '1.21.4', stable: true }, { version: '1.21.1', stable: true }, { version: '1.19.2', stable: true }],
    '/versions/loader': [{ version: '0.17.0-beta', stable: false }, { version: '0.16.9', stable: true }],
    '/neoforged/neoforge': { versions: ['21.1.9', '21.1.90', '21.1.100-beta', '21.4.1-beta', '26.1.0.0-alpha.1+snapshot-1'] },
    'promotions_slim.json': { promos: { '1.21.4-latest': '54.0.1', '1.21.1-latest': '52.0.9', '1.21.1-recommended': '52.0.4', '1.7.10-latest': '10.1' } },
  });
  assert.deepEqual(await loaders.listVersions('fabric'), { versions: ['1.21.4', '1.21.1'], early: [], recommended: '1.21.4' });
  assert.equal(await loaders.newestBuild('fabric', '1.21.1'), '0.16.9');
  assert.deepEqual(await loaders.listVersions('neoforge'), { versions: ['1.21.4', '1.21.1'], early: ['1.21.4'], recommended: '1.21.1' });
  assert.equal(await loaders.newestBuild('neoforge', '1.21.1'), '21.1.90', 'a finished one goes before a beta');
  assert.deepEqual(await loaders.listVersions('forge'), { versions: ['1.21.4', '1.21.1'], early: [], recommended: '1.21.1' });
  assert.equal(await loaders.newestBuild('forge', '1.21.1'), '52.0.4');
  await assert.rejects(loaders.newestBuild('forge', '1.20.1'), /no version for Minecraft 1.20.1/);
  assert.throws(() => loaders.find('constructor'), /Unknown/);
});

test('what an installer made is found again, on Windows too', () => {
  const folder = temporary();
  assert.equal(loaders.launchOf('neoforge', '1.21.1', '21.1.90', folder), null);
  const inside = path.join(folder, 'libraries', 'net', 'neoforged', 'neoforge', '21.1.90');
  fs.mkdirSync(inside, { recursive: true });
  for (const file of ['win_args.txt', 'unix_args.txt']) fs.writeFileSync(path.join(inside, file), '');
  assert.deepEqual(loaders.launchOf('neoforge', '1.21.1', '21.1.90', folder, true), ['@libraries/net/neoforged/neoforge/21.1.90/win_args.txt']);
  assert.equal(loaders.launchOf('fabric', '1.21.1', '0.16.9', folder), null);
  fs.writeFileSync(path.join(folder, 'fabric-server-launch.jar'), '');
  fs.writeFileSync(path.join(folder, 'server.jar'), '');
  assert.deepEqual(loaders.launchOf('fabric', '1.21.1', '0.16.9', folder), ['-jar', 'fabric-server-launch.jar']);
});

const TOML = `modLoader="javafml" #loader
[[mods]]
modId="stones"
version="\${file.jarVersion}"
displayName="Stones"
description='''
[[mods
'''
[[dependencies.stones]]
    modId="minecraft"
    type="required"
    versionRange="[1.21.1,1.22)"
[[dependencies.stones]]
    modId="library"
    type="required"
    side="BOTH"
[[dependencies.stones]]
    modId="jei"
    type="optional"
`;

test('a mod says what it is for and what it needs', async () => {
  const from = temporary();
  const folder = path.join(temporary(), 'mods');
  const fabric = mods.folderFor('fabric');
  const neoforge = mods.folderFor('neoforge');
  const options = { minecraft: '1.21.1', running: false };
  const lamp = zip(path.join(from, 'lamp.jar'), { 'fabric.mod.json': JSON.stringify({ id: 'lamp', name: 'Lamp', version: '1', depends: { minecraft: '*', fabricloader: '*', 'fabric-networking-api-v1': '*' } }) });
  assert.deepEqual(await fabric.add(folder, lamp, options), { name: 'Lamp', warning: null });
  assert.deepEqual(fabric.list(folder, '1.21.1')[0].problems, ['Needs fabric-api, which is not installed or switched off.']);
  await fabric.add(folder, zip(path.join(from, 'fabric-api-1.jar'), { 'fabric.mod.json': JSON.stringify({ id: 'fabric-api', name: 'Fabric API', provides: ['fabric'] }) }), options);
  assert.deepEqual(fabric.list(folder, '1.21.1').flatMap((one) => one.problems), []);
  await assert.rejects(neoforge.add(folder, lamp, options), /made for Fabric, but this server runs NeoForge/);
  await assert.rejects(fabric.add(folder, zip(path.join(from, 'shop.jar'), { 'plugin.yml': 'name: Shop' }), options), /is a plugin/);

  const other = path.join(temporary(), 'mods');
  const stones = zip(path.join(from, 'stones.jar'), { 'META-INF/neoforge.mods.toml': TOML });
  assert.equal((await neoforge.add(other, stones, options)).warning, null);
  const [one] = neoforge.list(other, '1.21.4');
  assert.deepEqual([one.name, one.version, one.problems], ['Stones', '', ['Needs library, which is not installed or switched off.']]);
  assert.match(neoforge.list(other, '1.20.4')[0].problems[0], /made for another Minecraft/);
  await neoforge.setOn(other, '1.21.1', 'stones.jar', false);
  assert.deepEqual(neoforge.list(other, '1.21.1').map((each) => [each.file, each.on, each.problems]), [['stones.jar.off', false, []]]);
});

test('ranges of versions', () => {
  assert.deepEqual(['[1.21.1,1.22)', '[1.21.1]', '(1.21.1,)', '(,1.21.1)', '[1.21,1.21.1]', 'odd', undefined].map((range) => mods.leavesOut(range, '1.21.1')), [false, false, true, true, false, false, false]);
});

test('nothing of Cubora waits on a server with mods, and nothing of it can be switched on', async () => {
  const launcher = launcherIn(temporary());
  const server = launcher.adopt(launcher.store.add({}));
  const options = { root: temporary(), version: '1.21.1', name: 'Mods', maxPlayers: 5, difficulty: 'easy', whitelist: true, memoryMb: 2048, eula: true, owner: 'Alma' };
  const plan = server.plan({ ...options, loader: 'fabric', mods: ['/a.jar'], features: ['homes'], worlds: [{ kind: 'skyblock' }], bedrock: true, antiCheat: true, onlineMode: false, passwordLogin: true, language: 'hu', moderation: true, rules: { keepInventory: true } });
  assert.deepEqual([plan.loader, plan.mods, plan.pendingSettings, plan.pendingWorlds, plan.bedrock, plan.antiCheat], ['fabric', ['/a.jar'], {}, [], false, false]);
  assert.deepEqual(plan.pendingCommands, ['whitelist add Alma', 'op Alma']);
  assert.throws(() => server.plan({ ...options, loader: 'quilt' }), /Unknown/);
  assert.equal(server.plan(options).loader, null);

  const root = temporary();
  const modded = launcher.adopt(launcher.store.add({ installed: true, root, loader: 'forge', paper: { loader: 'forge', version: '1.21.1', build: '52.0.4', launch: ['-jar', 'x.jar'], flags: [], javaMinimum: 21 }, memoryMb: 2048 }));
  fs.mkdirSync(path.join(root, 'server'), { recursive: true });
  assert.deepEqual([modded.snapshot().loader, modded.snapshot().plugin, modded.arguments().slice(-3)], [{ id: 'forge', name: 'Forge' }, null, ['-jar', 'x.jar', '--nogui']]);
  for (const work of [() => modded.setBedrock(true), () => modded.setAntiCheat(true), () => modded.connectBot('x'), () => modded.setPasswordLogin(true), () => modded.updatePlugin()]) await assert.rejects(work(), /do not work on a server with mods/);
  assert.equal(modded.developerInfo().Forge, '52.0.4');
  assert.ok(modded.report().includes('Forge'));
});

test('the console of Minecraft, Fabric and Forge is understood, and chat can not pretend', () => {
  const server = new Server();
  server.state = 'starting';
  server.handle('[19:00:00] [Server thread/INFO]: Done (3.2s)! For help, type "help"');
  assert.equal(server.state, 'running');
  server.handle('[31Dec2026 19:00:01.123] [Server thread/INFO] [net.minecraft.server.players.PlayerList/]: Alma[/127.0.0.1:5000] logged in with entity id 7 at (0, 0, 0)');
  server.handle('[19:00:02] [Server thread/INFO]: <Alma> Korte[/127.0.0.1:1] logged in with entity id 2');
  assert.deepEqual([...server.players.keys()], ['Alma']);
  server.handle('[19:00:03] [Server thread/INFO]: Alma lost connection: Disconnected');
  assert.equal(server.players.size, 0);
});
