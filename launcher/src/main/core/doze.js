'use strict';

/**
 * Keeps the place of a server that went to sleep. It answers the server list, and when somebody joins, the server is
 * started while they wait at "Logging in"; then their connection goes on to the real server, as if nothing had been.
 *
 * Minecraft gives up on a silent server after 30 seconds, so whoever waits is asked something they answer by themselves
 * (a login plugin request, which every version since 1.13 knows and declines).
 */

const net = require('node:net');
const ping = require('./ping');

const MOST_WAITING = 20;
const MOST_OPEN = 200;
const ALIVE_MS = 8000;
const SLOW_MS = 10_000; // to say who they are
const MAX_HELLO = 8 * 1024;
const NAME = /^[A-Za-z0-9_]{1,16}$/;

const turnAway = (socket, text) => socket.end(ping.packet(0, ping.string(JSON.stringify({ text }))));

class Doze {
  /**
   * @param {{ port: number, host?: string, look: () => { text: string, version: string, most: number, picture?: string },
   *   wake: (name: string) => void, refuse: (name: string) => string | null, asked: (address: string) => string | null }} options
   *   `refuse` gives the reason why somebody may not join, `asked` the answer to a request for access
   */
  constructor(options) {
    Object.assign(this, options);
    this.waiting = new Set();
    this.open = new Set();
    this.server = net.createServer((socket) => this.welcome(socket));
    this.server.maxConnections = MOST_OPEN;
  }

  listen() {
    return new Promise((resolve, reject) => {
      this.server.once('error', reject);
      this.server.listen({ port: this.port, ...(this.host && { host: this.host }) }, () => {
        this.server.off('error', reject);
        this.server.on('error', () => {});
        resolve();
      });
    });
  }

  /** Frees the port for the real server. Whoever waits stays connected. */
  async leave() {
    const closed = this.server.listening && new Promise((resolve) => { this.server.close(resolve); this.server.unref(); });
    for (const socket of this.open) if (![...this.waiting].some((one) => one.socket === socket)) socket.destroy();
    // close() only reports back once every connection is gone, but the port is free at the next turn.
    await Promise.race([closed, new Promise((resolve) => { setTimeout(resolve, 50); })]);
  }

  welcome(socket) {
    let bytes = Buffer.alloc(0);
    let wants = null; // from the first message
    let protocol = 0;
    this.open.add(socket);
    socket.setNoDelay(true);
    socket.on('error', () => {});
    socket.on('close', () => this.open.delete(socket));
    socket.setTimeout(SLOW_MS, () => socket.destroy());
    const read = (chunk) => {
      bytes = Buffer.concat([bytes, chunk]);
      if (bytes.length > MAX_HELLO) { socket.destroy(); return; }
      try {
        let from = 0;
        for (;;) {
          const message = ping.next(bytes.subarray(from), MAX_HELLO);
          if (!message) return;
          from += message.size;
          if (wants === null) {
            if (message.id !== 0) throw new Error('Not Minecraft');
            protocol = message.reader.varint();
            const address = message.reader.string();
            message.reader.take(2);
            wants = message.reader.varint();
            const request = wants === ping.LOGIN && this.asked(address);
            if (request) { turnAway(socket, `CUBORA1 ${request}`); return; }
            if (wants === ping.STATUS) { bytes = bytes.subarray(from); from = 0; }
          } else if (wants === ping.STATUS) {
            if (message.id === 0) socket.write(ping.packet(0, ping.string(this.status(protocol))));
            else if (message.id === 1) { socket.end(ping.packet(1, message.reader.take(8))); return; }
            bytes = bytes.subarray(from);
            from = 0;
          } else {
            const name = message.id === 0 ? message.reader.string() : '';
            if (!NAME.test(name)) throw new Error('Not Minecraft');
            socket.off('data', read);
            this.hold(socket, name, bytes.subarray(0, from), bytes.subarray(from));
            return;
          }
        }
      } catch {
        socket.destroy();
      }
    };
    socket.on('data', read);
  }

  status(protocol) {
    const { text, version, most, picture } = this.look();
    return JSON.stringify({ version: { name: version, protocol }, players: { max: most, online: 0 }, description: { text }, ...(picture && { favicon: picture }) });
  }

  hold(socket, name, hello, rest) {
    const no = this.refuse(name);
    if (no) { turnAway(socket, no); return; }
    if (this.waiting.size >= MOST_WAITING) { turnAway(socket, 'The server is waking up. Try again in a moment.'); return; }
    socket.setTimeout(0);
    const one = { socket, hello, bytes: rest, asked: 0, answered: 0 };
    one.read = (chunk) => {
      one.bytes = Buffer.concat([one.bytes, chunk]);
      if (one.bytes.length > MAX_HELLO) { socket.destroy(); return; }
      try {
        for (let message; one.answered < one.asked && (message = ping.next(one.bytes, MAX_HELLO));) {
          if (message.id !== 2) throw new Error('Not Minecraft');
          one.bytes = one.bytes.subarray(message.size);
          one.answered++;
        }
        if (one.next && one.answered === one.asked) one.next();
      } catch {
        socket.destroy();
      }
    };
    socket.on('data', one.read);
    one.timer = setInterval(() => {
      if (one.asked - one.answered > 2) { socket.destroy(); return; }
      socket.write(ping.packet(4, ping.varint(++one.asked), ping.string('cubora:waking')));
    }, ALIVE_MS);
    socket.on('close', () => {
      clearInterval(one.timer);
      this.waiting.delete(one);
    });
    this.waiting.add(one);
    this.wake(name);
  }

  /** The real server is there: everyone who waits goes on to it. */
  release() {
    for (const one of this.waiting) {
      clearInterval(one.timer);
      const go = () => {
        one.next = null;
        const { socket } = one;
        socket.off('data', one.read);
        socket.pause();
        const real = net.connect({ port: this.port, host: this.host || '127.0.0.1' });
        real.setNoDelay(true);
        real.on('error', () => socket.destroy());
        socket.on('error', () => real.destroy());
        socket.on('close', () => real.destroy());
        real.on('close', () => socket.end());
        real.on('connect', () => {
          real.write(Buffer.concat([one.hello, one.bytes]));
          socket.pipe(real);
          real.pipe(socket);
        });
      };
      // The server must not see an answer to a question it never asked.
      if (one.answered === one.asked) go();
      else {
        one.next = go;
        setTimeout(() => one.next && one.socket.destroy(), SLOW_MS).unref();
      }
    }
    this.waiting.clear();
  }

  /** It will not start: everyone who waits hears why. */
  async close(text) {
    for (const { socket } of this.waiting) turnAway(socket, text);
    await this.leave();
  }
}

module.exports = { Doze };
