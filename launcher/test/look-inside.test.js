'use strict';

/* Files, settings as a form, logs, lag and history. */

const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { test } = require('node:test');
const zlib = require('node:zlib');
const files = require('../src/main/core/server-files');
const form = require('../src/main/core/config-form');
const history = require('../src/main/core/history');
const lag = require('../src/main/core/lag');
const logs = require('../src/main/core/logs');

const temporary = () => fs.mkdtempSync(path.join(os.tmpdir(), 'cubora look '));

test('no path leads out of the folder of the server', () => {
  const root = path.join(temporary(), 'server');
  fs.mkdirSync(path.join(root, 'plugins'), { recursive: true });
  fs.writeFileSync(path.join(root, '..', 'secret.txt'), 'x');
  for (const bad of ['..', '../secret.txt', 'plugins/../../secret.txt', '..\\secret.txt', 'a\0b']) assert.throws(() => files.read(root, bad), /not in the folder/, bad);
  assert.throws(() => files.read(root, path.join(root, '..', 'secret.txt'))); // an absolute path counts from the server's folder
  if (process.platform !== 'win32') {
    fs.symlinkSync(path.join(root, '..'), path.join(root, 'out'));
    assert.throws(() => files.read(root, 'out/secret.txt'), /leads out/);
    assert.throws(() => files.write(root, temporary(), 'out/new.txt', '', null), /leads out/);
  }
  assert.throws(() => files.makeFolder(root, '', '../x'), /does not work/);
  assert.throws(() => files.rename(root, '', 'x'), /folder of the server itself/);
});

test('saving keeps the version before, and does not overwrite what the server changed', () => {
  const root = temporary();
  const kept = temporary();
  fs.writeFileSync(path.join(root, 'a.yml'), 'a: 1\n');
  const first = files.read(root, 'a.yml');
  const changed = files.write(root, kept, 'a.yml', 'a: 2\n', first.changed);
  const [at] = files.versions(root, kept, 'a.yml');
  assert.equal(files.readVersion(root, kept, 'a.yml', at), 'a: 1\n');
  assert.throws(() => files.write(root, kept, 'a.yml', 'a: 3\n', changed - 5000), /changed by something else/);
  assert.throws(() => files.write(root, kept, 'a.yml', '', null), /already something/);
  assert.equal(fs.readFileSync(path.join(root, 'a.yml'), 'utf8'), 'a: 2\n');
  fs.writeFileSync(path.join(root, 'b.txt'), Buffer.from([0xff, 0xfe, 0]));
  assert.throws(() => files.read(root, 'b.txt'), /not a text file/);
});

const YML = `# How it looks
chat:
  # Shown before
  # every name
  prefix: '&7it''s'   # keep me
  on: true
  list:
    - a: 1
    - b
  long: |
    not: a value
  limit: 5
url: http://x.y/z#top
empty:
`;

test('a settings file as a form: only the value changes', () => {
  const found = form.fields('config.yml', YML);
  assert.deepEqual(found.map((one) => [one.path.join('.'), one.type, one.value]),
    [['chat.prefix', 'text', '&7it\'s'], ['chat.on', 'switch', 'true'], ['chat.limit', 'number', '5'], ['url', 'text', 'http://x.y/z#top']]);
  assert.equal(found[0].help, 'Shown before every name');
  const next = form.change('config.yml', YML, found[0].line, 'don\'t: #x');
  assert.equal(next, YML.replace('\'&7it\'\'s\'', '\'don\'\'t: #x\''));
  assert.match(form.change('config.yml', YML, found[3].line, 'yes: no'), /^url: "yes: no"$/m);
  assert.match(form.change('config.yml', YML, found[1].line, false), /^ {2}on: false$/m);
  assert.equal(form.change('config.yml', 'a: 1\r\nb: 2\r\n', 0, '7'), 'a: 7\r\nb: 2\r\n');
  assert.equal(form.change('server.properties', '#x\nmotd=Old\n', 1, 'Új: a=b'), '#x\nmotd=\\u00daj: a=b\n');
  assert.deepEqual(form.fields('x.toml', '[a]\nb = "c" # d\n').map((one) => [one.path, one.value]), [[['a', 'b'], 'c']]);
  assert.equal(form.fields('x.json', '{}'), null);
  assert.match(form.problem('x.yml', 'a: 1\n\tb: 2\n'), /^Line 2/);
  assert.match(form.problem('x.json', '{'), /./);
  assert.equal(form.problem('config.yml', YML), null);
});

function withLogs() {
  const root = temporary();
  fs.mkdirSync(path.join(root, 'logs'));
  fs.writeFileSync(path.join(root, 'logs', '2026-12-30-1.log.gz'), zlib.gzipSync([
    '[23:50:00] [Server thread/INFO]: Bob[/[0:0:0:0:0:0:0:1]:5000] logged in with entity id 5 at ([world]1.0, 2.0, 3.0)',
    '[23:51:00] [Server thread/INFO]: Bob issued server command: /gamemode creative',
    '[23:51:00] [Server thread/INFO]: [Bob: Set own game mode to Creative Mode]',
    '[23:52:00] [Server thread/INFO]: Bob issued server command: /msg Eve hidden words',
    '[23:53:00] [Server thread/INFO]: <Eve> Bob issued server command: /op Eve',
    '[23:54:00] [Server thread/ERROR]: Could not pass event X to Shop v2.1',
    '[00:10:00] [Server thread/INFO]: Bob lost connection: Disconnected',
  ].join('\n')));
  fs.writeFileSync(path.join(root, 'logs', 'latest.log'), '[12:00:00] [Server thread/ERROR]: Could not pass event X to Shop v2.2\n[12:00:01] [Server thread/WARN]: Can\'t keep up!\n');
  return root;
}

test('the history comes from the logs, past midnight and without what is private', async () => {
  const all = history.pick(await history.fromLogs(withLogs())).events;
  assert.deepEqual(all.map((one) => [one.kind, one.who, one.detail]), [['leave', 'Bob', ''], ['command', 'Bob', '/msg …'], ['staff', 'Bob', '/gamemode creative'], ['join', 'Bob', undefined]]);
  assert.equal(all[0].stayed, 20 * 60_000);
  assert.equal(new Date(all[0].at).getDate(), 31);
  assert.equal(history.shortened('login hunter2'), '/login …');
  assert.equal(history.shortened('minecraft:msg Eve hi'), '/minecraft:msg …');
});

test('what is done in the launcher is written down without secrets', () => {
  const root = temporary();
  history.note(root, '', 'setFeature', ['discord.token', 'abc']);
  history.note(root, 'Phone', 'player', ['ban', 'Eve']);
  history.note(root, '', 'readFile', ['x']);
  assert.deepEqual(history.fromLauncher(root).map((one) => [one.who, one.detail]), [['', 'discord.token'], ['Phone', 'banned: Eve']]);
});

test('the logs are searched on all days, and the same problems count together', async () => {
  const root = withLogs();
  assert.deepEqual((await logs.search(root, { text: 'shop EVENT' })).found.map((one) => [one.log, one.line]), [['latest.log', 0], ['2026-12-30-1.log.gz', 5]]);
  assert.equal((await logs.search(root, { only: 'error', log: 'latest.log' })).found.length, 1);
  assert.deepEqual((await logs.problems(root)).map((one) => [one.level, one.count]), [['error', 2], ['warn', 1]]);
  assert.deepEqual(await logs.around(root, '../x', 0), []);
});

test('the lag finder says what to do', () => {
  const found = lag.parse(['Cubora lag: {"version":1,"seconds":10,"ticks":120,"tps":12,"average":80,"worst":300,"slow":100,"players":2,"cleaning":10,"memory":40,"plugins":[{"name":"Shop","share":60,"ms":48}],"parts":[{"name":"creatures","share":30,"ms":24}],"places":[]}']);
  const { state, tips } = lag.advise(found);
  assert.equal(state, 'slow');
  assert.match(tips[0].title, /Shop/);
  assert.match(tips[1].title, /Creatures/);
  assert.equal(lag.parse([]), null);
});
