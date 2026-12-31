'use strict';

/**
 * The launcher's half of the challenge "Be the sounds". The plugin stops the game and draws a player (SoundTurns.java);
 * this gets the recording and puts it into the server's pack.
 *
 * The plugin writes lines into the console, and is answered with commands:
 *   challenge: on|off                       it is played now, or not any more
 *   turn: <number> <sound>                  answered with "sounds turn <number> here|web": who can record
 *   drawn: <number> <player> <sound> <seconds> here|web
 *   wish: <number> <player> <sound> <seconds>  somebody typed /sounds in the game; nothing stops, and the page takes it
 *   over: <number>                          too late, or skipped
 *
 * "here" is the player at this computer, who records in the launcher's own window. Everyone else gets a web page, the
 * file phone-app/web/record.html on the project's website, because a browser only gives the microphone to a page that
 * came over https. The page reaches the launcher through a tunnel of Cloudflare (remote.js) that is open only while the
 * challenge is played or somebody wants to record a sound. Each link holds a new key behind its #, which no server ever sees. Everything both ways is locked
 * with it, it fits one recording, and it is worthless once the turn is over.
 */

const { EventEmitter } = require('node:events');
const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const nacl = require('tweetnacl');
const { UserError } = require('./net');
const { Remote, ensureProgram } = require('./remote');
const sounds = require('./sounds');
const sources = require('./sources');

const MAX_BODY = 1024 * 1024; // ten seconds are 882 kB
const HEADERS = { 'Access-Control-Allow-Origin': '*', 'X-Cubora': 'phone', 'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff', 'Content-Type': 'application/octet-stream' };
/** The first byte of what the page sends. The same in phone-app/web/record.js. */
const ASK = { look: 0, original: 1, sound: 2, pass: 3 };
/** The way in stays a while after a wish: whoever recorded one sound mostly wants another. */
const LINGER_MS = 10 * 60_000;
const HOST = /^https:\/\/([a-z0-9-]+)\.trycloudflare\.com$/;

function lock(bytes, key) {
  const nonce = nacl.randomBytes(nacl.secretbox.nonceLength);
  return Buffer.concat([nonce, nacl.secretbox(new Uint8Array(bytes), nonce, key)]);
}

/** Null when it was not locked with this key. */
function unlock(bytes, key) {
  const cut = nacl.secretbox.nonceLength;
  if (bytes.length < cut) return null;
  return nacl.secretbox.open(new Uint8Array(bytes.subarray(cut)), new Uint8Array(bytes.subarray(0, cut)), key);
}

/** Sixteen bits a sample, the lower byte first, as the page sends them. */
function toSamples(bytes) {
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  return Float32Array.from({ length: Math.floor(bytes.length / 2) }, (_, i) => view.getInt16(i * 2, true) / 32768);
}

/**
 * Emits "changed" when friends can or can't record, "turn" with what the player at this computer should record now, or
 * null once that is over.
 */
class SoundTurns extends EventEmitter {
  /** @param {{ launcher: object, folder: string, original: (id: string) => Promise<Buffer>, remote?: object }} options */
  constructor({ launcher, folder, original, remote = {} }) {
    super();
    Object.assign(this, { launcher, folder, original, remoteOptions: remote, playing: new Set(), turns: new Map(), wishes: new Set(), remote: null, server: null });
    launcher.on('sound-turn', (server, kind, text) => this.hear(server, kind, text));
  }

  /** Whether friends may record in their browser. */
  get allowed() {
    return this.launcher.preferences().friendsRecord;
  }

  info() {
    return { friends: this.allowed, playing: this.playing.size > 0, state: this.remote?.state || 'off', problem: this.remote?.problem || null };
  }

  hear(server, kind, text) {
    const [first, second, third, seconds, way] = text.split(' ');
    if (kind === 'challenge') {
      if (first === 'on') this.playing.add(server);
      else this.drop(server);
      this.follow();
    } else if (kind === 'turn') {
      this.end(server);
      server.command(`sounds turn ${Number(first)} ${this.remote?.state === 'on' ? 'web' : 'here'}`);
    } else if (kind === 'drawn') {
      this.begin(server, { number: Number(first), player: second, sound: sounds.find(third), until: Date.now() + Number(seconds) * 1000, here: way === 'here' });
    } else if (kind === 'wish') {
      this.wish({ server, number: Number(first), player: second, sound: sounds.find(third), until: Date.now() + Number(seconds) * 1000, alone: true });
    } else if (kind === 'over') {
      if (this.turns.get(server)?.number === Number(first)) this.end(server);
      for (const wish of this.wishes) if (wish.server === server && wish.number === Number(first)) this.wishes.delete(wish);
    }
  }

  /** Somebody records a sound while the game goes on. The first one waits until the way in is open. */
  wish(wish) {
    if (!this.allowed) {
      wish.server.command(`sounds pass ${wish.number} off`);
      return;
    }
    this.wishes.add(wish);
    this.linger = Date.now() + LINGER_MS;
    clearTimeout(this.later);
    this.later = setTimeout(() => this.follow(), LINGER_MS + 1000);
    this.later.unref();
    this.follow();
    this.links();
  }

  /** Gives everyone who waits the link to their page, once there is one. */
  links() {
    const { state, url } = this.remote || {};
    for (const wish of this.wishes) {
      if (wish.key) continue;
      if (state === 'on') this.link(wish.server, wish, url);
      else if (state === 'problem') {
        this.wishes.delete(wish);
        wish.server.command(`sounds pass ${wish.number}`);
      }
    }
  }

  link(server, turn, url) {
    const host = HOST.exec(url || '')?.[1];
    if (!host) {
      this.wishes.delete(turn);
      server.command(`sounds pass ${turn.number}`);
      return;
    }
    turn.key = nacl.randomBytes(nacl.secretbox.keyLength);
    server.command(`sounds link ${turn.number} ${sources.recordPage}#${host}.${Buffer.from(turn.key).toString('base64url')}`);
  }

  /** The challenge ended, or the server did. */
  drop(server) {
    this.playing.delete(server);
    if (server.server?.state === 'stopped') for (const wish of this.wishes) if (wish.server === server) this.wishes.delete(wish);
    this.end(server);
    this.follow();
  }

  begin(server, turn) {
    this.turns.set(server, turn);
    if (turn.here) {
      this.emit('turn', this.shown());
      return;
    }
    this.link(server, turn, this.remote?.url);
  }

  end(server) {
    const turn = this.turns.get(server);
    if (!turn) return;
    this.turns.delete(server);
    if (turn.here) this.emit('turn', this.shown());
  }

  /** The turn of the player at this computer, for the window. */
  shown() {
    const turn = [...this.turns.values()].find((one) => one.here);
    return turn ? { number: turn.number, player: turn.player, until: turn.until, sound: { id: turn.sound.id, name: turn.sound.name, hint: turn.sound.hint } } : null;
  }

  /** From the window: Float32Array, or null for "skip this one". */
  async answerHere(number, samples) {
    const found = [...this.turns].find(([, one]) => one.here && one.number === number);
    if (!found) throw new UserError('Your turn is over.');
    await this.finish(...found, samples);
  }

  async finish(server, turn, samples) {
    if (turn.working || (this.turns.get(server) !== turn && !this.wishes.has(turn))) throw new UserError('Your turn is over.');
    turn.working = true;
    try {
      if (samples) await server.makeSound(turn.sound.id, samples, turn.number);
      else server.command(`sounds pass ${turn.number}`);
      if (!this.wishes.delete(turn)) this.end(server);
    } finally {
      turn.working = false; // a recording that could not be used can be made again
    }
  }

  // ---- the page for friends ------------------------------------------------------------------------

  /** Opens the way in while it is needed, and closes it after. */
  follow() {
    const wanted = this.allowed && (this.playing.size > 0 || Date.now() < (this.linger || 0));
    if (wanted === Boolean(this.remote)) return;
    if (!wanted) {
      this.close();
      return;
    }
    const folder = path.join(this.folder, 'recording'); // phone control has a tunnel of its own beside it
    fs.mkdirSync(folder, { recursive: true });
    this.remote = new Remote({ folder, key: nacl.randomBytes(32), seal: () => '', tell: async () => {}, program: (_, options) => ensureProgram(this.folder, options), ...this.remoteOptions });
    this.remote.on('changed', () => {
      this.emit('changed', this.info());
      this.links();
    });
    const { remote } = this;
    this.server = http.createServer((request, response) => {
      this.answer(request, response).catch((error) => {
        console.error(error);
        if (!response.headersSent) response.writeHead(500, HEADERS);
        response.end();
      });
    });
    this.server.maxConnections = 50;
    this.server.requestTimeout = 60_000;
    this.server.on('error', (error) => console.error(error));
    // Only the tunnel's program on this computer reaches it.
    this.server.listen(0, '127.0.0.1', () => { if (this.remote === remote) remote.start(this.server.address().port); });
  }

  close() {
    const { remote, server } = this;
    clearTimeout(this.later);
    this.linger = 0;
    this.wishes.clear();
    this.remote = null;
    this.server = null;
    remote?.removeAllListeners();
    remote?.stop();
    server?.closeAllConnections();
    server?.close();
    this.emit('changed', this.info());
  }

  async answer(request, response) {
    const body = request.method === 'POST' && request.url === '/record' ? await read(request) : null;
    let found = null;
    let asked = null;
    for (const [server, turn] of body ? [...this.turns, ...[...this.wishes].map((wish) => [wish.server, wish])] : []) {
      asked = turn.key && unlock(body, turn.key);
      if (asked) {
        found = [server, turn];
        break;
      }
    }
    // Says nothing about why: whoever has no link of this very turn learns nothing.
    if (!found) {
      response.writeHead(403, HEADERS);
      response.end();
      return;
    }
    const [server, turn] = found;
    const say = (bytes) => {
      response.writeHead(200, HEADERS);
      response.end(lock(bytes, turn.key));
    };
    const tell = (value) => say(Buffer.from(JSON.stringify(value)));
    try {
      const what = asked[0];
      if (what === ASK.look) tell({ alone: turn.alone === true, player: turn.player, left: Math.max(0, turn.until - Date.now()), sound: { name: turn.sound.name, hint: turn.sound.hint } });
      else if (what === ASK.original) say(await this.original(turn.sound.id).catch(() => Buffer.alloc(0)));
      else if (what === ASK.sound || what === ASK.pass) {
        await this.finish(server, turn, what === ASK.sound ? toSamples(asked.subarray(1)) : null);
        tell({ done: true });
      } else tell({ error: 'Unknown question.' });
    } catch (error) {
      if (!(error instanceof UserError)) console.error(error);
      tell({ error: error instanceof UserError ? error.message : 'Something went wrong. Try again.' });
    }
  }
}

async function read(request) {
  const parts = [];
  let size = 0;
  for await (const part of request) {
    size += part.length;
    if (size > MAX_BODY) return null;
    parts.push(part);
  }
  return Buffer.concat(parts);
}

module.exports = { ASK, SoundTurns, lock, unlock };
