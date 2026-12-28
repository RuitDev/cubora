'use strict';

/** Who asked for access to one of our servers, and what they were told. See access.js. */

const access = require('./access');
const { UserError } = require('./net');

const MOST = 10;
const KEPT_MS = 60 * 60_000;

class Requests {
  /** @param {{ type: (line: string) => void, changed: () => void, tell: (text: string) => void }} options `type` writes to the console of the server */
  constructor({ type, changed, tell }) {
    Object.assign(this, { type, changed, tell });
    this.waiting = new Map(); // key: { key, name, digits, at }
    this.answers = new Map(); // key: "no", or what is locked for that key
  }

  /** A line of the console, or a request that came while the server sleeps. Returns what to answer right away. */
  hear(text) {
    const asked = access.readRequest(text);
    if (!asked) return null;
    const { key, name } = asked;
    const answer = this.answers.get(key);
    if (answer) {
      this.type(`cubora access answer ${key} ${answer}`); // the server was started again since
      return answer === 'no' ? 'no' : `yes ${answer}`;
    }
    this.clean();
    if (!this.waiting.has(key)) {
      if (this.waiting.size >= MOST) return 'busy';
      this.waiting.set(key, { key, name, digits: access.digits(key), at: Date.now() });
      this.tell(`${name} asks for access to this server. See Players.`);
      this.changed();
    }
    return 'waiting';
  }

  clean() {
    for (const [key, { at }] of this.waiting) if (Date.now() - at > KEPT_MS) this.waiting.delete(key);
  }

  find(key) {
    const one = this.waiting.get(key);
    if (!one) throw new UserError('This request is not there any more.');
    return one;
  }

  /** `invitation` is what they get; null is a no. */
  answer(key, invitation) {
    this.find(key);
    const answer = invitation ? access.lock(invitation, key) : 'no';
    this.answers.set(key, answer);
    if (this.answers.size > 50) this.answers.delete(this.answers.keys().next().value);
    this.waiting.delete(key);
    this.type(`cubora access answer ${key} ${answer}`);
    this.changed();
  }

  clear() {
    this.waiting.clear();
    this.changed();
  }

  snapshot() {
    return [...this.waiting.values()];
  }
}

module.exports = { Requests };
