'use strict';

/** The lag finder: what "/cubora lag json" answers (LagFinder.java), and what to do about it in words. */

const HEAD = 'Cubora lag: ';
const isLagLine = (text) => text.startsWith(HEAD);

function parse(lines) {
  try {
    const found = JSON.parse(lines.filter(isLagLine).at(-1).slice(HEAD.length));
    return found.busy || found.version === 1 ? found : null;
  } catch {
    return null;
  }
}

/** { state: good | hiccups | slow, tips: [{ title, text, page, action }] }, what helps most first. */
function advise(found, { viewDistance = 10, simulationDistance = 10 } = {}) {
  const state = found.average > 45 || found.tps < 18 ? 'slow' : found.worst > 100 || found.slow > found.ticks * 0.05 ? 'hiccups' : 'good';
  const tips = [];
  const part = (name) => found.parts.find((one) => one.name === name)?.ms || 0;
  const some = state === 'good' ? 15 : 6; // milliseconds of a tick that are worth a word
  for (const one of found.plugins) {
    if (one.ms >= some && one.name !== 'Cubora') tips.push({ weight: one.ms, title: `The plugin ${one.name} takes ${one.ms} ms of every tick`, text: 'Look for a newer version of it, or switch it off and measure again.', page: 'plugins', action: 'See the plugins' });
    if (one.ms >= some && one.name === 'Cubora') tips.push({ weight: one.ms, title: `Cubora takes ${one.ms} ms of every tick`, text: 'Switch off features you do not use. If it stays like this, send us the report.', page: 'features', action: 'See the features' });
  }
  if (part('creatures') + part('spawning') >= some) tips.push({ weight: part('creatures') + part('spawning'), title: 'Creatures and items take a lot of time', text: 'Look at the crowded places below: farms with many animals and items on the ground are the usual cause.' });
  if (part('machines') >= some) tips.push({ weight: part('machines'), title: 'Hoppers and other working blocks take a lot of time', text: 'Large sorting systems are the usual cause. Hoppers with a chest or composter on top work less.' });
  if (part('blocks') >= some) tips.push({ weight: part('blocks'), title: 'Redstone, water and growing plants take a lot of time', text: 'A redstone clock that never stops is the usual cause.' });
  if (part('chunks') >= some || (state !== 'good' && viewDistance > 10)) tips.push({ weight: part('chunks') || 5, title: 'Loading the land takes a lot of time', text: 'Players see less far with a lower view distance, but it helps at once.', page: 'settings', action: 'Change the view distance' });
  if (state !== 'good' && simulationDistance > 8 && found.players > 3) tips.push({ weight: 4, title: 'The game runs far around every player', text: 'A simulation distance of 6 is enough for most servers. It is in the server settings.', page: 'settings', action: 'Change the distance' });
  if (found.cleaning > found.seconds * 30 || found.memory > 92) tips.push({ weight: found.cleaning / Math.max(1, found.ticks) + 5, title: 'The memory is nearly full', text: 'Java stops the game again and again to make room. Give the server more memory.', page: 'settings', action: 'Change the memory' });
  if (state !== 'good' && !tips.length) tips.push({ weight: 0, title: 'No single cause stands out', text: 'The computer may be busy with something else. Close other programs, then measure again while it lags.' });
  return { state, tips: tips.sort((a, b) => b.weight - a.weight).slice(0, 4).map(({ weight, ...tip }) => tip) };
}

/** For the problem report. */
function asText(found) {
  const list = (all) => all.map((one) => `${one.name} ${one.ms} ms`).join(', ') || 'none';
  return [`Ticks: ${found.average} ms on average, ${found.worst} ms at worst, ${found.tps} per second, ${found.players} players`,
    `Memory: ${found.memory}%, ${found.cleaning} ms spent on cleaning in ${found.seconds} s`,
    `Plugins: ${list(found.plugins)}`, `Minecraft: ${list(found.parts)}`,
    ...found.places.slice(0, 3).map((one) => `Crowded chunk: ${one.things} creatures and items (${one.most || 'none'}), ${one.hoppers} hoppers, ${one.machines} other working blocks`)];
}

module.exports = { advise, asText, isLagLine, parse };
