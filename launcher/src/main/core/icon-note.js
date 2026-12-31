'use strict';

/**
 * The picture of a server in Minecraft's list is the one thing any Minecraft server hands out before somebody joins,
 * with every loader and in every version. So the launcher writes into it which mods the server has: into the lowest bit
 * of each colour, which nobody can see. A friend's launcher reads it there and fetches the same mods.
 */

const zlib = require('node:zlib');

const SIZE = 64;
const MARK = Buffer.from('CM1');
const HEAD = MARK.length + 2 + 4; // the mark, the length, the checksum
const ROOM = (SIZE * SIZE * 3) / 8 - HEAD;
const PNG = Buffer.from('89504e470d0a1a0a', 'hex');
const CHANNELS = { 0: 1, 2: 3, 3: 1, 4: 2, 6: 4 };

/** The pixels of a 64 x 64 PNG as RGBA, or null for a kind of PNG that is not read here. */
function pixels(png) {
  if (!png.subarray(0, 8).equals(PNG)) return null;
  let head;
  let palette;
  let clear = Buffer.alloc(0);
  const parts = [];
  for (let at = 8; at + 12 <= png.length;) {
    const length = png.readUInt32BE(at);
    const kind = png.toString('latin1', at + 4, at + 8);
    const data = png.subarray(at + 8, at + 8 + length);
    if (kind === 'IHDR') head = data;
    if (kind === 'PLTE') palette = data;
    if (kind === 'tRNS') clear = data;
    if (kind === 'IDAT') parts.push(data);
    at += 12 + length;
  }
  if (head?.length !== 13 || head.readUInt32BE(0) !== SIZE || head.readUInt32BE(4) !== SIZE || head[12] !== 0) return null;
  const [bits, colour] = [head[8], head[9]];
  const wide = CHANNELS[colour];
  if (!wide || !(bits === 8 || (colour === 3 && bits < 8)) || (colour === 3 && !palette) || (colour !== 3 && clear.length)) return null;
  const row = Math.ceil((SIZE * wide * bits) / 8);
  const raw = zlib.inflateSync(Buffer.concat(parts), { maxOutputLength: (row + 1) * SIZE });
  if (raw.length !== (row + 1) * SIZE) return null;
  const lines = Buffer.alloc(row * SIZE);
  for (let y = 0; y < SIZE; y++) {
    const filter = raw[y * (row + 1)];
    for (let x = 0; x < row; x++) {
      const at = y * row + x;
      const left = x >= wide ? lines[at - wide] : 0;
      const up = y ? lines[at - row] : 0;
      const corner = y && x >= wide ? lines[at - row - wide] : 0;
      const guess = left + up - corner;
      const [a, b, c] = [Math.abs(guess - left), Math.abs(guess - up), Math.abs(guess - corner)];
      const paeth = a <= b && a <= c ? left : b <= c ? up : corner;
      lines[at] = raw[y * (row + 1) + 1 + x] + [0, left, up, (left + up) >> 1, paeth][filter];
    }
  }
  const out = Buffer.alloc(SIZE * SIZE * 4, 255);
  for (let i = 0; i < SIZE * SIZE; i++) {
    if (colour === 3) {
      const bit = (i % SIZE) * bits;
      const one = (lines[Math.floor(i / SIZE) * row + (bit >> 3)] >> (8 - bits - (bit & 7))) & ((1 << bits) - 1);
      palette.copy(out, i * 4, one * 3, one * 3 + 3);
      out[i * 4 + 3] = clear[one] ?? 255;
    } else if (wide >= 3) lines.copy(out, i * 4, i * wide, i * wide + wide);
    else {
      out.fill(lines[i * wide], i * 4, i * 4 + 3);
      if (wide === 2) out[i * 4 + 3] = lines[i * 2 + 1];
    }
  }
  return out;
}

function chunk(kind, data) {
  const out = Buffer.alloc(12 + data.length);
  out.writeUInt32BE(data.length, 0);
  out.write(kind, 4, 'latin1');
  data.copy(out, 8);
  out.writeUInt32BE(zlib.crc32(out.subarray(4, 8 + data.length)), 8 + data.length);
  return out;
}

function encode(rgba) {
  const head = Buffer.alloc(13);
  head.writeUInt32BE(SIZE, 0);
  head.writeUInt32BE(SIZE, 4);
  head.set([8, 6, 0, 0, 0], 8);
  const lines = Buffer.concat(Array.from({ length: SIZE }, (_, y) => Buffer.concat([Buffer.from([0]), rgba.subarray(y * SIZE * 4, (y + 1) * SIZE * 4)])));
  return Buffer.concat([PNG, chunk('IHDR', head), chunk('IDAT', zlib.deflateSync(lines, { level: 9 })), chunk('IEND', Buffer.alloc(0))]);
}

/** The colour that holds bit `i`: red, green and blue, never how clear a pixel is. */
const place = (i) => Math.floor(i / 3) * 4 + (i % 3);

/** The same picture with a note in it, or null when the picture is of a kind that is not read here. */
function write(png, note) {
  if (note.length > ROOM) throw new RangeError('The note is too long');
  let rgba = null;
  try {
    rgba = pixels(png);
  } catch { /* a damaged one */ }
  if (!rgba) return null;
  const head = Buffer.alloc(HEAD);
  MARK.copy(head);
  head.writeUInt16BE(note.length, MARK.length);
  head.writeUInt32BE(zlib.crc32(note), MARK.length + 2);
  const all = Buffer.concat([head, note]);
  for (let i = 0; i < all.length * 8; i++) rgba[place(i)] = (rgba[place(i)] & 0xfe) | ((all[i >> 3] >> (7 - (i & 7))) & 1);
  return encode(rgba);
}

/** The note in a picture, or null. */
function read(png) {
  try {
    const rgba = pixels(png);
    if (!rgba) return null;
    const all = Buffer.alloc(HEAD + ROOM);
    for (let i = 0; i < all.length * 8; i++) all[i >> 3] |= (rgba[place(i)] & 1) << (7 - (i & 7));
    const length = all.readUInt16BE(MARK.length);
    const note = all.subarray(HEAD, HEAD + length);
    return all.subarray(0, MARK.length).equals(MARK) && length <= ROOM && zlib.crc32(note) === all.readUInt32BE(MARK.length + 2) ? Buffer.from(note) : null;
  } catch {
    return null;
  }
}

module.exports = { ROOM, read, write };
