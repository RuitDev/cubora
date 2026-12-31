'use strict';

/** What happened in the game, read from the console of a server without Cubora. The same words with every loader. */

const LINE = /^\[[^\]]+\] \[Server thread\/INFO\](?: \[[^\]]*\])?: (?:System chat: )?(.*)$/;
const CHAT = /^(?:\[Not Secure\] )?<([A-Za-z0-9_]{1,16})> (.+)$/;
const CAME = /^([A-Za-z0-9_]{1,16}) (joined|left) the game$/;
const DONE = /^([A-Za-z0-9_]{1,16}) has (?:made the advancement|completed the challenge|reached the goal) \[(.+)\]$/;
/* How each of Minecraft's messages about a death goes on after the name. Some mods add their own, mostly with "was". */
const DIED = /^([A-Za-z0-9_]{1,16}) ((?:was (?:\w+ ){1,3}(?:by|to|on|in|off|from|while|with|at|too)\b|was (?:killed|pricked|obliterated|squashed|skewered|impaled|frozen|burned|slain|shot|blown|doomed|struck)|died\b|drowned|fell (?:from|off|out|while|too)|hit the ground|experienced kinetic|blew up|suffocated|starved|burned to death|went (?:up in flames|off with a bang)|walked into|tried to swim|withered away|froze to death|left the confines|didn't want to live|discovered the floor).*)$/;

/** { kind: chat | join | leave | advancement | death, name, text }, or null. Only for players who are on. */
function read(line, players) {
  const text = LINE.exec(line)?.[1];
  if (!text) return null;
  let found = CHAT.exec(text);
  if (found) return players.has(found[1]) ? { kind: 'chat', name: found[1], text: found[2] } : null;
  found = CAME.exec(text);
  if (found) return { kind: found[2] === 'joined' ? 'join' : 'leave', name: found[1], text: '' };
  found = DONE.exec(text);
  if (found) return players.has(found[1]) ? { kind: 'advancement', name: found[1], text: found[2] } : null;
  found = DIED.exec(text);
  return found && players.has(found[1]) ? { kind: 'death', name: found[1], text: found[2] } : null;
}

/** The text of a line that a command answered with, or null. */
function answer(line) {
  const text = LINE.exec(line)?.[1];
  return text && !CHAT.test(text) && !CAME.test(text) ? text : null;
}

module.exports = { answer, read };
