'use strict';

/**
 * Anti-cheat as one switch: GrimAC, a free and open plugin that notices flying, speed and reach, and Paper's own way of
 * hiding ores from X-ray.
 */

const fs = require('node:fs');
const path = require('node:path');
const modrinth = require('./modrinth');
const plugins = require('./plugins');
const { get, set } = require('./bedrock');

const PROJECT = 'LJNGWSvH'; // GrimAC on modrinth.com
const NAME = 'GrimAC';
const CONFIG = path.join('config', 'paper-world-defaults.yml');
const XRAY = ['anticheat', 'anti-xray', 'enabled'];

const isGrim = (one) => one.name.toLowerCase() === NAME.toLowerCase();

const installed = (serverDir, minecraft) => plugins.list(path.join(serverDir, 'plugins'), minecraft).find(isGrim) || null;

const fetchAll = (minecraft, folder, options) => modrinth.fetchPlugin(PROJECT, minecraft, folder, options);

/** Paper fills in the rest of the file when it starts, also when it was not there. */
function hideOres(serverDir, on) {
  const file = path.join(serverDir, CONFIG);
  const text = fs.existsSync(file) ? fs.readFileSync(file, 'utf8') : '';
  if ((get(text, XRAY) === 'true') === on) return;
  fs.mkdirSync(path.dirname(file), { recursive: true });
  fs.writeFileSync(`${file}.tmp`, set(text, XRAY, String(on)));
  fs.renameSync(`${file}.tmp`, file);
}

module.exports = { CONFIG, NAME, fetchAll, hideOres, installed };
