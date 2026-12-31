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

/** Ready answers, from small to large. The same parts as the audiences of the plugin's Blueprint. */
const DISCORD_SIZES = [
  { id: 'friends', emoji: '👋', name: 'Friends', about: 'A chat, suggestions and voice rooms', keys: 'bridge suggestions voice memes'.split(' ') },
  { id: 'community', emoji: '🌍', name: 'Community', about: 'Also tickets, finding a team, trading and events', keys: 'bridge suggestions tickets voice memes help commands team market events helpers modlog'.split(' ') },
  { id: 'large', emoji: '🏰', name: 'Larger server', about: 'Everything, with more voice rooms and giveaways', keys: Object.values(DISCORD_PARTS).flat().map(([key]) => key).filter((key) => !['videos', 'fanart'].includes(key)) },
];

const usualDiscordParts = () => [...DISCORD_SIZES[0].keys];

/**
 * What a build does to a Discord server that has channels already, and what the new one gets.
 * Resolves with { uses } or, when it was cancelled, null.
 */
function confirmDiscordBuild(name, uses) {
  const dialog = $('dialog');
  // The Minecraft chat is what Cubora is for, so it is always in.
  const chosen = new Set(['bridge', ...(uses || usualDiscordParts())]);
  const part = ([key, emoji, label, about]) => h('label.line.setting', h('span', `${emoji} ${label}`, h('span.help', about)), toggle({
    id: `part-${key}`, checked: chosen.has(key), label, onchange: (e) => { if (e.target.checked) chosen.add(key); else chosen.delete(key); mark(); },
  }));
  const group = (title) => h('div', h('h3', title), DISCORD_PARTS[title].filter(([key]) => key !== 'bridge').map(part));
  const parts = h('div.discord-parts');
  const draw = () => parts.replaceChildren(...Object.keys(DISCORD_PARTS).map(group));
  const sizes = DISCORD_SIZES.map(({ id, emoji, name, about, keys }) => {
    const button = h('button.card', { type: 'button', id: `size-${id}`, role: 'radio', onclick: () => { chosen.clear(); keys.forEach((key) => chosen.add(key)); draw(); mark(); } }, h('strong', `${emoji} ${name}`), h('span.help', about));
    return { button, keys };
  });
  const mark = () => sizes.forEach(({ button, keys }) => button.setAttribute('aria-checked', String(keys.length === chosen.size && keys.every((key) => chosen.has(key)))));
  draw();
  mark();
  return new Promise((resolve) => {
    dialog.replaceChildren(
      h('h2', 'Build ', raw(name)),
      h('p.hint.warn', 'Every channel that is there now gets deleted, with all its messages. This can not be undone.'),
      h('p', 'Who is it for? Every server gets the IP, rules and news, the Minecraft chat, and a staff area.'),
      h('div.types', { role: 'radiogroup', 'aria-label': 'Who is it for?' }, sizes.map((one) => one.button)),
      h('details.fold', h('summary', 'Choose the parts yourself'), parts),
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
