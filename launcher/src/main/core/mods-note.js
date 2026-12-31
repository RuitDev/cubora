'use strict';

/** What friends need to have the same mods as a server, small enough for the note in its picture (icon-note.js). */

const crypto = require('node:crypto');
const { ROOM } = require('./icon-note');
const { checkProgram } = require('./modpack');

const LOADERS = ['fabric', 'neoforge', 'forge'];
const LETTERS = '0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz';
const ID_BYTES = 6;
const MOST_NAMES = 200; // bytes for the names of what Modrinth does not have

/** Ids of Modrinth are 8 letters and digits; as a number they take 6 bytes. */
function packId(id) {
  let value = 0;
  for (const letter of id) value = value * 62 + LETTERS.indexOf(letter);
  const out = Buffer.alloc(ID_BYTES);
  out.writeUIntBE(value, 0, ID_BYTES);
  return out;
}

function readId(bytes, at) {
  let value = bytes.readUIntBE(at, ID_BYTES);
  let id = '';
  for (let i = 0; i < 8; i++) {
    id = LETTERS[value % 62] + id;
    value = Math.floor(value / 62);
  }
  return id;
}

const isId = (id) => /^[0-9A-Za-z]{8}$/.test(id || '');
/** Which mod of the pack is meant, by the name of its file. */
const markOf = (name) => crypto.createHash('sha1').update(name).digest('hex').slice(0, 8);

const text = (value) => {
  const bytes = Buffer.from(value, 'utf8');
  return Buffer.concat([Buffer.from([bytes.length]), bytes]);
};

/**
 * @param {{ loader: string, minecraft: string, build: string, pack: string | null, mods: string[], without: string[], missing: string[] }} told
 *   `pack` and `mods` are versions on Modrinth, `without` the marks of mods of the pack the server does not have, and
 *   `missing` names of mods that Modrinth does not have. Whatever does not fit is counted as missing.
 */
function write({ loader, minecraft, build, pack, mods, without, missing }) {
  const head = Buffer.concat([Buffer.from([LOADERS.indexOf(loader)]), text(minecraft), text(build), isId(pack) ? packId(pack) : Buffer.alloc(ID_BYTES, 0xff)]);
  const gone = without.slice(0, 100);
  const names = Buffer.from(missing.join('\n'), 'utf8').subarray(0, MOST_NAMES);
  const room = Math.floor((ROOM - head.length - 2 - 1 - 2 - gone.length * 4 - names.length) / ID_BYTES);
  const fit = mods.filter(isId).slice(0, room);
  const counts = Buffer.alloc(3);
  counts.writeUInt16BE(fit.length, 0);
  counts[2] = gone.length;
  const left = Buffer.alloc(2);
  left.writeUInt16BE(Math.min(0xffff, missing.length + mods.length - fit.length));
  return Buffer.concat([head, counts, ...fit.map(packId), Buffer.from(gone.join(''), 'hex'), left, names]);
}

/** The same again, or null when it is nothing of ours. Anybody can write such a note, so all of it is checked. */
function read(note) {
  try {
    let at = 1;
    const word = () => {
      const length = note[at];
      at += 1 + length;
      return note.toString('utf8', at - length, at);
    };
    const told = checkProgram({ loader: LOADERS[note[0]], minecraft: word(), build: word() });
    const pack = note.subarray(at, at + ID_BYTES).every((byte) => byte === 0xff) ? null : readId(note, at);
    at += ID_BYTES;
    const count = note.readUInt16BE(at);
    const gone = note[at + 2];
    at += 3;
    const mods = Array.from({ length: count }, (_, i) => readId(note, at + i * ID_BYTES));
    at += count * ID_BYTES;
    const without = Array.from({ length: gone }, (_, i) => note.toString('hex', at + i * 4, at + i * 4 + 4));
    at += gone * 4;
    const left = note.readUInt16BE(at);
    const missing = note.toString('utf8', at + 2).split('\n').map((name) => name.replace(/[^\p{L}\p{N} ._+()'-]/gu, '').slice(0, 60)).filter(Boolean);
    return { ...told, pack, mods, without, left, missing, stamp: note.toString('base64') };
  } catch {
    return null;
  }
}

module.exports = { markOf, read, write };
