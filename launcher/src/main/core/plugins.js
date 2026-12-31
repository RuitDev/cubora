'use strict';

/** The plugins of one server: what a jar says about itself, and its plugins folder. For mods see mods.js. */

const path = require('node:path');
const oldName = require('./old-name');
const paper = require('./paper');
const { jarFolder } = require('./jar-folder');
const { UserError } = require('./net');
const { withZip } = require('./zip');

const OURS = /^cubora$/i;

const unquote = (text) => text.trim().replace(/^(["'])(.*)\1$/, '$2');

/** The few lines of plugin.yml the launcher needs. */
function describe(yml) {
  const value = (key) => {
    const found = new RegExp(`^${key}[ \\t]*:[ \\t]*([^\\r\\n#]*)`, 'm').exec(yml)?.[1];
    return found ? unquote(found) : '';
  };
  const inline = /^depend[ \t]*:[ \t]*\[([^\]]*)\]/m.exec(yml)?.[1];
  const block = /^depend[ \t]*:[ \t]*\r?\n((?:[ \t]*-[^\r\n]*\r?\n?)+)/m.exec(yml)?.[1];
  const depend = (inline ? inline.split(',') : block ? block.split('\n').map((line) => line.replace(/^\s*-/, '')) : [])
    .map(unquote).filter(Boolean);
  return { name: value('name'), version: value('version'), api: value('api-version'), depend };
}

/** What a jar says about itself. Throws with words for the user when it is not a Paper plugin. */
function inspect(file) {
  let found;
  try {
    found = withZip(file, (entry) => ({ yml: entry('paper-plugin.yml') ?? entry('plugin.yml'), mod: entry('fabric.mod.json') ?? entry('META-INF/mods.toml') ?? entry('META-INF/neoforge.mods.toml') }));
  } catch (error) {
    throw new UserError(`${path.basename(file)} is damaged or not a plugin file.`, { cause: error });
  }
  const info = found.yml && describe(found.yml);
  if (!info?.name) {
    throw new UserError(found.mod
      ? `${path.basename(file)} is a mod, and this server takes plugins. For mods, set up another server and choose Mods.`
      : `${path.basename(file)} is not a plugin for Paper.`);
  }
  return info;
}

/** The plugin is made for a newer Minecraft than this server runs. */
const tooNew = (info, minecraft) => /^\d+(\.\d+)+$/.test(info.api) && paper.compareVersions(info.api, minecraft) > 0;

module.exports = {
  describe,
  inspect,
  ...jarFolder({
    what: 'plugin',
    inspect,
    problems: (info, minecraft) => (tooNew(info, minecraft) ? [`Made for Minecraft ${info.api} or newer, this server has ${minecraft}.`] : []),
    missing: (one, active) => one.depend.filter((name) => !active.has(name.toLowerCase())),
    isOurs: (one) => OURS.test(one.name) || oldName.IS_JAR.test(one.file),
    ours: { change: 'Cubora itself can not be changed here.', add: 'Cubora is already installed. It is updated under Server settings, Updates.' },
  }),
};
