'use strict';

/**
 * A map of the world in a web browser, for anybody with the link: the plugin BlueMap (from Modrinth) draws it, and a
 * quick tunnel of Cloudflare (remote.js) leads there, so no router setting, account or domain is needed. The address is
 * a new one at every start. Off until the owner switches it on.
 */

const fs = require('node:fs');
const path = require('node:path');
const { Remote, ensureProgram } = require('./remote');
const { request } = require('./net');

const PLUGIN = 'BlueMap';

/** Two servers that run at once have different game ports, so their maps get different ones too. */
const mapPort = (gamePort) => 8100 + ((((gamePort - 25565) % 1000) + 1000) % 1000);

const set = (text, key, value) => {
  const line = new RegExp(`^[ \\t]*${key}[ \\t]*[:=].*$`, 'm');
  return line.test(text) ? text.replace(line, () => `${key}: ${value}`) : `${text}${text && !text.endsWith('\n') ? '\n' : ''}${key}: ${value}\n`;
};

/** The few lines of BlueMap's settings that matter here; what else is in the files stays. */
function configure(serverDir, gamePort) {
  const folder = path.join(serverDir, 'plugins', PLUGIN);
  fs.mkdirSync(folder, { recursive: true });
  const change = (name, values) => {
    const file = path.join(folder, name);
    const before = fs.existsSync(file) ? fs.readFileSync(file, 'utf8') : '';
    fs.writeFileSync(file, Object.entries(values).reduce((text, [key, value]) => set(text, key, value), before));
  };
  // accept-download: BlueMap gets Minecraft's textures from Mojang. The owner agreed when switching the map on.
  change('core.conf', { 'accept-download': true, metrics: false });
  // Only this computer and the tunnel reach it, not the rest of the network.
  change('webserver.conf', { ip: '"127.0.0.1"', port: mapPort(gamePort) });
}

/** Whether a map is behind the address, seen from outside. */
async function answers(url) {
  try {
    return (await request(url, { signal: AbortSignal.timeout(20_000) })).ok;
  } catch {
    return false;
  }
}

/** The way in from outside. `folder` is this server's own, `programs` where the Cloudflare program is kept. */
const tunnel = (folder, programs) => {
  fs.mkdirSync(folder, { recursive: true });
  return new Remote({ folder, key: new Uint8Array(32), seal: () => '', tell: async () => {}, reach: answers, program: (_, options) => ensureProgram(programs, options) });
};

module.exports = { PLUGIN, configure, mapPort, tunnel };
