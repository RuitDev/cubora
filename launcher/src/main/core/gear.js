'use strict';

/**
 * Gear that opens later and gear that has a limit, as the setup asks for it. The plugin does both: its modules
 * "unlocks" (Unlocks.java) and "gearlimits" (GearLimits.java, which has the same enchantments).
 */

const { UserError } = require('./net');

const DAY = 24 * 60;

/** How long something can stay locked, in minutes: small steps first, then larger ones up to day 14. */
const WAITS = [10, 20, 30, 45, 60, 120, 180, 360, 720, ...[2, 3, 4, 5, 6, 7, 8, 10, 12, 14].map((day) => (day - 1) * DAY)];

/** What can open later. "advised" is the wait we recommend, and null is open from the start. */
const STAGES = [
  { id: 'nether', name: 'The Nether', advised: null },
  { id: 'end', name: 'The End', advised: null },
  { id: 'iron', name: 'Iron gear', advised: null },
  { id: 'diamond', name: 'Diamond gear', advised: 2 * DAY },
  { id: 'netherite', name: 'Netherite gear', advised: 6 * DAY },
  { id: 'elytra', name: 'Elytra', advised: 9 * DAY },
];

const TIERS = [{ id: 'iron', name: 'Iron' }, { id: 'diamond', name: 'Diamond' }, { id: 'netherite', name: 'Netherite' }];
const NO_LIMIT = 'netherite';

const ENCHANTS = [
  { id: 'protection', of: 'armor', name: 'Protection', max: 4 },
  { id: 'blast-protection', of: 'armor', name: 'Blast Protection', max: 4 },
  { id: 'thorns', of: 'armor', name: 'Thorns', max: 3 },
  { id: 'sharpness', of: 'weapons', name: 'Sharpness', max: 5 },
  { id: 'fire-aspect', of: 'weapons', name: 'Fire Aspect', max: 2 },
  { id: 'knockback', of: 'weapons', name: 'Knockback', max: 2 },
  { id: 'looting', of: 'weapons', name: 'Looting', max: 3 },
  { id: 'power', of: 'weapons', name: 'Power', max: 5 },
  { id: 'efficiency', of: 'tools', name: 'Efficiency', max: 5 },
  { id: 'fortune', of: 'tools', name: 'Fortune', max: 3 },
  { id: 'unbreaking', of: 'tools', name: 'Unbreaking', max: 3 },
  { id: 'mending', of: 'tools', name: 'Mending', max: 1 },
];

/** The settings for `opens`: { stage: minutes }, where 0 is from the start and -1 is never. */
function openSettings(opens = {}) {
  const set = {};
  const wait = ({ id }) => {
    const minutes = opens[id] ?? 0;
    if (minutes !== -1 && minutes !== 0 && !WAITS.includes(minutes)) throw new UserError('Unknown setting.');
    return minutes;
  };
  const sides = ['nether', 'end'];
  for (const one of STAGES) if (sides.includes(one.id) && wait(one) === -1) set[`mainrules.${one.id}`] = 'off';
  // A closed side is the work of the rule above, so that opening it there is enough.
  if (!STAGES.some((one) => (sides.includes(one.id) ? wait(one) > 0 : wait(one) !== 0))) return set;
  set['unlocks.enabled'] = 'on';
  for (const one of STAGES) {
    const minutes = wait(one);
    const never = minutes === -1 && !sides.includes(one.id);
    // Whole days are kept as days, which is how the game then speaks of them.
    const days = minutes > 0 && minutes % DAY === 0;
    set[`unlocks.${one.id}-day`] = never ? '0' : days ? String(minutes / DAY + 1) : '1';
    set[`unlocks.${one.id}-minutes`] = minutes > 0 && !days ? String(minutes) : '0';
  }
  return set;
}

/** The settings for `limits`: { armor, tools, enchants: { id: highest level } }. Nothing when nothing is limited. */
function limitSettings({ armor = NO_LIMIT, tools = NO_LIMIT, enchants = {} } = {}) {
  const set = {};
  for (const [key, value] of [['armor', armor], ['tools', tools]]) {
    if (!TIERS.some((one) => one.id === value)) throw new UserError('Unknown setting.');
    if (value !== NO_LIMIT) set[`gearlimits.${key}`] = value;
  }
  for (const { id, max } of ENCHANTS) {
    const most = enchants[id] ?? max;
    if (!Number.isInteger(most) || most < 0 || most > max) throw new UserError('Unknown setting.');
    if (most !== max) set[`gearlimits.${id}`] = String(most);
  }
  return Object.keys(set).length ? { 'gearlimits.enabled': 'on', ...set } : {};
}

module.exports = { ENCHANTS, STAGES, TIERS, WAITS, limitSettings, openSettings };
