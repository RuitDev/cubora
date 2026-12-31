'use strict';

const assert = require('node:assert/strict');
const { EventEmitter } = require('node:events');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { test } = require('node:test');
const { ASK, SoundTurns, lock, unlock } = require('../src/main/core/sound-turns');
const { UserError } = require('../src/main/core/net');

/** A server and a launcher as the turns see them, and a tunnel that is only this computer. */
function world({ friendsRecord = true } = {}) {
  const launcher = Object.assign(new EventEmitter(), { preferences: () => ({ friendsRecord }) });
  const server = { typed: [], made: [], command(line) { this.typed.push(line); }, async makeSound(id, samples, turn) { this.made.push([id, samples.length, turn]); } };
  const folder = fs.mkdtempSync(path.join(os.tmpdir(), 'turns-'));
  const turns = new SoundTurns({ launcher, folder, original: async (id) => Buffer.from(`ogg of ${id}`) });
  const say = (kind, text) => launcher.emit('sound-turn', server, kind, text);
  const pretend = (url) => { turns.remote.stop(); Object.assign(turns.remote, { state: 'on', url }); };
  return { launcher, server, turns, say, pretend };
}

async function open(one) {
  one.say('challenge', 'on');
  one.turns.remote.start = () => {}; // no tunnel from a test
  if (!one.turns.server.listening) await new Promise((resolve) => { one.turns.server.once('listening', resolve); });
  one.pretend('https://some-words.trycloudflare.com');
  const at = `http://127.0.0.1:${one.turns.server.address().port}/record`;
  return async (key, what, bytes = Buffer.alloc(0)) => {
    const response = await fetch(at, { method: 'POST', body: lock(Buffer.concat([Buffer.from([what]), bytes]), key) });
    return { status: response.status, body: response.ok && Buffer.from(unlock(Buffer.from(await response.arrayBuffer()), key)) };
  };
}

test('a friend records through the link, once', async () => {
  const one = world();
  const ask = await open(one);
  one.say('turn', '7 pig');
  assert.equal(one.server.typed.pop(), 'sounds turn 7 web');
  one.say('drawn', '7 Korte pig 90 web');
  const [, number, name, key64] = /^sounds link (\d+) https:\/\/ruitdev\.github\.io\/cubora\/phone\/record\.html#([a-z-]+)\.(.{43})$/.exec(one.server.typed.pop());
  assert.deepEqual([number, name], ['7', 'some-words']);
  const key = new Uint8Array(Buffer.from(key64, 'base64url'));

  const look = JSON.parse((await ask(key, ASK.look)).body);
  assert.equal(look.player, 'Korte');
  assert.ok(look.left > 80_000 && look.sound.name);
  assert.equal(String((await ask(key, ASK.original)).body), 'ogg of pig');
  assert.equal((await ask(new Uint8Array(32), ASK.look)).status, 403);

  one.server.makeSound = async () => { throw new UserError('There was nothing to hear.'); };
  assert.deepEqual(JSON.parse((await ask(key, ASK.sound, Buffer.alloc(8))).body), { error: 'There was nothing to hear.' });
  delete one.server.makeSound;
  one.server.makeSound = async (id, samples, turn) => { one.server.made.push([id, samples[0], turn]); };
  const loud = Buffer.alloc(4);
  loud.writeInt16LE(-16384);
  assert.deepEqual(JSON.parse((await ask(key, ASK.sound, loud)).body), { done: true });
  assert.deepEqual(one.server.made, [['pig', -0.5, 7]]);
  assert.equal((await ask(key, ASK.sound, loud)).status, 403, 'the link is used up');
  one.say('challenge', 'off');
  assert.equal(one.turns.remote, null);
});

test('the link is worthless once the turn is over', async () => {
  const one = world();
  const ask = await open(one);
  one.say('drawn', '3 Korte cow 90 web');
  const key = new Uint8Array(Buffer.from(one.server.typed.pop().split('.').at(-1), 'base64url'));
  one.say('over', '2');
  assert.equal((await ask(key, ASK.look)).status, 200);
  one.say('over', '3');
  assert.equal((await ask(key, ASK.look)).status, 403);
  one.turns.close();
});

test('the player at this computer records in the window', async () => {
  const one = world({ friendsRecord: false });
  const shown = [];
  one.turns.on('turn', (turn) => shown.push(turn));
  one.say('challenge', 'on');
  assert.equal(one.turns.remote, null, 'no tunnel when friends may not');
  one.say('turn', '1 pig');
  assert.equal(one.server.typed.pop(), 'sounds turn 1 here');
  one.say('drawn', '1 Alma pig 90 here');
  assert.equal(shown.at(-1).sound.id, 'pig');
  await assert.rejects(one.turns.answerHere(5, new Float32Array(3)), /over/);
  await one.turns.answerHere(1, new Float32Array(3));
  assert.deepEqual(one.server.made, [['pig', 3, 1]]);
  assert.equal(shown.at(-1), null);
  one.say('drawn', '2 Alma cow 90 here');
  await one.turns.answerHere(2, null);
  assert.equal(one.server.typed.pop(), 'sounds pass 2');
});

test('somebody records a sound while the game goes on', async () => {
  const one = world();
  one.say('wish', '100000001 Korte pig 300');
  assert.deepEqual(one.server.typed, [], 'waits until the way in is open');
  one.turns.remote.start = () => {};
  if (!one.turns.server.listening) await new Promise((resolve) => { one.turns.server.once('listening', resolve); });
  one.pretend('https://some-words.trycloudflare.com');
  one.turns.remote.emit('changed');
  one.turns.remote.emit('changed');
  assert.equal(one.server.typed.length, 1);
  const key = new Uint8Array(Buffer.from(/^sounds link 100000001 .*\.(.{43})$/.exec(one.server.typed[0])[1], 'base64url'));
  const at = `http://127.0.0.1:${one.turns.server.address().port}/record`;
  const send = (what, bytes = Buffer.alloc(0)) => fetch(at, { method: 'POST', body: lock(Buffer.concat([Buffer.from([what]), bytes]), key) });
  assert.equal((await send(ASK.look)).status, 200);
  assert.equal((await send(ASK.sound, Buffer.alloc(8))).status, 200);
  assert.deepEqual(one.server.made, [['pig', 4, 100000001]]);
  assert.equal((await send(ASK.look)).status, 403);
  one.turns.close();

  const closed = world({ friendsRecord: false });
  closed.say('wish', '100000002 Korte pig 300');
  assert.deepEqual(closed.server.typed, ['sounds pass 100000002 off']);
});
