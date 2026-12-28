'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { test } = require('node:test');
const anticheat = require('../src/main/core/anticheat');
const gear = require('../src/main/core/gear');
const worlds = require('../src/main/core/worlds');

test('waits grow in larger and larger steps, from ten minutes to day 14', () => {
  assert.deepEqual(gear.WAITS.slice(0, 7), [10, 20, 30, 45, 60, 120, 180]);
  assert.equal(gear.WAITS.at(-1), 13 * 24 * 60);
  assert.ok(gear.WAITS.every((one, i) => !i || one > gear.WAITS[i - 1]));
  for (const { advised } of gear.STAGES) assert.ok(advised === null || gear.WAITS.includes(advised));
});

test('the enchantments are the same as in the plugin', () => {
  const source = fs.readFileSync(path.join(__dirname, '../../plugin/src/main/java/com/mcserver/discordbot/game/unlock/GearLimits.java'), 'utf8');
  const theirs = [...source.matchAll(/new Enchant\("(\w+)", "([^"]+)", (\d)\)/g)].map(([, id, name, max]) => [id.replace('_', '-'), name, Number(max)]);
  assert.deepEqual(gear.ENCHANTS.map(({ id, name, max }) => [id, name, max]), theirs);
});

test('Crystal SMP gets the limits only when the setup asks for it', () => {
  assert.deepEqual(worlds.check({ kind: 'crystal', name: 'C', features: ['unlocks', 'gearlimits'] }).features, ['unlocks', 'gearlimits']);
  assert.equal(worlds.check({ kind: 'survival', name: 'S', features: ['unlocks'] }).features, undefined);
});

test('ores are hidden from X-ray in a new and in an existing Paper file', () => {
  const folder = fs.mkdtempSync(path.join(os.tmpdir(), 'cubora-anticheat-'));
  const file = path.join(folder, anticheat.CONFIG);
  anticheat.hideOres(folder, false);
  assert.ok(!fs.existsSync(file));
  anticheat.hideOres(folder, true);
  assert.equal(fs.readFileSync(file, 'utf8').trim(), 'anticheat:\n  anti-xray:\n    enabled: true');
  fs.writeFileSync(file, '_version: 31\nanticheat:\n  anti-xray:\n    enabled: true\n    engine-mode: 1\nchunks:\n  x: 1\n');
  anticheat.hideOres(folder, false);
  assert.match(fs.readFileSync(file, 'utf8'), /anti-xray:\n {4}enabled: false\n {4}engine-mode: 1\nchunks:/);
});
