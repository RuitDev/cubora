'use strict';

/* "Playing Cubora" on the Discord profile of whoever has the launcher open (Discord Rich Presence). */

const net = require('node:net');
const path = require('node:path');

/** The public id of the Discord application named Cubora. */
const APP_ID = '1586747649015414869';
/** The picture beside the status. Discord fetches it itself. */
const ICON = 'https://raw.githubusercontent.com/RuitDev/cubora/main/launcher/src/renderer/icon.png';

const sockets = () => Array.from({ length: 10 }, (_, i) => (process.platform === 'win32'
  ? `\\\\?\\pipe\\discord-ipc-${i}`
  : path.join(process.env.XDG_RUNTIME_DIR || process.env.TMPDIR || '/tmp', `discord-ipc-${i}`)));

function frame(op, data) {
  const body = Buffer.from(JSON.stringify(data));
  const head = Buffer.alloc(8);
  head.writeInt32LE(op, 0);
  head.writeInt32LE(body.length, 4);
  return Buffer.concat([head, body]);
}

const activity = (since) => ({
  details: 'Playing Minecraft with Cubora',
  timestamps: { start: since },
  assets: { large_image: ICON, large_text: 'Cubora' },
  buttons: [{ label: 'Get Cubora', url: 'https://github.com/RuitDev/cubora' }],
});

/** Keeps the status up while the launcher runs; Discord may be opened later or closed. Returns how to stop. */
function start({ id = APP_ID, paths = sockets(), retryMs = 60_000 } = {}) {
  if (!id) return () => {};
  const since = Date.now();
  let socket = null;
  let timer = null;
  let stopped = false;
  const connect = (i = 0) => {
    if (stopped) return;
    if (i >= paths.length) {
      timer = setTimeout(connect, retryMs);
      timer.unref?.();
      return;
    }
    let open = false;
    socket = net.createConnection(paths[i], () => {
      open = true;
      socket.write(frame(0, { v: 1, client_id: id }));
      socket.once('data', () => socket.write(frame(1, { cmd: 'SET_ACTIVITY', args: { pid: process.pid, activity: activity(since) }, nonce: String(since) })));
    });
    socket.on('error', () => {});
    socket.on('data', () => {});
    socket.on('close', () => connect(open ? paths.length : i + 1));
  };
  connect();
  return () => {
    stopped = true;
    clearTimeout(timer);
    socket?.destroy();
  };
}

module.exports = { start, frame };
