'use strict';

const test = require('node:test');
const assert = require('node:assert');
const net = require('node:net');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const presence = require('../src/main/core/presence');

test('is up only while the window is in front', async () => {
  let up = 0;
  const update = presence.follow({ begin: () => { up += 1; return () => { up -= 1; }; }, awayMs: 5 });
  update(true, true, true);
  update(true, true, true);
  assert.strictEqual(up, 1);
  update(true, true, false);
  assert.strictEqual(up, 1);
  await new Promise((resolve) => setTimeout(resolve, 20));
  assert.strictEqual(up, 0);
  update(true, true, true);
  update(true, false, false);
  assert.strictEqual(up, 0);
  update(false, true, true);
  assert.strictEqual(up, 0);
});

test('tells Discord the status after the handshake', { skip: process.platform === 'win32' }, async () => {
  const folder = fs.mkdtempSync(path.join(os.tmpdir(), 'rpc-'));
  const file = path.join(folder, 'discord-ipc-1');
  const got = [];
  let stop = () => {};
  const server = net.createServer((socket) => socket.on('data', (data) => {
    got.push({ op: data.readInt32LE(0), body: JSON.parse(data.subarray(8).toString()) });
    if (got.length === 1) socket.write(presence.frame(1, { evt: 'READY' }));
  }));
  await new Promise((resolve) => server.listen(file, resolve));
  stop = presence.start({ id: '123', paths: [path.join(folder, 'discord-ipc-0'), file] });
  while (got.length < 2) await new Promise((resolve) => setTimeout(resolve, 10));
  stop();
  server.close();
  fs.rmSync(folder, { recursive: true, force: true });
  assert.deepStrictEqual(got[0], { op: 0, body: { v: 1, client_id: '123' } });
  assert.strictEqual(got[1].body.cmd, 'SET_ACTIVITY');
  assert.match(got[1].body.args.activity.assets.large_image, /^https:.*icon\.png$/);
});
