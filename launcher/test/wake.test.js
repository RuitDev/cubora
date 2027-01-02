'use strict';
const assert = require('node:assert/strict');
const { test } = require('node:test');
const { WakeBot } = require('../src/main/core/wake-bot');

test('offers /wake while asleep, wakes on it, and takes it away again', async () => {
  const calls = [];
  const woke = [];
  let socket;
  class Socket {
    constructor() { socket = this; this.readyState = 1; this.on = {}; }
    addEventListener(name, run) { this.on[name] = run; }
    send() {}
    close() {}
  }
  const bot = new WakeBot({ token: 't', app: '1', Socket, tell: () => {}, wake: (name) => { woke.push(name); return 'waking'; },
    call: async (token, path, { method, body }) => { calls.push({ method, path, body }); return { id: '9' }; } });
  await bot.hear('READY', { guilds: [{ id: '2' }] });
  assert.equal(calls[0].body.name, 'wake');
  await bot.hear('INTERACTION_CREATE', { type: 2, id: '3', token: 'x', guild_id: '2', member: { nick: 'Sam' }, data: { name: 'wake' } });
  assert.deepEqual(woke, ['Sam']);
  assert.equal(calls[1].body.data.content, 'waking');
  await bot.hear('INTERACTION_CREATE', { type: 2, id: '4', token: 'x', guild_id: '2', data: { name: 'online' } });
  assert.equal(woke.length, 1);
  await bot.close();
  assert.deepEqual(calls.at(-1), { method: 'DELETE', path: '/applications/1/guilds/2/commands/9', body: undefined });
  assert.ok(socket);
});
