'use strict';

/**
 * Cubora's worlds. "worlds json" in the console answers with one line about all of them and one line for each; every
 * other "worlds" command ends with one line that starts with "Cubora worlds done:" or "Cubora worlds failed:".
 */

const { UserError } = require('./net');

const LIST = 'Cubora worlds: ';
const ONE = 'Cubora world: ';
const ANSWER = /^Cubora worlds (done|failed): (.*)$/;

/** The four things people play. Every mode belongs to one of them, here and in the game. */
const CATEGORIES = [
  { id: 'survival', name: 'Survival' },
  { id: 'skyblock', name: 'Skyblock' },
  { id: 'creative', name: 'Creative' },
  { id: 'games', name: 'Minigames' },
];

/**
 * The modes, which are kinds of worlds. A running Cubora says itself which kinds it can make. "retired" ones are still
 * there on old servers and in old setups, but not offered any more.
 */
const KINDS = [
  { id: 'survival', category: 'survival', name: 'Survival', text: 'Normal Minecraft.', many: true },
  { id: 'lifesteal', category: 'survival', name: 'Lifesteal', text: 'Every kill takes a heart.', many: true },
  { id: 'hardcore', category: 'survival', name: 'Hardcore', text: 'Three lives, then you only watch.', many: true },
  { id: 'crystal', category: 'survival', name: 'Crystal SMP', text: 'Crystal PvP with a shop and orders.', many: true },
  { id: 'manhunt', category: 'survival', name: 'Manhunt', text: 'One runs, the others hunt.', many: false },
  { id: 'fun', category: 'survival', name: 'Challenges', text: 'Drops x100, tiny players, rising lava.', many: true },
  { id: 'skyblock', category: 'skyblock', name: 'Skyblock', text: 'Grow a small island in the sky.', many: false },
  { id: 'oneblock', category: 'skyblock', name: 'One Block', text: 'One block that always comes back.', many: true },
  { id: 'creative', category: 'creative', name: 'Creative', text: 'Build together on flat land.', many: true },
  { id: 'plots', category: 'creative', name: 'Creative Plots', text: 'Everyone builds on their own plot.', many: false },
  { id: 'parkour', category: 'games', name: 'Parkour', text: 'Jump from start to finish.', many: false },
  { id: 'factions', category: 'survival', name: 'Land wars', text: 'Teams claim land and fight over it.', many: false, retired: true },
];

/** Minigames in arenas of the lobby, by what the setup calls them. "arenas" are the plugin's own names (GameKind). */
const GAMES = [
  { id: 'duels', name: 'Duels', text: 'One against one, with kits.', arenas: ['duel', 'sumo'] },
  { id: 'party', name: 'Party games', text: 'Spleef, TNT Run, Hide-and-Seek.', arenas: ['spleef', 'tntrun', 'hideseek', 'ffa'] },
  { id: 'teams', name: 'Team games', text: 'Capture the flag, team fights.', arenas: ['ctf', 'teamfight', 'tdm'] },
];

/** The arenas for the chosen games: a list for "hub games", '' for all of them, or null for none. */
function arenas(wanted) {
  if (wanted === true) return '';
  const chosen = GAMES.filter((one) => Array.isArray(wanted) && wanted.includes(one.id));
  if (!chosen.length) return null;
  return chosen.length === GAMES.length ? '' : chosen.flatMap((one) => one.arenas).join(',');
}

/** The challenges a world can have, several at once. The same list is in the plugin (Twists.java). */
const TWISTS = [
  { id: 'tiny', name: 'Tiny players', text: 'Ten times smaller, but you move and jump as usual.' },
  { id: 'tiny-real', name: 'Tiny with tiny legs', text: 'Slow, and a single block is a wall.', of: 'tiny' },
  { id: 'giant', name: 'Giant players', text: 'Ten times bigger.' },
  { id: 'break-all', name: 'One breaks them all', text: 'Break one block, and all of its kind around you break too.' },
  { id: 'copy-world', name: 'The world copies you', text: 'What you build or break happens in every chunk around you.' },
  { id: 'grow-minutes', name: 'Bigger every minute', text: 'You grow every minute, up to ten times.' },
  { id: 'craft-bomb', name: 'Crafted things explode', text: 'Everything you craft blows up after 10 seconds.' },
  { id: 'block-gone', name: 'Random block gone', text: 'Every 15 seconds one kind of block near you disappears for a while.' },
  { id: 'mob-double', name: 'Mobs double', text: 'What you kill comes back twice, then four times, then eight.' },
  { id: 'random-drops', name: 'Random drops', text: 'Every kind of block drops a surprise.' },
  { id: 'stack-drops', name: 'Full stacks', text: 'Every block drops a whole stack.' },
  { id: 'many-drops', name: 'Drops x100', text: 'Blocks and creatures drop 100 times as much.' },
  { id: 'super-luck', name: 'Super luck', text: 'Any block can hide treasure, and ores give far more.' },
  { id: 'start-gift', name: 'Start gift', text: 'Tools, food, a bed and one big surprise for everyone.' },
  { id: 'random-item', name: 'Random item', text: 'Everyone gets a random item every 30 seconds.' },
  { id: 'item-hunt', name: 'Item hunt', text: 'Who has the wanted item first gets a point. Five win.' },
  { id: 'lava-floor', name: 'The floor is lava', text: 'Do not stand still on the ground.' },
  { id: 'rising-lava', name: 'The lava rises', text: 'Heat climbs from below. The last one standing wins.' },
  { id: 'one-block', name: 'One safe block', text: 'Only one kind of block is safe, and you get some of it.' },
  { id: 'letters', name: 'Only one letter', text: 'Every minute only the blocks with the drawn letter stay.' },
  { id: 'say-it', name: 'Say it, it vanishes', text: 'Write a block in the chat and it vanishes.' },
  { id: 'random-effect', name: 'Effect of the minute', text: 'Another potion effect every minute.' },
  { id: 'shared-health', name: 'One health bar', text: 'Everyone shares the same hearts.' },
  { id: 'swap', name: 'Death swap', text: 'Set a trap, swap places, and score if it works.' },
  { id: 'grow', name: 'Grow as you mine', text: 'The more you dig, the bigger you get.' },
  { id: 'faster', name: 'Faster every minute', text: 'Run faster and jump higher the longer you live.' },
  { id: 'level-hearts', name: 'Levels are hearts', text: 'Start with three hearts; every XP level is one more.' },
  { id: 'crumble', name: 'Crumbling floor', text: 'Every block you step on breaks away a moment later.' },
  { id: 'keep-moving', name: 'Never stop moving', text: 'Stand still and you get hurt.' },
  { id: 'midas-touch', name: 'Midas touch', text: 'The ground you walk on turns into gold.' },
  { id: 'shuffle', name: 'Shuffled pockets', text: 'Everything you carry changes its place every 20 seconds.' },
  { id: 'be-the-sounds', name: 'Be the sounds', text: 'At every new sound the game stops, and one of you has to make it.' },
  { id: 'our-sounds', name: 'Custom sounds', text: 'The sounds you recorded, and each friend’s own ouch.', apart: true },
];

/** What can be asked for right when a world is made, and the kinds where it does not fit or is there already. */
const FREE_ITEMS = ['creative', 'plots', 'fun', 'manhunt'];
const EXTRAS = [
  { id: 'hearts', not: ['lifesteal', 'hardcore', ...FREE_ITEMS] },
  { id: 'hardcore', not: ['lifesteal', 'hardcore', ...FREE_ITEMS] },
  ...['homes', 'warps', 'tpa', 'rtp', 'claims', 'economy', 'trade', 'jobs', 'kits', 'rewards', 'quests', 'achievements', 'veinminer'].map((id) => ({ id, not: [] })),
  ...['shop', 'orders', 'auction', 'crates'].map((id) => ({ id, not: FREE_ITEMS })),
];

/** Switched on for a world where it is off by itself, when the setup asked for it. */
const GEAR = ['unlocks', 'gearlimits'];

/** The first world of a server has the id "survival", and the lobby its own. */
const RESERVED = ['survival', 'lobby'];

const isListLine = (text) => text.startsWith(LIST) || text.startsWith(ONE);
const isAnswer = (text) => ANSWER.test(text);

function answer(line) {
  const [, result, text] = ANSWER.exec(line);
  return { ok: result === 'done', text };
}

/** Null when the answer is not complete, so that half a list never replaces a whole one. */
function parse(lines) {
  try {
    const all = lines.filter((line) => line.startsWith(LIST)).map((line) => JSON.parse(line.slice(LIST.length))).at(-1);
    const list = lines.filter((line) => line.startsWith(ONE)).map((line) => JSON.parse(line.slice(ONE.length)));
    if (!all || all.version !== 1 || list.length !== all.count) return null;
    return { lobby: all.lobby, ownLobby: all.ownLobby === true, kinds: all.kinds, list };
  } catch {
    return null;
  }
}

const find = (known, id) => known?.list.find((one) => one.id === id) || null;

const cleanName = (name) => {
  const text = String(name || '').replace(/[\u0000-\u001f\u007f§]/g, ' ').replace(/\s+/g, ' ').trim().slice(0, 32);
  if (!text) throw new UserError('Give the world a name.');
  return text;
};

const toId = (name) => name.normalize('NFKD').toLowerCase().replace(/[^a-z0-9]+/g, '_').replace(/^_+|_+$/g, '').slice(0, 24);

/** "tiny,lava-floor" from the ticked boxes, or '' for none ticked: the fun world then draws them by chance. */
const twistList = (wanted) => [...new Set(Array.isArray(wanted) ? wanted : [])].filter((id) => TWISTS.some((one) => one.id === id)).join(',');

function check({ kind, name, twists, features }) {
  if (!/^[a-z][a-z0-9_-]{0,23}$/.test(kind)) throw new UserError('Unknown kind of world.');
  const text = cleanName(name);
  const picked = twistList(twists);
  let extras = EXTRAS.filter((one) => !one.not.includes(kind) && Array.isArray(features) && features.includes(one.id)).map((one) => one.id);
  if (kind === 'crystal' && Array.isArray(features)) extras.push(...GEAR.filter((id) => features.includes(id)));
  if (extras.includes('hearts')) extras = extras.filter((id) => id !== 'hardcore');
  return { kind, name: text, id: toId(text) || kind, ...(picked && { twists: picked }), ...(extras.length && { features: extras }) };
}

/** What the console takes as a seed: a number or a few words. '' for a map by chance. */
function cleanSeed(seed) {
  const text = String(seed ?? '').replace(/[\u0000-\u001f\u007f§]/g, ' ').replace(/\s+/g, ' ').trim();
  if (text.length > 60) throw new UserError('This seed is too long.');
  return text;
}

/** The worlds of the setup: known kinds, each name once. */
function checkAll(wanted) {
  const out = [];
  if (!Array.isArray(wanted)) throw new UserError('Unknown kind of world.');
  for (const one of wanted) {
    const kind = KINDS.find((known) => known.id === one?.kind);
    if (!kind) throw new UserError('Unknown kind of world.');
    const made = check({ kind: kind.id, name: one.name || kind.name, twists: kind.id === 'fun' ? one.twists : [], features: one.features });
    while (RESERVED.includes(made.id) || out.some((other) => other.id === made.id)) made.id = `${made.id.slice(0, 22)}_2`;
    out.push(made);
  }
  return out;
}

/** The console line for a feature or rule of one world. Only what Cubora itself listed gets through. */
function change(known, id, key, value) {
  const one = find(known, id);
  const feature = one?.features.find((each) => each.id === key);
  const rule = one?.rules.find((each) => each.id === key);
  if (!feature && !rule) throw new UserError('Unknown setting.');
  if (feature?.locked) throw new UserError('This does not fit this kind of world.');
  const wanted = typeof value === 'boolean' ? (value ? 'on' : 'off') : String(value);
  const allowed = rule?.type === 'choice' ? rule.options : ['on', 'off'];
  // Several twists at once come as a list with commas.
  const several = key === 'twist' && wanted.split(',').every((each) => allowed.includes(each) && each !== 'off' && each !== 'random');
  if (!several && !allowed.includes(wanted)) throw new UserError(`Choose one of: ${allowed.join(', ')}.`);
  return { command: `worlds set ${one.id} ${key} ${wanted}`, text: 'Saved.' };
}

/** What a file with a building is called on the server. Only the endings Cubora reads, and nothing the console could misread. */
function buildName(file) {
  const [, name, end] = /([^/\\]*?)\.(schem|nbt|schematic)$/i.exec(String(file)) || [];
  if (end === undefined) throw new UserError('Choose a .schem or .nbt file.');
  return `${name.normalize('NFKD').replace(/[^A-Za-z0-9_-]+/g, '-').replace(/^-+|-+$/g, '').slice(0, 40) || 'build'}.${end.toLowerCase()}`;
}

/** A Minecraft command for this world instead of the main one. */
const inside = (one, command) => `execute in ${one.key} run ${command}`;

module.exports = { CATEGORIES, EXTRAS, GAMES, KINDS, RESERVED, TWISTS, answer, arenas, buildName, change, check, checkAll, cleanName, cleanSeed, find, inside, isAnswer, isListLine, parse };
