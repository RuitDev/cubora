'use strict';

/** The few messages of Minecraft's own protocol that the launcher speaks: asking a server how it is, and answering. */

const dns = require('node:dns');
const net = require('node:net');
const iconNote = require('./icon-note');
const { UserError } = require('./net');

const PORT = 25565;
const PATIENCE_MS = 7000;
const MAX_ANSWER = 512 * 1024; // a server list picture is at most a few dozen KB
const STATUS = 1;
const LOGIN = 2;
const HOST = /^(?=.{1,253}$)[a-z0-9_]([a-z0-9_-]*[a-z0-9_])?(\.[a-z0-9_]([a-z0-9_-]*[a-z0-9_])?)*$/i;

/** What somebody types into the box: a name or an IP address, maybe with a port. */
function parseAddress(text) {
  const typed = String(text ?? '').trim().replace(/^[a-z]+:\/\//i, '').replace(/\/.*$/, '');
  const six = /^\[([0-9a-f:.]+)\](?::(\d+))?$/i.exec(typed) || (net.isIPv6(typed) ? [typed, typed] : null);
  const [, host, port] = six || /^([^:\s]+)(?::(\d+))?$/.exec(typed) || [];
  const number = port === undefined ? null : Number(port);
  if (!host || (!six && !HOST.test(host)) || (six && !net.isIPv6(host)) || (number !== null && (number < 1 || number > 65535))) {
    throw new UserError('This is not the address of a server. It looks like play.example.com or 203.0.113.7:25565.');
  }
  return { host: host.toLowerCase(), port: number, text: `${six ? `[${host}]` : host}${number === null || number === PORT ? '' : `:${number}`}`.toLowerCase() };
}

/** Where a name really leads: like Minecraft, it looks for an SRV record when no port was typed. */
async function resolve({ host, port }) {
  if (port !== null || net.isIP(host)) return { host, port: port ?? PORT };
  try {
    const [first] = await dns.promises.resolveSrv(`_minecraft._tcp.${host}`);
    if (first) return { host: first.name, port: first.port };
  } catch { /* most have none */ }
  return { host, port: PORT };
}

// ---- how messages look --------------------------------------------------------------------------------

function varint(value) {
  const out = [];
  let rest = value >>> 0;
  do {
    out.push((rest & 0x7f) | (rest > 0x7f ? 0x80 : 0));
    rest >>>= 7;
  } while (rest);
  return Buffer.from(out);
}

function string(text) {
  const bytes = Buffer.from(text, 'utf8');
  return Buffer.concat([varint(bytes.length), bytes]);
}

function packet(id, ...parts) {
  const body = Buffer.concat([varint(id), ...parts]);
  return Buffer.concat([varint(body.length), body]);
}

/** Reads one after the other from a buffer. Throws RangeError when it is not all there yet. */
class Reader {
  constructor(bytes, at = 0) {
    Object.assign(this, { bytes, at });
  }

  varint() {
    let value = 0;
    for (let i = 0; i < 5; i++) {
      if (this.at >= this.bytes.length) throw new RangeError('more');
      const byte = this.bytes[this.at++];
      value |= (byte & 0x7f) << (7 * i);
      if (!(byte & 0x80)) return value;
    }
    throw new Error('Not a Minecraft server');
  }

  take(length) {
    if (length < 0) throw new Error('Not a Minecraft server');
    if (this.at + length > this.bytes.length) throw new RangeError('more');
    this.at += length;
    return this.bytes.subarray(this.at - length, this.at);
  }

  string() {
    return this.take(this.varint()).toString('utf8');
  }
}

/** The first whole message in the buffer as { id, reader, size }, or null when more has to come. */
function next(bytes, most = MAX_ANSWER) {
  try {
    const outer = new Reader(bytes);
    const length = outer.varint();
    if (length < 1 || length > most) throw new Error('Not a Minecraft server');
    const body = new Reader(outer.take(length));
    return { id: body.varint(), reader: body, size: outer.at };
  } catch (error) {
    if (error instanceof RangeError) return null;
    throw error;
  }
}

function handshake(host, port, wants, protocol = -1) {
  const number = Buffer.alloc(2);
  number.writeUInt16BE(port);
  return packet(0, varint(protocol), string(host), number, varint(wants));
}

/** Sends something and waits for the first answer. Resolves { id, reader, ms }. */
function ask(target, messages) {
  return new Promise((resolvePromise, reject) => {
    const started = Date.now();
    const socket = net.connect({ host: target.host, port: target.port });
    let bytes = Buffer.alloc(0);
    const finish = (settle, value) => {
      clearTimeout(timer);
      socket.destroy();
      settle(value);
    };
    const timer = setTimeout(() => finish(reject, Object.assign(new Error('No answer'), { code: 'ETIMEDOUT' })), PATIENCE_MS);
    socket.on('connect', () => socket.write(Buffer.concat(messages)));
    socket.on('data', (chunk) => {
      bytes = Buffer.concat([bytes, chunk]);
      try {
        const answer = next(bytes);
        if (answer) finish(resolvePromise, { ...answer, ms: Date.now() - started });
      } catch (error) {
        finish(reject, error);
      }
    });
    socket.on('error', (error) => finish(reject, error));
    socket.on('close', () => finish(reject, Object.assign(new Error('Closed'), { code: 'ECONNRESET' })));
  });
}

// ---- the server list ----------------------------------------------------------------------------------

/** The words of a chat component, whatever its shape, without colour codes. */
function plain(component, depth = 0) {
  if (typeof component === 'string') return component.replace(/§./g, '');
  if (!component || typeof component !== 'object' || depth > 20) return '';
  if (Array.isArray(component)) return component.map((one) => plain(one, depth + 1)).join('');
  return plain(component.text ?? '', depth + 1) + plain(component.extra ?? [], depth + 1);
}

const words = (text, most) => plain(text).replace(/[\u0000-\u001f\u007f]+/g, ' ').replace(/\s+/g, ' ').trim().slice(0, most);

/** What anybody sees in Minecraft's server list. Everything in it was written by somebody else. */
async function status(address) {
  const parsed = parseAddress(address);
  let answer;
  try {
    const target = await resolve(parsed);
    answer = await ask(target, [handshake(parsed.host, target.port, STATUS), packet(0)]);
    const said = JSON.parse(answer.reader.string());
    const picture = /^data:image\/png;base64,[A-Za-z0-9+/=\n]{1,60000}$/.test(said.favicon || '') ? said.favicon.replace(/\n/g, '') : null;
    const note = picture && iconNote.read(Buffer.from(picture.slice(picture.indexOf(',') + 1), 'base64'));
    const count = (value) => (Number.isInteger(value) && value >= 0 ? value : null);
    return {
      address: parsed.text,
      name: words(said.description, 120) || parsed.text,
      version: words(said.version?.name, 60),
      protocol: Number.isInteger(said.version?.protocol) ? said.version.protocol : 0,
      players: count(said.players?.online), most: count(said.players?.max),
      who: (Array.isArray(said.players?.sample) ? said.players.sample : []).map((one) => words(one?.name, 20)).filter((name) => /^[\w.]{1,20}$/.test(name)).slice(0, 12),
      picture,
      // Loaded here, because it needs what reads this file.
      // eslint-disable-next-line global-require
      mods: note ? require('./mods-note').read(note) : null, // what its launcher tells friends
      ms: answer.ms,
    };
  } catch (error) {
    throw new UserError(['ENOTFOUND', 'EAI_AGAIN'].includes(error.code) ? 'There is no server with this address. Check how it is spelled.'
      : 'The server does not answer. It may be off right now, or the address has changed.', { cause: error });
  }
}

module.exports = { LOGIN, PORT, Reader, STATUS, ask, handshake, next, packet, parseAddress, plain, resolve, status, string, varint };
