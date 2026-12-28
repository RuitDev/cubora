'use strict';

/**
 * Asking for access to a server by its address, and giving it.
 *
 * Whoever asks makes a key pair and sends the public half with a name, over the address players join with; the Cubora
 * on that server hands it to the launcher that runs it (AccessDoor.java). Asking gives nothing. When the owner agrees,
 * the launcher makes an ordinary invitation of phone control for that one server and locks it for the key that asked,
 * so whoever carries or overhears it can not use it. What the invited may do is checked by phone.js like for any phone.
 *
 * The way there is not protected against somebody in the middle who puts a key of their own in. So both sides see the
 * same eight digits, worked out from the key by something slow enough that nobody finds another key with the same ones.
 */

const crypto = require('node:crypto');
const nacl = require('tweetnacl');
const ping = require('./ping');
const { UserError } = require('./net');

const KEY = /^[A-Za-z0-9_-]{43}$/;
const MARK = '\0cubora1\0';
/** What the plugin writes for a new request. From the start of the line, so that chat can not fake it. */
const REQUEST = /\0cubora1\0([A-Za-z0-9_-]{43})\.([A-Za-z0-9_-]{1,96})$/;
const LINE = /^\[[\d:]+ INFO\]: \[Cubora\] Cubora access request: ([A-Za-z0-9_-]{43}) ([A-Za-z0-9_-]{1,96})$/;

const url64 = (bytes) => Buffer.from(bytes).toString('base64url');
const bytes = (text) => new Uint8Array(Buffer.from(text, 'base64url'));

/** A name as it may be shown and kept. Letters of more than one byte make it shorter: the plugin takes 72 bytes. */
function cleanName(text) {
  const letters = [...String(text ?? '').normalize('NFC').replace(/[^\p{L}\p{N} ._-]/gu, '').replace(/\s+/g, ' ').trim()].slice(0, 24);
  while (Buffer.byteLength(letters.join('')) > 72) letters.pop();
  return letters.join('').trim();
}

/** The digits both sides compare. */
function digits(key) {
  const number = crypto.scryptSync(Buffer.from(key, 'base64url'), 'cubora access', 8, { N: 16384, r: 8, p: 1 }).readBigUInt64BE() % 100_000_000n;
  return String(number).padStart(8, '0').replace(/(....)/, '$1 ');
}

function newKeys() {
  const pair = nacl.box.keyPair();
  return { key: url64(pair.publicKey), secret: url64(pair.secretKey) };
}

/** Locks `value` so that only the owner of `key` can read it. */
function lock(value, key) {
  const once = nacl.box.keyPair();
  const nonce = nacl.randomBytes(nacl.box.nonceLength);
  return url64(Buffer.concat([once.publicKey, nonce, nacl.box(Buffer.from(JSON.stringify(value)), nonce, bytes(key), once.secretKey)]));
}

/** Null when it is not for this key. */
function unlock(text, secret) {
  try {
    const all = bytes(text);
    const from = nacl.box.publicKeyLength;
    const body = from + nacl.box.nonceLength;
    const plain = nacl.box.open(all.subarray(body), all.subarray(from, body), all.subarray(0, from), bytes(secret));
    return plain && JSON.parse(Buffer.from(plain).toString());
  } catch {
    return null;
  }
}

/** Reads a line of the console, or the address of a request itself while the server sleeps: { key, name } or null. */
function readRequest(text) {
  const match = LINE.exec(text) || REQUEST.exec(text);
  const name = match && cleanName(Buffer.from(match[2], 'base64url').toString('utf8'));
  return match && { key: match[1], name: name || 'Somebody' };
}

/** Asks, or looks whether there is an answer. Resolves { state: waiting|busy|no|yes, answer }. */
async function ask(address, { key, name }) {
  const parsed = ping.parseAddress(address);
  const target = await ping.resolve(parsed);
  const who = url64(Buffer.from(cleanName(name) || 'Somebody'));
  // A server only listens to those who speak its own version.
  const { protocol } = await ping.status(address);
  let answer;
  try {
    answer = await ping.ask(target, [ping.handshake(`${parsed.host}${MARK}${key}.${who}`, target.port, ping.LOGIN, protocol)]);
  } catch (error) {
    // A server without an open door waits for the player to go on, and says nothing.
    if (error.code === 'ETIMEDOUT') throw new UserError('This server takes no requests. Its owner needs the newest Cubora Launcher, with requests switched on.', { cause: error });
    throw new UserError('The server does not answer. It may be off right now, or the address has changed.', { cause: error });
  }
  let said = '';
  try {
    said = answer.id === 0 ? ping.plain(JSON.parse(answer.reader.string())) : '';
  } catch { /* not from Cubora */ }
  const [, state, given] = /^CUBORA1 (waiting|busy|no|yes)(?: ([A-Za-z0-9_-]+))?$/.exec(said) || [];
  if (/throttled/i.test(said)) throw new UserError('Wait a few seconds and try again.');
  if (!state) throw new UserError('This server takes no requests. Its owner needs the newest Cubora Launcher, with requests switched on.');
  return { state, answer: given || null };
}

module.exports = { KEY, ask, cleanName, digits, lock, newKeys, readRequest, unlock };
