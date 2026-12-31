'use strict';

const zlib = require('node:zlib');

const plain = (raw) => (raw[0] === 0x1f && raw[1] === 0x8b ? zlib.gunzipSync(raw) : raw);

/** Reads Minecraft's NBT format, as in level.dat, into plain objects. 64-bit numbers become BigInt. `seen`: see walk(). */
function read(raw, seen = () => {}) {
  return walk(plain(raw), seen);
}

/** The same file without these entries of its "Data", such as the player of a singleplayer world. */
function without(raw, names) {
  const data = plain(raw);
  const kept = [];
  let done = 0;
  walk(data, (depth, name, from, to) => {
    if (depth !== 2 || !names.includes(name)) return;
    kept.push(data.subarray(done, from));
    done = to;
  });
  return zlib.gzipSync(Buffer.concat([...kept, data.subarray(done)]));
}

/** `seen` hears of every named entry: how deep it is, its name, and where it begins and ends. */
function walk(data, seen) {
  let depth = 0;
  let at = 0;
  const take = (size, get) => {
    const value = data[get](at);
    at += size;
    return value;
  };
  const byte = () => take(1, 'readInt8');
  const int = () => take(4, 'readInt32BE');
  const long = () => take(8, 'readBigInt64BE');
  const text = () => {
    const length = take(2, 'readUInt16BE');
    at += length;
    return data.toString('utf8', at - length, at);
  };
  const many = (count, one) => Array.from({ length: Math.max(0, count) }, one);
  const readers = {
    1: byte,
    2: () => take(2, 'readInt16BE'),
    3: int,
    4: long,
    5: () => take(4, 'readFloatBE'),
    6: () => take(8, 'readDoubleBE'),
    7: () => many(int(), byte),
    8: text,
    9: () => {
      const type = byte();
      return many(int(), () => value(type));
    },
    10: () => {
      const out = Object.create(null);
      depth++;
      for (let from = at, type = byte(); type !== 0; from = at, type = byte()) {
        const name = text();
        out[name] = value(type);
        seen(depth, name, from, at);
      }
      depth--;
      return out;
    },
    11: () => many(int(), int),
    12: () => many(int(), long),
  };
  const value = (type) => {
    if (!readers[type]) throw new Error('Not NBT');
    return readers[type]();
  };
  if (byte() !== 10) throw new Error('Not NBT');
  text();
  return value(10);
}

module.exports = { read, without };
