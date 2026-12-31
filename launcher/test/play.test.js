'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { test } = require('node:test');
const zlib = require('node:zlib');
const nbt = require('../src/main/core/nbt');
const ownGame = require('../src/main/core/own-game');
const { Launcher } = require('../src/main/core/launcher');
const { Plays, linkTo } = require('../src/main/core/plays');
const phone = require('../../phone-app/web/play');

const temporary = () => fs.mkdtempSync(path.join(os.tmpdir(), 'cubora play '));
const write = (file, text) => {
  fs.mkdirSync(path.dirname(file), { recursive: true });
  fs.writeFileSync(file, text);
};
const text = (value) => Buffer.concat([Buffer.from([0, Buffer.byteLength(value)]), Buffer.from(value)]);
/** level.dat with a name, as Minecraft writes it. */
const level = (name) => zlib.gzipSync(Buffer.concat([Buffer.from([10]), text(''), Buffer.from([10]), text('Data'), Buffer.from([8]), text('LevelName'), text(name), Buffer.from([0, 0])]));

test('Minecraft’s list of servers gets one more, and keeps the others', async () => {
  const game = temporary();
  write(path.join(game, 'options.txt'), '');
  const read = () => nbt.read(fs.readFileSync(path.join(game, 'servers.dat'))).servers.map((one) => [one.name, one.ip]);
  assert.equal(await ownGame.addServer(game, { name: 'Árvíz', address: 'Play.Example.com' }), true);
  assert.equal(await ownGame.addServer(game, { name: 'Two', address: '203.0.113.7:25570' }), true);
  assert.equal(await ownGame.addServer(game, { name: 'Again', address: 'play.example.com' }), false);
  assert.deepEqual(read(), [['Árvíz', 'play.example.com'], ['Two', '203.0.113.7:25570']]);
  assert.equal(nbt.read(fs.readFileSync(path.join(game, 'servers.dat.before-cubora'))).servers.length, 1);
  const empty = Buffer.concat([Buffer.from([10]), text(''), Buffer.from([9]), text('servers'), Buffer.from([0, 0, 0, 0, 0]), Buffer.from([0])]);
  assert.equal(nbt.read(ownGame.withServer(empty, { name: 'a', address: 'b.c' })).servers[0].ip, 'b.c');
  assert.equal(nbt.read(ownGame.withServer(Buffer.from([10, 0, 0, 0]), { name: 'a', address: 'b.c' })).servers[0].ip, 'b.c');
  write(path.join(game, 'servers.dat'), 'broken');
  await assert.rejects(ownGame.addServer(game, { name: 'x', address: 'x.y' }), /could not be read/);
  assert.equal(fs.readFileSync(path.join(game, 'servers.dat'), 'utf8'), 'broken');
});

test('a singleplayer world is saved, brought back beside the old one, and ready for a server', async () => {
  const launcher = new Launcher({ dataDir: temporary(), version: '1.0.0', bundledPlugin: 'none', protect: (one) => one, reveal: (one) => one });
  try {
    const game = temporary();
    const world = path.join(game, 'saves', 'New World');
    write(path.join(world, 'level.dat'), level('Our island'));
    write(path.join(world, 'dimensions', 'minecraft', 'overworld', 'region', 'r.0.0.mca'), 'land');
    write(path.join(world, 'players', 'data', '069a79f4-44e9-4726-a5be-fca90e38aaf5.dat'), 'items');
    launcher.setGameFolder(game);
    assert.equal((await launcher.ownGame()).worlds[0].name, 'Our island');
    const { file } = await launcher.backUpOwn('New World', temporary());
    assert.equal(await launcher.bringBackOwn(file), 'New World (2)');
    assert.equal(fs.readFileSync(path.join(game, 'saves', 'New World (2)', 'players', 'data', '069a79f4-44e9-4726-a5be-fca90e38aaf5.dat'), 'utf8'), 'items');
    await assert.rejects(launcher.backUpOwn('..', temporary()), /not there/);
    const { name, accounts } = await launcher.ownWorldForServer('New World');
    assert.deepEqual([name, accounts], ['Our island', 'microsoft']);

    // A file with only a world, as Aternos gives it, and a folder with one.
    const moved = await launcher.unpackServer(file);
    assert.equal(moved.world.name, 'New World');
    assert.ok(fs.existsSync(path.join(moved.world.folder, 'level.dat')));
    assert.equal((await launcher.inspect(world)).world.accounts, 'microsoft');
    await assert.rejects(launcher.inspect(temporary()), /not the folder of a Minecraft server/);
  } finally {
    await launcher.close();
  }
});

test('a message comes once somebody is on, and not for what was so before', async () => {
  const said = [];
  let players = 2;
  const store = { data: {}, save() {} };
  const plays = new Plays({ store, changed() {}, cameOn: (one) => said.push(one), look: async () => {
    if (players === null) throw new Error('off');
    return { name: 'Friends', players, who: [] };
  } });
  await plays.add('friends.example.com');
  await assert.rejects(plays.add('Friends.example.com'), /already/);
  const [{ id }] = plays.all;
  plays.setTell(id, true);
  for (const now of [2, 0, 3, 4, null, 1]) {
    players = now;
    await plays.round(true);
  }
  assert.deepEqual(said.map((one) => one.players), [3, 1]);
  plays.close();
});

test('the phone reads the links of the launcher, and nothing odd in them', () => {
  const servers = [{ address: 'a.example.com:25570', name: 'Bob’s ~ server, #1/2', bedrock: 'b.example.com:19140' }, { address: '203.0.113.7', name: 'Two', bedrock: '' }];
  const link = linkTo(servers);
  assert.deepEqual(phone.readPlays(/#play=([^&]+)/.exec(link)[1]), servers);
  assert.deepEqual(phone.readPlays(phone.writePlays(servers)), servers);
  assert.deepEqual(phone.readPlays('javascript%3Aalert(1)~x,%E0%A4%A,a.b%3A99999'), []);
  assert.equal(phone.openInMinecraft(servers[0]), 'minecraft://?addExternalServer=Bob%E2%80%99s%20~%20server%2C%20%231%2F2|b.example.com:19140');
});
