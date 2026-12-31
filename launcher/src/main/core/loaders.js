'use strict';

/**
 * Fabric, NeoForge and Forge: Minecraft servers that run mods. Which versions there are, and setting one up. Each has an
 * installer of its own, which fetches Minecraft from Mojang and puts everything into the server's folder. Paper plugins,
 * and so Cubora, do not run on them.
 */

const fs = require('node:fs');
const path = require('node:path');
const sources = require('./sources');
const { OLDEST, compareVersions } = require('./paper');
const { UserError, download, getJson, request } = require('./net');
const { run } = require('./run');
const { withZip } = require('./zip');

const INSTALL_MS = 20 * 60_000;
const TRIES = 3;
const VERSION = /^\d+(\.\d+)+$/;
const newestFirst = (a, b) => compareVersions(b, a);
/** Only the numbers: "21.1.90-beta" counts as 21.1.90. */
const numbers = (text) => text.replace(/[-+].*$/, '');

/** The Minecraft a NeoForge is for. 21.1.90 is for 1.21.1, 21.0.5 for 1.21, and since Minecraft 26 it is written out: 26.1.2.7. */
function neoMinecraft(build) {
  const parts = numbers(build).split('.');
  if (parts.some((part) => !/^\d+$/.test(part))) return null;
  const [major, minor, patch] = parts;
  if (parts.length === 3) return minor === '0' ? `1.${major}` : `1.${major}.${minor}`;
  return parts.length === 4 ? [major, minor, ...(patch === '0' ? [] : [patch])].join('.') : null;
}

/* For each: `builds()` resolves Minecraft version -> { build, early }, newest build only; `early` is one that is not finished. */
const LOADERS = {
  fabric: {
    name: 'Fabric',
    async builds() {
      const [games, loaders] = await Promise.all([getJson(`${sources.fabric}/versions/game`), getJson(`${sources.fabric}/versions/loader`)]);
      const build = (loaders.find((one) => one.stable) || loaders[0])?.version;
      return new Map(build ? games.filter((one) => one.stable).map((one) => [one.version, { build, early: false }]) : []);
    },
    async installer() {
      const all = await getJson(`${sources.fabric}/versions/installer`);
      const { version } = all.find((one) => one.stable) || all[0];
      return `${sources.fabricMaven}/net/fabricmc/fabric-installer/${version}/fabric-installer-${version}.jar`;
    },
    args: (minecraft, build, folder) => ['server', '-mcversion', minecraft, '-loader', build, '-downloadMinecraft', '-dir', folder],
  },
  neoforge: {
    name: 'NeoForge',
    async builds() {
      const { versions } = await getJson(`${sources.neoforge}/api/maven/versions/releases/net/neoforged/neoforge`);
      const found = new Map();
      for (const build of versions) {
        const minecraft = neoMinecraft(build);
        if (!minecraft || /snapshot|alpha/i.test(build)) continue;
        const early = /beta/i.test(build);
        const before = found.get(minecraft);
        // A finished one goes before any beta.
        const better = !before || (before.early !== early ? before.early : compareVersions(numbers(build), numbers(before.build)) > 0);
        if (better) found.set(minecraft, { build, early });
      }
      return found;
    },
    installer: (minecraft, build) => `${sources.neoforge}/releases/net/neoforged/neoforge/${build}/neoforge-${build}-installer.jar`,
    args: (minecraft, build, folder) => ['--installServer', folder],
    library: (minecraft, build) => path.join('libraries', 'net', 'neoforged', 'neoforge', build),
  },
  forge: {
    name: 'Forge',
    async builds() {
      const { promos } = await getJson(sources.forgeVersions);
      const found = new Map();
      for (const [key, build] of Object.entries(promos)) {
        const [, minecraft, kind] = /^([\d.]+)-(recommended|latest)$/.exec(key) || [];
        if (minecraft && (kind === 'recommended' || !found.has(minecraft))) found.set(minecraft, { build, early: false, advised: kind === 'recommended' });
      }
      return found;
    },
    installer: (minecraft, build) => `${sources.forge}/net/minecraftforge/forge/${minecraft}-${build}/forge-${minecraft}-${build}-installer.jar`,
    args: (minecraft, build, folder) => ['--installServer', folder],
    library: (minecraft, build) => path.join('libraries', 'net', 'minecraftforge', 'forge', `${minecraft}-${build}`),
  },
};

const list = Object.entries(LOADERS).map(([id, { name }]) => ({ id, name }));

function find(id) {
  if (!Object.hasOwn(LOADERS, id)) throw new UserError('Unknown setting.');
  return LOADERS[id];
}

async function builds(id) {
  const all = await find(id).builds();
  return new Map([...all].filter(([version]) => VERSION.test(version) && compareVersions(version, OLDEST) >= 0));
}

/** The Minecraft versions to choose from, like paper.listVersions. */
async function listVersions(id) {
  const all = await builds(id);
  const versions = [...all.keys()].sort(newestFirst);
  const early = versions.filter((version) => all.get(version).early);
  const finished = versions.filter((version) => !early.includes(version));
  return { versions, early, recommended: finished.find((version) => all.get(version).advised) || finished[0] || versions[0] };
}

async function newestBuild(id, minecraft) {
  const found = (await builds(id)).get(minecraft);
  if (!found) throw new UserError(`${find(id).name} has no version for Minecraft ${minecraft}.`);
  return found.build;
}

/** Which Java this Minecraft needs, as Mojang says. */
async function javaMinimum(minecraft) {
  const { versions } = await getJson(sources.mojangVersions);
  const one = versions.find((each) => each.id === minecraft);
  if (!one) throw new UserError('That is not a Minecraft version.');
  return (await getJson(one.url)).javaVersion?.majorVersion || 21;
}

async function checksumOf(url) {
  const answer = await request(`${url}.sha256`, { signal: AbortSignal.timeout(30_000) });
  if (!answer.ok) throw new UserError(`${new URL(url).host} answered with an error (${answer.status}). Try again in a few minutes.`);
  return (await answer.text()).trim().split(/\s/)[0];
}

/** What Java is started with, found in what the installer made. Null when something is missing. */
function launchOf(id, minecraft, build, serverDir, windows = process.platform === 'win32') {
  const there = (...parts) => fs.existsSync(path.join(serverDir, ...parts));
  if (!there('libraries')) return null;
  if (id === 'fabric') return there('fabric-server-launch.jar') && there('server.jar') ? ['-jar', 'fabric-server-launch.jar'] : null;
  const file = path.join(find(id).library(minecraft, build), windows ? 'win_args.txt' : 'unix_args.txt');
  if (there(file)) return [`@${file.split(path.sep).join('/')}`];
  const shim = `forge-${minecraft}-${build}-shim.jar`;
  return id === 'forge' && there(shim) ? ['-jar', shim] : null;
}

/** Whether what `installed` (the answer of install) names is still in the folder. */
const isThere = (installed, serverDir) => Boolean(launchOf(installed.loader, installed.version, installed.build, serverDir));

/** Lets an installer work. It gives up when one of its hundred files does not come. What did come stays, so the next try is short. */
async function work(loader, java, args, { cwd, signal }) {
  for (let left = TRIES; ; left--) {
    try {
      await run(java, args, { cwd, signal, timeout: INSTALL_MS });
      return;
    } catch (error) {
      if (signal?.aborted) throw new UserError('Cancelled.');
      if (left <= 1) throw new UserError(`${loader.name} could not be installed. Check your internet connection and the free disk space, then try again.`, { cause: error });
    }
  }
}

/** NeoForge or Forge for a player's own Minecraft in `folder`. Resolves with the name of the version it makes there. */
async function installClient(id, minecraft, build, folder, { java, cache, signal, onProgress }) {
  const loader = find(id);
  const url = loader.installer(minecraft, build);
  const jar = path.join(cache, path.basename(url));
  await download(url, jar, { sha256: await checksumOf(url), signal, onProgress });
  onProgress?.(0, 0);
  const { version } = withZip(jar, (entry) => JSON.parse(entry('install_profile.json')));
  const made = () => /^[\w.+-]+$/.test(version) && fs.existsSync(path.join(folder, 'versions', version, `${version}.json`));
  // What an installer says it did is written where it stands.
  if (!made()) await work(loader, java, ['-jar', jar, '--installClient', folder], { cwd: cache, signal });
  if (!made()) throw new UserError(`${loader.name} could not be installed. Check your internet connection and the free disk space, then try again.`);
  return version;
}

/** Downloads the installer and lets it work. `build` keeps to the one a server had. */
async function install(id, minecraft, serverDir, { java, cache, build = null, signal, onProgress }) {
  const loader = find(id);
  if (!VERSION.test(minecraft)) throw new UserError('That is not a Minecraft version.');
  const wanted = build || await newestBuild(id, minecraft);
  const url = await loader.installer(minecraft, wanted);
  const jar = path.join(cache, path.basename(url));
  await download(url, jar, { sha256: await checksumOf(url), signal, onProgress });
  onProgress?.(0, 0); // how far the installer is, nobody knows
  await work(loader, java, ['-jar', jar, ...loader.args(minecraft, wanted, serverDir)], { cwd: serverDir, signal });
  const launch = launchOf(id, minecraft, wanted, serverDir);
  if (!launch) throw new UserError(`${loader.name} could not be installed. Check your internet connection and the free disk space, then try again.`);
  await fs.promises.rm(path.join(serverDir, `${path.basename(url)}.log`), { force: true });
  return { loader: id, version: minecraft, build: wanted, launch, flags: [], javaMinimum: await javaMinimum(minecraft) };
}

module.exports = { find, install, installClient, isThere, javaMinimum, launchOf, list, listVersions, neoMinecraft, newestBuild };
