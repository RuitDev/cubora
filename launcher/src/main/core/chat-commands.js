'use strict';

/**
 * A few of Cubora's small extras for servers with mods, where its plugin can not run: players write !home in the chat,
 * and the launcher reads it in the console and types the commands for it. Needs nothing in anybody's game.
 */

const ASK_MS = 60_000;
const WAIT_MS = 2500; // how long the server may take to say where somebody is
const DATA = /^(?!<|\[)\S.* has the following entity data: (.+)$/;
const DIMENSION = /^[a-z0-9_.-]+:[a-z0-9_./-]+$/;
const HELP = '!home, !sethome, !spawn, !tpa <name>, !tpaccept, !back';

class ChatCommands {
  /**
   * @param {{ server: import('./server').Server, places: () => object, save: (places: object) => void, isOperator: (name: string) => boolean }} options
   *   `places` is { homes: { name: place }, spawn: place }, a place { x, y, z, in }
   */
  constructor({ server, places, save, isOperator }) {
    Object.assign(this, { server, places, save, isOperator });
    this.asked = new Map(); // who was asked -> { by, at }
    this.before = new Map(); // where somebody was before the last jump
  }

  tell(name, text, color = 'gray') {
    this.server.command(`tellraw ${name} ${JSON.stringify({ text, color })}`);
  }

  hello(name) {
    this.tell(name, `Write in the chat: ${HELP}`);
  }

  async where(name) {
    const answers = await this.server.ask([`data get entity ${name} Pos`, `data get entity ${name} Dimension`], (text) => DATA.test(text), { idleMs: 150, firstMs: WAIT_MS });
    const values = answers.map((one) => DATA.exec(one)[1]);
    const spot = values.map((one) => /^\[(-?[\d.E+-]+)d, (-?[\d.E+-]+)d, (-?[\d.E+-]+)d\]$/.exec(one)).find(Boolean)?.slice(1).map(Number);
    const world = values.map((one) => /^"([^"]+)"$/.exec(one)?.[1]).find((one) => DIMENSION.test(one || ''));
    if (!spot?.every(Number.isFinite) || !world) return null;
    const [x, y, z] = spot.map((one) => Math.round(one * 100) / 100);
    return { x, y, z, in: world };
  }

  async jump(name, place) {
    const now = await this.where(name);
    if (now) this.before.set(name, now);
    this.server.command(`execute in ${place.in} run tp ${name} ${place.x} ${place.y} ${place.z}`);
  }

  /** What a player wrote. True when it was one of these commands. */
  async hear(name, text, players) {
    const [, word, rest = ''] = /^!([a-z]+)(?:\s+(\S+))?\s*$/i.exec(text) || [];
    const run = word && Object.hasOwn(ChatCommands.WORDS, word.toLowerCase()) && ChatCommands.WORDS[word.toLowerCase()];
    if (!run) return false;
    await run(this, name, rest, players);
    return true;
  }

  static WORDS = {
    help: async (me, name) => me.hello(name),
    async sethome(me, name) {
      const place = await me.where(name);
      if (!place) return me.tell(name, 'That did not work. Try again.', 'red');
      const { homes, ...others } = me.places();
      me.save({ ...others, homes: { ...homes, [name.toLowerCase()]: place } });
      return me.tell(name, 'This is your home now. !home brings you here.', 'green');
    },
    async home(me, name) {
      const homes = me.places().homes || {};
      const key = name.toLowerCase();
      return Object.hasOwn(homes, key) ? me.jump(name, homes[key]) : me.tell(name, 'You have no home yet. Write !sethome where you want it.');
    },
    async setspawn(me, name) {
      if (!me.isOperator(name)) return me.tell(name, 'Only operators can do this.', 'red');
      const place = await me.where(name);
      if (!place) return me.tell(name, 'That did not work. Try again.', 'red');
      me.save({ ...me.places(), spawn: place });
      return me.tell(name, '!spawn brings everyone here now.', 'green');
    },
    async spawn(me, name) {
      const { spawn } = me.places();
      return spawn ? me.jump(name, spawn) : me.tell(name, 'There is no spawn yet. An operator can write !setspawn.');
    },
    async back(me, name) {
      const place = me.before.get(name);
      return place ? me.jump(name, place) : me.tell(name, 'There is nowhere to go back to.');
    },
    async tpa(me, name, other, players) {
      const target = [...players.keys()].find((one) => one.toLowerCase() === other.toLowerCase());
      if (!target || target === name) return me.tell(name, 'Write !tpa and the name of a player who is on.');
      me.asked.set(target, { by: name, at: Date.now() });
      me.tell(name, `${target} was asked.`);
      return me.tell(target, `${name} wants to come to you. Write !tpaccept to say yes.`, 'yellow');
    },
    async tpaccept(me, name, _, players) {
      const asked = me.asked.get(name);
      me.asked.delete(name);
      if (!asked || Date.now() - asked.at > ASK_MS || !players.has(asked.by)) return me.tell(name, 'Nobody asked to come to you.');
      const now = await me.where(asked.by);
      if (now) me.before.set(asked.by, now);
      return me.server.command(`tp ${asked.by} ${name}`);
    },
  };
}

module.exports = { ChatCommands };
