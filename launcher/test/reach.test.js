'use strict';

/* Looking at servers, asking for access, sleeping, the daily restart, crashes, the check of a computer, and worlds of players. */

const assert = require('node:assert/strict');
const fs = require('node:fs');
const net = require('node:net');
const os = require('node:os');
const path = require('node:path');
const zlib = require('node:zlib');
const { test } = require('node:test');
const yazl = require('yazl');
const access = require('../src/main/core/access');
const community = require('../src/main/core/community');
const computer = require('../src/main/core/computer');
const crash = require('../src/main/core/crash');
const nbt = require('../src/main/core/nbt');
const ping = require('../src/main/core/ping');
const schedule = require('../src/main/core/schedule');
const { Doze } = require('../src/main/core/doze');
const { Requests } = require('../src/main/core/requests');
const { Visits } = require('../src/main/core/visits');

const temporary = () => fs.mkdtempSync(path.join(os.tmpdir(), 'cubora-reach-'));
const later = (ms) => new Promise((resolve) => { setTimeout(resolve, ms); });
const until = async (check) => { for (let i = 0; i < 100 && !check(); i++) await later(30); assert.ok(check()); };
const freePort = () => new Promise((resolve) => { const probe = net.createServer().listen(0, '127.0.0.1', () => { const { port } = probe.address(); probe.close(() => resolve(port)); }); });

async function sleeper(options = {}) {
  const port = await freePort();
  const doze = new Doze({ port, host: '127.0.0.1', look: () => ({ text: '§aAsleep', version: 'Paper 1.21.11', most: 20 }), refuse: () => null, wake: () => {}, asked: () => null, ...options });
  await doze.listen();
  return { doze, port };
}

test('a server that sleeps is still in the list', async () => {
  const { doze, port } = await sleeper();
  const seen = await ping.status(`127.0.0.1:${port}`);
  assert.deepEqual([seen.name, seen.version, seen.players, seen.most, seen.who], ['Asleep', 'Paper 1.21.11', 0, 20, []]);
  await doze.leave();
  await assert.rejects(ping.status(`127.0.0.1:${port}`), /does not answer/);
});

test('whoever joins wakes it up and goes on to the real server, which sees them from the beginning', async () => {
  const woken = [];
  const { doze, port } = await sleeper({ wake: (name) => woken.push(name), refuse: (name) => (name === 'Stranger' ? 'Not on the list.' : null) });
  const hello = Buffer.concat([ping.handshake('home', port, ping.LOGIN), ping.packet(0, ping.string('Alma'), Buffer.alloc(16, 7))]);
  const stranger = await ping.ask({ host: '127.0.0.1', port }, [ping.handshake('home', port, ping.LOGIN), ping.packet(0, ping.string('Stranger'))]);
  assert.match(stranger.reader.string(), /Not on the list/);

  const player = net.connect(port, '127.0.0.1');
  let heard = '';
  player.on('data', (chunk) => { heard += chunk; });
  player.write(hello);
  await until(() => woken.length);
  assert.deepEqual(woken, ['Alma']);
  await doze.leave();
  let arrived = Buffer.alloc(0);
  const real = net.createServer((socket) => socket.on('data', (chunk) => { arrived = Buffer.concat([arrived, chunk]); socket.write('welcome'); }));
  await new Promise((resolve) => { real.listen(port, '127.0.0.1', resolve); });
  doze.release();
  await until(() => heard === 'welcome');
  assert.deepEqual(arrived, hello);
  player.destroy();
  real.close();
});

test('nonsense at the door of a sleeping server is cut off', async () => {
  const { doze, port } = await sleeper();
  for (const junk of [Buffer.from('GET / HTTP/1.1\r\n\r\n'), Buffer.alloc(20_000, 0xff), Buffer.concat([ping.handshake('x', port, ping.LOGIN), ping.packet(0, ping.string('a b; stop'))])]) {
    await new Promise((resolve) => { const socket = net.connect(port, '127.0.0.1', () => socket.write(junk)); socket.on('close', resolve); socket.on('error', () => {}); });
  }
  assert.equal(doze.waiting.size, 0);
  await doze.leave();
});

test('somebody asks for access, compares digits, and only they can read the answer', async () => {
  const typed = [];
  const told = [];
  const requests = new Requests({ type: (line) => typed.push(line), changed: () => {}, tell: (text) => told.push(text) });
  const { doze, port } = await sleeper({ asked: (address) => requests.hear(address) });
  const store = { data: {}, save() {} };
  const visits = new Visits({ store, protect: (text) => `x${text}`, reveal: (text) => text.slice(1), changed: () => {}, tell: (kind, text) => told.push(text), everyMs: 40 });
  try {
    await assert.rejects(visits.request(`127.0.0.1:${port}`, ' \n '), /Enter your name/);
    await visits.request(`127.0.0.1:${port}`, 'Béla §4<b>');
    const [asked] = requests.snapshot();
    assert.equal(asked.name, 'Béla 4b');
    const [visit] = visits.snapshot();
    assert.equal(visit.digits, asked.digits);
    assert.match(visit.digits, /^\d{4} \d{4}$/);
    assert.ok(!JSON.stringify(visit).includes(store.data.visits[0].secret));

    const hash = `#pair=${'a'.repeat(43)}.${'b'.repeat(43)}`;
    requests.answer(asked.key, { hash });
    assert.ok(typed.at(-1).startsWith(`cubora access answer ${asked.key} `) && !typed.at(-1).includes('aaaa'));
    await until(() => visits.snapshot()[0].state === 'yes');
    assert.equal(visits.link(visit.id), `https://ruitdev.github.io/cubora/phone/${hash}`);
    visits.used(visit.id);
    assert.equal(visits.link(visit.id), null);
    assert.equal(access.unlock(typed.at(-1).split(' ').at(-1), access.newKeys().secret), null);
  } finally {
    visits.close();
    await doze.leave();
  }
});

test('a no is told, and an answer that leads elsewhere is not followed', async () => {
  const requests = new Requests({ type: () => {}, changed: () => {}, tell: () => {} });
  const { doze, port } = await sleeper({ asked: (address) => requests.hear(address) });
  const store = { data: {}, save() {} };
  const visits = new Visits({ store, protect: (text) => text, reveal: (text) => text, changed: () => {}, tell: () => {}, everyMs: 40 });
  try {
    await visits.request(`127.0.0.1:${port}`, 'Alma');
    requests.answer(requests.snapshot()[0].key, { hash: '@evil.example/#pair=x' });
    await later(200);
    assert.equal(visits.snapshot()[0].state, 'waiting');
    visits.forget(visits.snapshot()[0].id);
    await visits.request(`127.0.0.1:${port}`, 'Alma');
    requests.answer(requests.snapshot()[0].key, null);
    await until(() => visits.snapshot()[0].state === 'no');
  } finally {
    visits.close();
    await doze.leave();
  }
});

test('requests are read only from the plugin’s own line, and there are not too many', () => {
  const requests = new Requests({ type: () => {}, changed: () => {}, tell: () => {} });
  const line = (key) => `[12:00:00 INFO]: [Cubora] Cubora access request: ${key} ${Buffer.from('Alma').toString('base64url')}`;
  assert.equal(requests.hear(`[12:00:00 INFO]: <Alma> ${line('a'.repeat(43))}`), null);
  for (let i = 0; i < 10; i++) assert.equal(requests.hear(line(access.newKeys().key)), 'waiting');
  assert.equal(requests.hear(line(access.newKeys().key)), 'busy');
  assert.throws(() => requests.answer('nobody', null), /not there any more/);
});

test('an address is taken as people write it', () => {
  assert.deepEqual([ping.parseAddress(' Play.Example.com ').host, ping.parseAddress('1.2.3.4:25570').port], ['play.example.com', 25570]);
  for (const wrong of ['', 'a b', 'x:99999', '-']) assert.throws(() => ping.parseAddress(wrong), /address/i, wrong);
});

test('the daily restart is warned of and comes in its minute, also past midnight', () => {
  const at = (hours, minutes) => new Date(2026, 5, 1, hours, minutes, 30);
  assert.deepEqual([schedule.due('00:03', at(23, 58)), schedule.due('00:03', at(0, 2)), schedule.due('00:03', at(0, 3)), schedule.due('00:03', at(0, 4))], [5, 1, 0, null]);
  assert.equal(schedule.due('', at(0, 0)), null);
  assert.equal(schedule.due('25:00', at(1, 0)), null);
});

test('a crash is explained by its cause, never by what players say', () => {
  const why = (...lines) => crash.explain(lines, { ready: true, code: 1 });
  assert.equal(why('java.lang.OutOfMemoryError: Java heap space').id, 'memory');
  assert.equal(why('[12:00:00 WARN]: **** FAILED TO BIND TO PORT!').id, 'port');
  assert.equal(why('[12:00:00 INFO]: <Alma> OutOfMemoryError').id, 'unknown');
  const plugin = why('[12:00:00 ERROR]: Encountered an unexpected exception', 'java.lang.IllegalStateException: no', '\tat Shop-2.1.jar//com.example.Shop.tick(Shop.java:10) ~[?:?]');
  assert.deepEqual([plugin.id, plugin.plugin, plugin.page], ['plugin', 'Shop', 'plugins']);
  assert.equal(crash.explain(['x'], { ready: true, code: 137 }).id, 'killed');
});

test('an estimate is careful, and the text for an AI has the facts and nothing about the person', async () => {
  const look = (memoryGb, threads, disk, same) => computer.checkOther({ memoryGb, threads, disk })[same];
  assert.equal(look(4, 4, 'SSD', 'same').verdict, 'no');
  assert.equal(look(4, 4, 'SSD', 'apart').verdict, 'small');
  assert.equal(look(8, 8, 'SSD', 'same').verdict, 'good');
  assert.ok(look(8, 4, 'HDD', 'apart').players <= 10);
  const { question } = computer.checkOther({ memoryGb: 8, threads: 4, disk: 'HDD', text: 'Dell OptiPlex\n7010, DDR3' });
  assert.match(question, /Dell OptiPlex 7010, DDR3/);
  assert.ok(question.length < 4000);
  const here = await computer.check();
  assert.ok(here.facts.Processor && here.facts.Memory);
  assert.ok(!here.question.includes(os.hostname()));
});

/** The smallest level.dat with a spawn, and a player who played it alone. */
function levelDat(player = true) {
  const name = (type, text) => Buffer.concat([Buffer.from([type]), Buffer.from([0, text.length]), Buffer.from(text)]);
  const int = (key, value) => { const bytes = Buffer.alloc(4); bytes.writeInt32BE(value); return Buffer.concat([name(3, key), bytes]); };
  return zlib.gzipSync(Buffer.concat([name(10, ''), name(10, 'Data'), int('SpawnX', 8), int('SpawnY', 70), ...(player ? [name(10, 'Player'), int('XpLevel', 30), Buffer.from([0])] : []), int('SpawnZ', -8), Buffer.from([0, 0])]));
}

const TOLD = { name: 'Jungle Jumps!', by: 'Alma', text: '30 jumps', type: 'parkour', minecraft: '1.21.11' };

test('a world becomes a file to send in, without the player, and passes the check', async () => {
  const world = temporary();
  for (const folder of ['region', 'playerdata', 'datapacks', 'DIM-1/region']) fs.mkdirSync(path.join(world, folder), { recursive: true });
  fs.writeFileSync(path.join(world, 'level.dat'), levelDat());
  fs.writeFileSync(path.join(world, 'region', 'r.0.-1.mca'), 'land');
  fs.writeFileSync(path.join(world, 'region', 'notes.txt'), 'private');
  fs.writeFileSync(path.join(world, 'DIM-1', 'region', 'r.0.0.mca'), 'nether');
  fs.writeFileSync(path.join(world, 'playerdata', 'x.dat'), 'private');
  const target = temporary();
  const made = await community.pack({ level: world, parts: [[world, ''], [path.join(world, 'DIM-1'), 'DIM-1/']], told: TOLD, target });
  assert.deepEqual([made.id, made.small], ['jungle-jumps', true]);
  const told = await community.inspect(made.file);
  assert.deepEqual([told.name, told.spawn], ['Jungle Jumps!', [8, 70, -8]]);
  assert.equal(nbt.read(nbt.without(levelDat(), ['Player'])).Data.Player, undefined);
  assert.equal(nbt.read(nbt.without(levelDat(), ['Player'])).Data.SpawnZ, -8);
  const { publish } = require('../../tools/community-worlds');
  fs.writeFileSync(path.join(target, 'Bad Name.zip'), 'x');
  const site = temporary();
  await publish(site, target);
  const { worlds } = JSON.parse(fs.readFileSync(path.join(site, 'list.json'), 'utf8'));
  assert.deepEqual(worlds.map((one) => [one.id, one.by]), [['jungle-jumps', 'Alma']]);
});

test('anything but a map is turned away', async () => {
  const zipped = async (files) => {
    const file = path.join(temporary(), 'x.zip');
    const zip = new yazl.ZipFile();
    for (const [name, data] of Object.entries(files)) zip.addBuffer(Buffer.from(data), name);
    zip.end();
    await new Promise((resolve) => { zip.outputStream.pipe(fs.createWriteStream(file)).on('close', resolve); });
    return file;
  };
  const good = { 'world.json': JSON.stringify(TOLD), 'level.dat': levelDat(false), 'region/r.0.0.mca': 'land' };
  await community.inspect(await zipped(good));
  for (const [files, why] of [[{ 'datapacks/x/pack.mcmeta': '{}' }, /does not belong/], [{ 'plugins/x.jar': 'x' }, /does not belong/], [{ 'region/evil.exe': 'x' }, /does not belong/],
    [{ 'level.dat': levelDat() }, /player is still/], [{ 'world.json': '{}' }, /name/], [{ 'world.json': 'no' }, /can not be read/]]) {
    await assert.rejects(community.inspect(await zipped({ ...good, ...files })), why);
  }
});
