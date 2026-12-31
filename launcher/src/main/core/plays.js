'use strict';

/**
 * Servers somebody only plays on: who is there right now, and a word when somebody comes on. Needs nothing from the
 * owner. A server is only asked while the page shows it, or when a message about it was asked for.
 */

const crypto = require('node:crypto');
const ping = require('./ping');
const sources = require('./sources');
const { UserError } = require('./net');

const MOST = 30;
const EVERY_MS = 60_000;

/** One server as it stands in a link: the phone app reads the same, see phone-app/web/play.js. */
const inLink = ({ address, name, bedrock, mods }) => [address, name || '', bedrock || '', mods || ''].map((part) => encodeURIComponent(part).replace(/~/g, '%7E')).join('~').replace(/~+$/, '');

/** Opens the phone app or its page with these servers. What is behind the # is never sent to the website. */
const linkTo = (servers) => `${sources.phoneApp}#play=${servers.map(inLink).join(',')}`;

class Plays {
  /** @param {{ store: object, changed: () => void, cameOn: (one: { name: string, who: string[], players: number }) => void,
   *   looked?: (one: object, now: object) => void, watched?: (id: string) => boolean, look?: (address: string) => Promise<object>, everyMs?: number }} options */
  constructor({ store, changed, cameOn, looked = () => {}, watched = () => false, look = ping.status, everyMs = EVERY_MS }) {
    Object.assign(this, { store, changed, cameOn, looked, watched, look });
    this.seen = new Map(); // id -> what the server said last, or { off: true }
    this.clock = setInterval(() => this.round(true), everyMs);
    this.clock.unref();
  }

  get all() {
    return this.store.data.plays || [];
  }

  save(plays) {
    this.store.data.plays = plays;
    this.store.save();
    this.changed();
  }

  snapshot() {
    return this.all.map((one) => ({ ...one, now: this.seen.get(one.id) || null }));
  }

  async add(address) {
    const { text } = ping.parseAddress(address);
    if (this.all.some((one) => one.address === text)) throw new UserError('This server is already in your list.');
    if (this.all.length >= MOST) throw new UserError(`Take a server off the list first. There can be up to ${MOST}.`);
    const now = await this.look(text);
    const one = { id: crypto.randomBytes(6).toString('hex'), address: text, name: now.name.slice(0, 60), tell: false };
    this.seen.set(one.id, now);
    this.save([...this.all.filter((other) => other.address !== text), one]);
  }

  remove(id) {
    this.seen.delete(id);
    this.save(this.all.filter((one) => one.id !== id));
  }

  setTell(id, on) {
    this.save(this.all.map((one) => (one.id === id ? { ...one, tell: on } : one)));
  }

  /** Asks all of them, or only those somebody wants to hear about. */
  async round(told = false) {
    const asked = this.all.filter((one) => !told || one.tell || this.watched(one.id));
    if (!asked.length) return;
    await Promise.all(asked.map(async (one) => {
      const before = this.seen.get(one.id);
      const now = await this.look(one.address).catch(() => ({ off: true }));
      if (!this.all.some((other) => other.id === one.id)) return; // taken off the list meanwhile
      this.seen.set(one.id, now);
      this.looked(one, now);
      // Only from nobody to somebody, and not for what was so when the launcher opened.
      if (one.tell && before && !(before.players > 0) && now.players > 0) this.cameOn({ name: one.name, who: now.who, players: now.players });
    }));
    this.changed();
  }

  link(id) {
    const chosen = id ? this.all.filter((one) => one.id === id) : this.all;
    if (!chosen.length) throw new UserError('Add a server first.');
    return linkTo(chosen);
  }

  close() {
    clearInterval(this.clock);
  }
}

module.exports = { Plays, linkTo };
