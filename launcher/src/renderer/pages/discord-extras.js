'use strict';

/* The one question before the Discord server is built: which parts it has. The same list as the plugin's Blueprint.USES,
   because it is asked while the server is off too. */

const DISCORD_PARTS = {
  Basics: [
    ['bridge', '⛏️', 'Minecraft chat', 'Game chat and Discord chat in one channel'],
    ['suggestions', '💡', 'Suggestions', 'Members write an idea and everyone votes'],
    ['tickets', '🎫', 'Tickets', 'A button that opens a private chat with staff'],
    ['voice', '🔊', 'Voice rooms', 'Three rooms to talk in while you play'],
  ],
  Community: [
    ['memes', '😂', 'Memes', 'A channel for funny pictures'],
    ['help', '❓', 'Questions', 'A public channel to ask for help'],
    ['commands', '🤖', 'Bot commands', 'Keeps commands out of the chat'],
  ],
  Minecraft: [
    ['team', '🤝', 'Find a team', 'Look for people to play with'],
    ['market', '💰', 'Trading', 'Buy and sell with other players'],
  ],
  Events: [
    ['events', '🎉', 'Events', 'What is coming up'],
    ['giveaways', '🎁', 'Giveaways', 'Win something'],
  ],
  Videos: [
    ['videos', '📺', 'Videos and streams', 'New videos, and who is live'],
    ['fanart', '🎨', 'Fan art', 'Viewers show what they made'],
  ],
  'Bigger server': [
    ['morevoice', '🎧', 'More voice rooms', 'Two more rooms'],
    ['helpers', '🧭', 'Helper rank', 'A rank below moderator'],
    ['modlog', '🧾', 'Moderation log', 'Its own staff channel, apart from the server log'],
  ],
};

const usualDiscordParts = () => DISCORD_PARTS.Basics.map(([key]) => key);

/**
 * What a build does to a Discord server that has channels already, and what the new one gets.
 * Resolves with { uses } or, when it was cancelled, null.
 */
function confirmDiscordBuild(name, uses) {
  const dialog = $('dialog');
  const chosen = new Set(uses || usualDiscordParts());
  const part = ([key, emoji, label, about]) => h('label.line.setting', h('span', `${emoji} ${label}`, h('span.help', about)), toggle({
    id: `part-${key}`, checked: chosen.has(key), label, onchange: (e) => (e.target.checked ? chosen.add(key) : chosen.delete(key)),
  }));
  const group = (title) => h('div', h('h3', title), DISCORD_PARTS[title].map(part));
  return new Promise((resolve) => {
    dialog.replaceChildren(
      h('h2', 'Build ', raw(name)),
      h('p.hint.warn', 'Every channel that is there now gets deleted, with all its messages. This can not be undone.'),
      h('p', 'Every server gets a place for the IP, rules and news, a chat, and a staff area.'),
      h('div.discord-parts', DISCORD_PARTS.Basics.map(part)),
      h('h2', 'Extras'),
      h('div.discord-parts', Object.keys(DISCORD_PARTS).filter((title) => title !== 'Basics').map(group)),
      h('div.row.end',
        h('button', { type: 'button', onclick: () => dialog.close('no') }, 'Cancel'),
        h('button.danger', { type: 'button', id: 'parts-build', onclick: () => dialog.close('yes') }, 'Delete and build')));
    dialog.classList.add('wide');
    dialog.returnValue = '';
    dialog.onclose = () => {
      dialog.classList.remove('wide');
      resolve(dialog.returnValue === 'yes' ? { uses: [...chosen] } : null);
    };
    dialog.showModal();
  });
}
