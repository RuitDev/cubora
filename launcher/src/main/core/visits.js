'use strict';

/**
 * Servers of other people: their address, what anybody may see of them, and whether this launcher may help to run them.
 * With a yes from the owner comes an invitation of phone control; the window for it is opened by main.js.
 */

const crypto = require('node:crypto');
const access = require('./access');
const ping = require('./ping');
const sources = require('./sources');
const { UserError } = require('./net');

const MOST = 20;
const ASK_AGAIN_MS = 10_000; // Minecraft turns away who comes back within four seconds
const GIVE_UP_MS = 24 * 3_600_000;
const INVITATION = /^#pair=[\w-]{43}\.[\w-]{43}$/;

class Visits {
  /** @param {{ store: object, protect: (text: string) => string, reveal: (text: string) => string, changed: () => void, tell: (kind: string, text: string) => void, everyMs?: number }} options */
  constructor({ store, protect, reveal, changed, tell, everyMs = ASK_AGAIN_MS }) {
    Object.assign(this, { store, protect, reveal, changed, tell, everyMs });
    this.timer = null;
    this.watch();
  }

  get all() {
    return this.store.data.visits || [];
  }

  save(visits) {
    this.store.data.visits = visits;
    this.store.save();
    this.changed();
  }

  update(id, values) {
    this.save(this.all.map((one) => (one.id === id ? { ...one, ...values } : one)));
  }

  find(id) {
    const visit = this.all.find((one) => one.id === id);
    if (!visit) throw new UserError('This server is not in the list any more.');
    return visit;
  }

  /** What the window gets: nothing secret. */
  snapshot() {
    return this.all.map(({ id, address, name, state, key }) => ({ id, address, name, state, digits: state === 'waiting' ? this.digits(key) : null }));
  }

  digits(key) {
    this.known ||= new Map(); // slow on purpose, so worked out once
    if (!this.known.has(key)) this.known.set(key, access.digits(key));
    return this.known.get(key);
  }

  look(address) {
    return ping.status(address);
  }

  /** Remembers a server and asks its owner. */
  async request(address, who) {
    const name = access.cleanName(who);
    if (!name) throw new UserError('Enter your name, so that the owner knows who asks.');
    const seen = await ping.status(address);
    const before = this.all.find((one) => one.address === seen.address);
    if (before?.state === 'yes') throw new UserError('You already have access to this server.');
    if (!before && this.all.length >= MOST) throw new UserError('Take a server off the list first. There can be up to 20.');
    // A new key each time: an old no does not count for ever.
    const { key, secret } = access.newKeys();
    const said = await access.ask(seen.address, { key, name });
    if (said.state === 'busy') throw new UserError('Many people are asking right now. Try again in a minute.');
    const visit = { id: before?.id || crypto.randomBytes(6).toString('hex'), address: seen.address, name: seen.name, who: name, key, secret: this.protect(secret), state: 'waiting', at: Date.now() };
    this.save([visit, ...this.all.filter((one) => one.id !== visit.id)]);
    this.watch();
  }

  /** Goes on asking for as long as something is open. */
  watch() {
    clearTimeout(this.timer);
    if (this.closed || !this.all.some((one) => one.state === 'waiting')) return;
    this.timer = setTimeout(() => this.round().catch(() => {}).finally(() => this.watch()), this.everyMs);
    this.timer.unref();
  }

  async round() {
    for (const visit of this.all.filter((one) => one.state === 'waiting')) {
      if (Date.now() - visit.at > GIVE_UP_MS) {
        this.update(visit.id, { state: 'none', secret: null });
        continue;
      }
      const said = await access.ask(visit.address, { key: visit.key, name: visit.who }).catch(() => null); // off for a while
      if (!this.all.some((one) => one.id === visit.id && one.key === visit.key)) continue; // taken off the list meanwhile
      if (said?.state === 'no') {
        this.update(visit.id, { state: 'no', secret: null });
        this.tell('warn', `${visit.name}: the owner said no.`);
      }
      if (said?.state !== 'yes') continue;
      const given = access.unlock(said.answer, this.reveal(visit.secret));
      // Only ever the page of phone control, whatever the other side sends.
      if (!INVITATION.test(given?.hash || '')) continue;
      this.update(visit.id, { state: 'yes', secret: null, link: this.protect(sources.phoneApp + given.hash) });
      this.tell('ok', `${visit.name}: you have access now. Open it under Your servers.`);
    }
  }

  /** The invitation, until it was used. */
  link(id) {
    const { link } = this.find(id);
    return link ? this.reveal(link) : null;
  }

  used(id) {
    if (this.all.find((one) => one.id === id)?.link) this.update(id, { link: null });
  }

  forget(id) {
    this.save(this.all.filter((one) => one.id !== id));
  }

  close() {
    this.closed = true;
    clearTimeout(this.timer);
  }
}

module.exports = { Visits };
