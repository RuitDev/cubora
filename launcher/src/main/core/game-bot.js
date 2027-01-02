'use strict';

/**
 * A small Discord bot for servers with mods. Cubora's own bot lives in its plugin, which only Paper can run; this one
 * runs in the launcher, reads the console and types commands, so it works with every loader. It serves one Discord
 * server, chosen by the owner: anybody may be able to invite a bot elsewhere, and must not get a say here.
 */

const { api } = require('./discord');
const { UserError } = require('./net');
const sources = require('./sources');

const INTENTS = 1 | (1 << 9) | (1 << 15); // servers, messages in them, and what is in those
const RIGHTS = { all: 0n, KICK: 1n << 1n, BAN: 1n << 2n, ADMIN: 1n << 3n, MANAGE: 1n << 5n };
/* Discord closed the connection for a reason that trying again does not change. */
const FATAL = {
  4004: 'Discord does not accept the saved token any more. Disconnect the bot and connect it with a new token.',
  4013: 'Discord did not accept what the bot asked for.',
  4014: 'The bot needs the Message Content Intent. Switch it on on Discord’s Bot page, then press Check again.',
};
const GATHER_MS = 700; // what happens at the same time goes into one message
const MAX_MESSAGE = 1900;
const FROM_DISCORD = 256;
const HIDDEN = 64; // only the one who asked sees the answer

const player = [{ type: 3, name: 'player', description: 'Name in Minecraft', required: true, max_length: 17 }];
const COMMANDS = {
  online: { text: 'Who is playing', right: 'all', run: (game) => game.online() },
  server: { text: 'Address, Minecraft version and mods', right: 'all', run: (game) => game.about() },
  start: { text: 'Start the Minecraft server', right: 'MANAGE', run: (game) => game.power('start') },
  stop: { text: 'Stop the Minecraft server', right: 'MANAGE', run: (game) => game.power('stop') },
  restart: { text: 'Restart the Minecraft server', right: 'MANAGE', run: (game) => game.power('restart') },
  allow: { text: 'Let a player in while only allowed people can join', right: 'MANAGE', options: player, run: (game, value) => game.player('allow', value('player')) },
  disallow: { text: 'Take a player off the list of allowed people', right: 'MANAGE', options: player, run: (game, value) => game.player('disallow', value('player')) },
  kick: { text: 'Throw a player out of the game', right: 'KICK', options: player, run: (game, value) => game.player('kick', value('player')) },
  ban: { text: 'Ban a player from the Minecraft server', right: 'BAN', options: player, run: (game, value) => game.player('ban', value('player')) },
  unban: { text: 'Let a banned player in again', right: 'BAN', options: player, run: (game, value) => game.player('pardon', value('player')) },
  console: { text: 'Type a command into the console', right: 'ADMIN', options: [{ type: 3, name: 'command', description: 'Without the slash', required: true, max_length: 1000 }], run: (game, value) => game.console(value('command')) },
};

const forDiscord = Object.entries(COMMANDS).map(([name, { text, right, options }]) => ({
  name, description: text, options: options || [], default_member_permissions: right === 'all' ? null : String(RIGHTS[right]),
}));

/** Text that Discord shows as it is. */
const plain = (text) => text.replace(/([\\*_`~|>#[\]()<:-])/g, '\\$1');
const cut = (text, most) => (text.length > most ? `${text.slice(0, most - 1)}…` : text);

/** One thing that happened, as a line on Discord. */
function say({ kind, name, text }) {
  const who = `**${plain(name)}**`;
  return { chat: `${who}: ${plain(text)}`, join: `➕ ${who} joined`, leave: `➖ ${who} left`, advancement: `🏆 ${who} · ${plain(text)}`, death: `💀 ${who} ${plain(text)}` }[kind];
}

/** What somebody wrote on Discord, as a command for the game. Null when there is nothing to show. */
function toGame({ author, member, content, mentions = [], attachments = [] }) {
  const names = new Map(mentions.map((one) => [one.id, one.member?.nick || one.global_name || one.username]));
  const clean = (text) => String(text).replace(/[\u0000-\u001f\u007f§]+/g, ' ').trim();
  const text = clean([String(content || '').replace(/<@!?(\d+)>/g, (_, id) => `@${names.get(id) || 'somebody'}`).replace(/<a?(:\w+:)\d+>/g, '$1'), ...attachments.map(() => '[file]')].join(' '));
  if (!text) return null;
  const who = clean(member?.nick || author.global_name || author.username).slice(0, 32);
  return `tellraw @a ${JSON.stringify([{ text: '[Discord] ', color: 'blue' }, { text: `${who}: `, color: 'gray' }, { text: cut(text, FROM_DISCORD), color: 'white' }])}`;
}

class GameBot {
  /**
   * @param {{ token: string, app: string, guild: string, channel: string, game: object, changed: () => void, tell: (text: string) => void,
   *   Socket?: typeof WebSocket, call?: typeof api, waits?: number[] }} options `game` does what the commands say, see GameServer
   */
  constructor({ token, app, guild, channel, game, changed, tell, wake, Socket = globalThis.WebSocket, call = api, waits = [5, 15, 60, 300], intents = INTENTS }) {
    Object.assign(this, { token, app, guild, channel, game, changed, tell, wake, Socket, call, waits, intents });
    this.online = false;
    this.closed = false;
    this.tries = 0;
    this.lines = [];
    this.connect();
  }

  connect() {
    const socket = new this.Socket(`${sources.discordGateway}/?v=10&encoding=json`);
    this.socket = socket;
    let last = null;
    let answered = true;
    const send = (op, d) => socket.readyState === 1 && socket.send(JSON.stringify({ op, d }));
    const beat = () => {
      if (!answered) { // the line is dead without anybody having said so
        socket.close(4000);
        this.lost(socket);
        return;
      }
      answered = false;
      send(1, last);
    };
    socket.addEventListener('message', ({ data }) => {
      if (socket !== this.socket) return;
      const { op, d, s, t } = JSON.parse(data);
      if (s) last = s;
      if (op === 10) {
        clearInterval(this.beat);
        this.beat = setInterval(beat, d.heartbeat_interval);
        this.beat.unref?.();
        send(2, { token: this.token, intents: this.intents, properties: { os: process.platform, browser: 'cubora', device: 'cubora' }, presence: this.presence() });
      } else if (op === 1) send(1, last);
      else if (op === 11) answered = true;
      else if (op === 7 || op === 9) socket.close(4000);
      else if (op === 0) this.hear(t, d).catch((error) => this.tell(error.message));
    });
    socket.addEventListener('close', ({ code }) => this.lost(socket, code));
    socket.addEventListener('error', () => {}); // "close" follows
  }

  lost(socket, code) {
    if (socket !== this.socket) return;
    this.socket = null;
    clearInterval(this.beat);
    const was = this.online;
    this.online = false;
    if (was) this.changed();
    if (this.closed) return;
    if (FATAL[code]) {
      this.problem = FATAL[code];
      this.tell(this.problem);
      this.changed();
      return;
    }
    this.again = setTimeout(() => this.connect(), this.waits[Math.min(this.tries++, this.waits.length - 1)] * 1000);
    this.again.unref?.();
  }

  async hear(type, event) {
    if (type === 'READY') {
      this.online = true;
      this.tries = 0;
      this.changed();
      await this.call(this.token, `/applications/${this.app}/guilds/${this.guild}/commands`, { method: 'PUT', body: forDiscord });
    } else if (type === 'MESSAGE_CREATE') {
      if (event.channel_id !== this.channel || event.author.bot || event.webhook_id) return;
      const command = toGame(event);
      if (command) this.game.show(command);
    } else if (type === 'INTERACTION_CREATE' && event.type === 2) await this.obey(event);
  }

  async obey({ id, token, guild_id: guild, member, data }) {
    const command = Object.hasOwn(COMMANDS, data?.name) ? COMMANDS[data.name] : null;
    // Discord hides commands from those without the right, but whoever runs a Discord server can change that.
    const rights = BigInt(member?.permissions || 0);
    const may = command && guild === this.guild && (command.right === 'all' || (rights & (RIGHTS[command.right] | RIGHTS.ADMIN)) !== 0n);
    await this.call(this.token, `/interactions/${id}/${token}/callback`, { method: 'POST', body: { type: 5, data: { flags: may && command.right === 'all' ? 0 : HIDDEN } } });
    let text = 'You may not do this here.';
    if (may) {
      try {
        text = await command.run(this.game, (name) => String(data.options?.find((one) => one.name === name)?.value ?? ''));
      } catch (error) {
        text = error instanceof UserError ? error.message : 'That did not work. The launcher says why.';
      }
    }
    await this.call(this.token, `/webhooks/${this.app}/${token}/messages/@original`, { method: 'PATCH', body: { content: cut(text || 'Done.', MAX_MESSAGE), allowed_mentions: { parse: [] } } });
  }

  /** Something happened in the game. */
  happened(what) {
    this.write(say(what));
  }

  write(line) {
    if (this.closed || !this.online) return;
    this.lines.push(cut(line, 400));
    this.timer ||= setTimeout(() => this.flush(), GATHER_MS);
  }

  async flush() {
    let text = '';
    while (this.lines.length && text.length + this.lines[0].length < MAX_MESSAGE) text += `${this.lines.shift()}\n`;
    try {
      if (text) await this.call(this.token, `/channels/${this.channel}/messages`, { method: 'POST', body: { content: text, allowed_mentions: { parse: [] } } });
      this.said = null;
    } catch (error) {
      // Once is enough: the next lines have the same problem.
      if (this.said !== error.message) this.tell(error.message);
      this.said = error.message;
    }
    this.timer = this.lines.length ? setTimeout(() => this.flush(), GATHER_MS) : null;
  }

  presence() {
    return { since: null, afk: false, status: 'online', activities: [{ name: this.game.status(), type: 0 }] };
  }

  /** The line under the name of the bot. Discord takes only a few changes a minute. */
  show() {
    if (this.showing) return;
    this.showing = setTimeout(() => {
      this.showing = null;
      if (this.online && this.socket?.readyState === 1) this.socket.send(JSON.stringify({ op: 3, d: this.presence() }));
    }, 5000);
    this.showing.unref?.();
  }

  async close() {
    if (this.lines.length) await this.flush();
    this.closed = true;
    for (const timer of [this.timer, this.again, this.showing]) clearTimeout(timer);
    clearInterval(this.beat);
    this.online = false;
    this.socket?.close(1000);
  }
}

module.exports = { COMMANDS, GameBot, forDiscord, plain, say, toGame };
