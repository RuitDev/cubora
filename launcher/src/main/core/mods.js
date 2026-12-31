'use strict';

/** The mods of a Fabric, NeoForge or Forge server: what a jar says about itself, and its mods folder. */

const path = require('node:path');
const loaders = require('./loaders');
const { compareVersions } = require('./paper');
const { jarFolder } = require('./jar-folder');
const { UserError } = require('./net');
const { withZip } = require('./zip');

const FABRIC = 'fabric.mod.json';
const NEOFORGE = 'META-INF/neoforge.mods.toml';
const FORGE = 'META-INF/mods.toml';
/* What the server itself brings. */
const BUILT_IN = ['minecraft', 'java', 'fabricloader', 'fabric-loader', 'neoforge', 'forge'];

/** Mod makers put real line breaks into their texts, which JSON does not allow. */
// eslint-disable-next-line no-control-regex
const looseJson = (text) => JSON.parse(text.replace(/^\uFEFF/, '').replace(/[\u0000-\u001f]/g, ' '));

function fromFabric(text) {
  const { id, name, version, depends = {}, provides = [], jars = [], environment } = looseJson(text);
  // Fabric API is one download made of many small parts, and mods name either.
  const asked = [...new Set(Object.keys(depends).filter((one) => !BUILT_IN.includes(one)).map((one) => (/^fabric(-|$)/.test(one) && !/^fabric-language/.test(one) ? 'fabric-api' : one)))];
  // What a mod carries inside itself is not missing, and only its file name is known.
  const inside = jars.map((one) => path.posix.basename(String(one?.file)));
  const depend = asked.filter((one) => (one === 'fabric-api' ? !inside.some((file) => file.startsWith('fabric-')) : !inside.length));
  return { key: String(id), name: String(name || id), version: String(version || ''), depend, holds: provides.map(String), client: environment === 'client', server: environment === 'server' };
}

/** The few lines of a mods.toml the launcher needs: the first mod, and what the file asks for. */
function fromToml(text) {
  const lines = text.split(/\r?\n/).map((line) => line.replace(/^\s*#.*$/, '').trim());
  const parts = [];
  for (const line of lines) {
    const head = /^\[\[\s*([^\]]+?)\s*\]\]/.exec(line);
    if (head) parts.push({ of: head[1].replace(/"/g, '') });
    const value = /^([A-Za-z_]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|(true|false))/.exec(line);
    if (value && parts.length) parts.at(-1)[value[1]] ??= value[2] ?? value[3] ?? value[4];
  }
  const mods = parts.filter((part) => part.of === 'mods');
  const [mod] = mods;
  if (!mod?.modId) return null;
  const needs = parts.filter((part) => part.of === `dependencies.${mod.modId}` && part.modId && (part.type ? part.type.toLowerCase() === 'required' : part.mandatory === 'true') && part.side?.toUpperCase() !== 'CLIENT');
  return {
    key: mod.modId, name: mod.displayName || mod.modId, version: /\$\{/.test(mod.version || '') ? '' : mod.version || '',
    depend: needs.map((part) => part.modId).filter((one) => !BUILT_IN.includes(one)), holds: mods.slice(1).map((one) => one.modId),
    minecraft: needs.find((part) => part.modId === 'minecraft')?.versionRange,
  };
}

/** Which loaders this jar is made for, with what it says for the one asked about. */
function inspect(file, loader) {
  const name = path.basename(file);
  let found;
  try {
    found = withZip(file, (entry) => ({ fabric: entry(FABRIC), neoforge: entry(NEOFORGE), forge: entry(FORGE), inside: entry('META-INF/jarjar/metadata.json'), plugin: entry('plugin.yml') ?? entry('paper-plugin.yml') }));
  } catch (error) {
    throw new UserError(`${name} is damaged or not a mod file.`, { cause: error });
  }
  const made = ['fabric', 'neoforge', 'forge'].filter((one) => found[one]);
  // Until Minecraft 1.20.4 mods for NeoForge used the file of Forge.
  const own = found[loader] || (loader === 'neoforge' ? found.forge : null);
  if (!made.length) throw new UserError(found.plugin ? `${name} is a plugin, and this server takes mods.` : `${name} is not a mod.`);
  if (!own) throw new UserError(`${name} is made for ${made.map((one) => loaders.find(one).name).join(' and ')}, but this server runs ${loaders.find(loader).name}.`);
  let info = null;
  try {
    info = loader === 'fabric' ? fromFabric(own) : fromToml(own);
  } catch { /* told below */ }
  if (!info?.key) return { key: name.toLowerCase(), name: name.replace(/\.jar(\.off)?$/i, ''), version: '', depend: [], holds: [] };
  return found.inside ? { ...info, depend: [] } : info; // it may carry them inside itself
}

/** What a mod says about itself, or nothing for one that can't be read. */
function about(file, loader) {
  try {
    return inspect(file, loader);
  } catch {
    return {};
  }
}

/** Whether a Maven range such as [1.21.1,1.22) leaves this version out. What can't be read leaves nothing out. */
function leavesOut(range, minecraft) {
  const [, open, from, comma, to, close] = /^([[(])\s*([\d.]*)\s*(,?)\s*([\d.]*)\s*([\])])$/.exec(range || '') || [];
  if (!open) return false;
  if (!comma) return Boolean(from) && compareVersions(minecraft, from) !== 0;
  const low = from ? compareVersions(minecraft, from) : 1;
  const high = to ? compareVersions(minecraft, to) : -1;
  return low < 0 || (low === 0 && open === '(') || high > 0 || (high === 0 && close === ')');
}

/** The mods folder of a server with this loader, with the same functions as for plugins. */
const folderFor = (loader) => jarFolder({
  what: 'mod',
  inspect: (file) => inspect(file, loader),
  problems: (info, minecraft) => [
    info.client && 'It only works in the players’ own game. The server leaves it out.',
    leavesOut(info.minecraft, minecraft) && `It is made for another Minecraft. This server has ${minecraft}.`,
  ].filter(Boolean),
  missing: (one, active) => one.depend.filter((id) => !active.has(id)),
});

module.exports = { about, folderFor, inspect, leavesOut };
