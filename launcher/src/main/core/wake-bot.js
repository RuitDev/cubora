'use strict';

/**
 * Cubora's Discord bot lives in the plugin, so it sleeps with the server. While it does, the launcher signs in with the
 * same token and offers /wake: phones and consoles can't wake a sleeping server by joining it.
 * The command is taken away again when the server is no longer asleep.
 */

const { GameBot } = require('./game-bot');

const HIDDEN = 64; // only the one who asked sees the answer
const COMMAND = { name: 'wake', description: 'Wake up the sleeping Minecraft server' };

class WakeBot extends GameBot {
  /** @param {{ token: string, app: string, wake: (name: string) => string, tell: (text: string) => void }} options `wake` answers with a text */
  constructor(options) {
    super({ intents: 0, changed: () => {}, ...options });
    this.made = []; // what to take away again
  }

  presence() {
    return { since: null, afk: false, status: 'idle', activities: [{ name: 'Asleep · /wake', type: 0 }] };
  }

  async hear(type, event) {
    if (type === 'READY') {
      this.online = true;
      this.tries = 0;
      for (const { id } of event.guilds || []) {
        const path = `/applications/${this.app}/guilds/${id}/commands`;
        try {
          const made = await this.call(this.token, path, { method: 'POST', body: COMMAND });
          this.made.push(`${path}/${made.id}`);
        } catch (error) {
          this.tell(error.message); // the other Discord servers still get it
        }
      }
      if (this.closed) await this.takeBack();
    } else if (type === 'INTERACTION_CREATE' && (event.type === 2 || event.type === 3)) {
      // Also the plugin's commands and buttons, which would only say that the bot did not answer.
      const content = event.guild_id && event.data?.name === COMMAND.name
        ? this.wake(String(event.member?.nick || event.member?.user?.global_name || event.member?.user?.username || 'Somebody').slice(0, 32))
        : 'The server is asleep. Use /wake first.';
      await this.call(this.token, `/interactions/${event.id}/${event.token}/callback`, { method: 'POST', body: { type: 4, data: { content, flags: HIDDEN, allowed_mentions: { parse: [] } } } });
    }
  }

  async takeBack() {
    // One that is gone already, because the server's own bot set its commands, is no problem.
    await Promise.allSettled(this.made.splice(0).map((path) => this.call(this.token, path, { method: 'DELETE' })));
  }

  async close() {
    await super.close();
    await this.takeBack();
  }
}

module.exports = { WakeBot };
