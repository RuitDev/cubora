'use strict';

/**
 * Who did what and when. Joining, leaving and commands come from the logs of the server, so what happened before this
 * page existed is there too; what is done in the launcher or on a paired phone is written to a small file of its own.
 */

const fs = require('node:fs');
const path = require('node:path');
const logs = require('./logs');

const FILE = path.join('launcher-data', 'history.jsonl');
const MAX_FILE = 512 * 1024;
const MAX_SHOWN = 500;
const NAME = '\\.?[A-Za-z0-9_]{1,17}';

const INFO = /^\[[^\]]*?(\d\d):(\d\d):(\d\d)[^\]]*\](?: \[[^\]]*\])*: (?:System chat: )?(.*)$/;
const CAME = new RegExp(`^(${NAME})\\[.*\\] logged in with entity id `);
const LEFT = new RegExp(`^(${NAME}) lost connection: (.*)$`);
const REFUSED = new RegExp(`^Disconnecting (${NAME}) \\(.*?\\): (.*)$`);
const COMMAND = new RegExp(`^(${NAME}) issued server command: /(.*)$`);
const TOLD = new RegExp(`^\\[(${NAME}): (.+)\\]$`); // what Minecraft tells operators about each other

/* Commands only staff can use, or that change something for others. */
const STAFF = new Set(('advancement attribute ban ban-ip banlist bossbar clear clone damage data datapack debug defaultgamemode deop difficulty effect enchant execute '
  + 'experience fill fillbiome forceload function gamemode gamerule give item jfr kick kill locate loot op pardon pardon-ip particle perf permission place playsound '
  + 'publish recipe reload restart return ride rotate save-all save-off save-on schedule scoreboard seed setblock setidletimeout setworldspawn spawnpoint spectate '
  + 'spreadplayers stop stopsound summon tag team teleport test tick time title tp transfer version weather whitelist worldborder xp '
  + 'plugins pl settings cubora audit announcements automation backup bundle vanish v invsee endersee freeze mute unmute tempban tempmute unban unmute warn unwarn '
  + 'maintenance rollback group groups worlds eco fly god heal feed speed setspawn setwarp delwarp crate crates security health staff sudo lp luckperms we co').split(' '));

/* Whatever stands behind these is private: a password or what somebody whispers. */
const PRIVATE = /^(login|l|register|reg|changepassword|changepw|password|unregister|msg|tell|w|whisper|r|reply|m|pm|mail|teammsg|tm|link)$/;

/** The command without what is private. */
function shortened(command) {
  const text = String(command).trim().replace(/^\//, '').slice(0, 300);
  const [word] = text.split(/\s/, 1);
  const bare = word.toLowerCase().replace(/^[\w-]+:/, '');
  return PRIVATE.test(bare) ? `/${word}${text.length > word.length ? ' …' : ''}` : `/${text}`;
}

const isStaff = (command) => STAFF.has(command.trim().split(/\s/, 1)[0].toLowerCase().replace(/^\/?(?:[\w-]+:)?/, ''));

/** Events of one log. `day` is the day it began, or null for the current one, which ended at `changed`. */
function read(lines, { day, changed }) {
  const out = [];
  let days = 0;
  let last = null;
  for (const line of lines) {
    const found = INFO.exec(line);
    if (!found) continue;
    const seconds = found[1] * 3600 + found[2] * 60 + Number(found[3]);
    if (last !== null && seconds < last - 3600) days++; // past midnight; lines of the same moment may be out of order
    last = seconds;
    const one = event(found[4]);
    if (one) out.push({ ...one, days, seconds });
  }
  const start = day ? new Date(`${day}T00:00:00`) : new Date(changed);
  if (!day) start.setDate(start.getDate() - days);
  return out.map(({ days: after, seconds, ...one }) => {
    const at = new Date(start.getFullYear(), start.getMonth(), start.getDate() + after, 0, 0, seconds);
    return { at: at.getTime(), ...one };
  });
}

function event(text) {
  let found = CAME.exec(text);
  if (found) return { kind: 'join', who: found[1] };
  found = LEFT.exec(text);
  if (found) return { kind: 'leave', who: found[1], detail: /^(?:Disconnected|Quitting)$/.test(found[2]) ? '' : found[2].slice(0, 200) };
  found = REFUSED.exec(text);
  if (found) return { kind: 'refused', who: found[1], detail: found[2].slice(0, 200) };
  found = COMMAND.exec(text);
  if (found) return { kind: isStaff(found[2]) ? 'staff' : 'command', who: found[1], detail: shortened(found[2]) };
  found = TOLD.exec(text);
  if (found) return { kind: 'staff', who: found[1], detail: found[2].slice(0, 200), told: true };
  return null;
}

/** How long each stay was, on the line where it ends. Oldest first. */
function withStays(events) {
  const since = new Map();
  for (const one of events) {
    if (one.kind === 'join') since.set(one.who, one.at);
    else if (one.kind === 'leave' && since.has(one.who)) {
      one.stayed = one.at - since.get(one.who);
      since.delete(one.who);
    }
  }
  return events;
}

/** Without what Minecraft tells about a command that the log has already. Oldest first. */
function withoutEchoes(events) {
  return events.filter((one, i) => {
    if (!one.told) return true;
    for (let at = i - 1; at >= 0 && one.at - events[at].at <= 2000; at--) if (events[at].who === one.who && !events[at].told && events[at].kind === 'staff') return false;
    return true;
  }).map(({ told, ...one }) => one);
}

const known = new Map(); // logs of earlier days do not change

async function fromLogs(serverDir) {
  const all = [];
  for (const log of logs.list(serverDir)) {
    const key = `${serverDir}|${log.name}|${log.size}|${log.changed}`;
    if (!known.has(key)) {
      const events = read(await logs.lines(serverDir, log), log);
      if (known.size > 200) known.clear();
      known.set(key, events);
    }
    all.push(...known.get(key));
  }
  return withoutEchoes(withStays(all.map((one) => ({ ...one })).sort((a, b) => a.at - b.at)));
}

// ---- what is done in the launcher --------------------------------------------------------------------

/* What each action is called here, and what of its arguments is told. Values are left out where they could be secret. */
const NOTED = {
  start: ['Started the server'], stop: ['Stopped the server'], restart: ['Restarted the server'], kill: ['Ended the server at once'],
  command: ['Typed a command', (line) => shortened(line)],
  player: ['Changed a player', (action, name) => `${{ allow: 'may join', disallow: 'may not join', op: 'operator', deop: 'no operator', ban: 'banned', pardon: 'unbanned', kick: 'kicked' }[action] || action}: ${name}`],
  saveSettings: ['Changed the server settings', (changes) => Object.keys(changes || {}).join(', ')],
  setFeature: ['Changed a feature', (key, value) => (/token|password|secret|webhook/i.test(key) ? key : `${key} = ${value}`)],
  setFeatures: ['Changed features', (ids, on) => `${(ids || []).join(', ')} = ${on}`],
  setInWorld: ['Changed a world', (id, key, value) => `${id}: ${key} = ${value}`], setRule: ['Changed a rule of the game', (id, on) => `${id} = ${on}`],
  createWorld: ['Made a world', (kind, name) => name || kind], renewWorld: ['Made a world new', (id) => id], worldTask: ['Changed a world', (task, id) => `${task}: ${id}`], startOver: ['Started over with a new map'],
  backup: ['Made a backup'], restoreBackup: ['Went back to a backup', (id) => id], deleteBackup: ['Deleted a backup', (id) => id],
  updatePaper: ['Changed the Minecraft version', (version) => version], updatePlugin: ['Updated Cubora'],
  addPlugins: ['Added plugins or mods', (files) => (files || []).map((one) => path.basename(String(one))).join(', ')], installPlugin: ['Added plugins or mods', (id) => id],
  removePlugin: ['Removed a plugin or mod', (file) => file], togglePlugin: ['Switched a plugin or mod', (file, on) => `${file} = ${on ? 'on' : 'off'}`],
  setPasswordLogin: ['Changed the password login', (on) => (on ? 'on' : 'off')], passwordCode: ['Made a password code', (name) => name],
  writeFile: ['Changed a file', (file) => file], renameFile: ['Renamed a file', (file, name) => `${file} → ${name}`],
  makeFolder: ['Made a folder', (folder, name) => [folder, name].filter(Boolean).join('/')], removeFile: ['Deleted a file', (file) => file], addFiles: ['Added files', (folder) => folder || '/'],
};

/** Writes down what was done. Never in the way of what was asked for. */
function note(root, who, action, args) {
  if (!Object.hasOwn(NOTED, action) || !root) return;
  try {
    const [, tell] = NOTED[action];
    const line = JSON.stringify({ at: Date.now(), who: String(who || '').slice(0, 60), action, detail: String(tell?.(...args) ?? '').slice(0, 300) });
    const file = path.join(root, FILE);
    fs.mkdirSync(path.dirname(file), { recursive: true });
    if (fs.statSync(file, { throwIfNoEntry: false })?.size > MAX_FILE) {
      const kept = fs.readFileSync(file, 'utf8').split('\n');
      fs.writeFileSync(file, kept.slice(Math.floor(kept.length / 2)).join('\n'));
    }
    fs.appendFileSync(file, `${line}\n`);
  } catch { /* the history is not worth failing for */ }
}

function fromLauncher(root) {
  let text;
  try { text = fs.readFileSync(path.join(root, FILE), 'utf8'); } catch { return []; }
  return text.split('\n').flatMap((line) => {
    try {
      const { at, who, action, detail } = JSON.parse(line);
      return Object.hasOwn(NOTED, action) ? [{ at, kind: 'launcher', who, what: NOTED[action][0], detail }] : [];
    } catch {
      return [];
    }
  });
}

// ---- what Cubora wrote down --------------------------------------------------------------------------

const HEAD = 'Cubora history: ';
const ENTRY = 'Cubora history entry: ';
const isHistoryLine = (text) => text.startsWith(HEAD) || text.startsWith(ENTRY);

function fromCubora(lines) {
  return lines.filter((line) => line.startsWith(ENTRY)).flatMap((line) => {
    try {
      const { id, at, who, what, target, detail } = JSON.parse(line.slice(ENTRY.length));
      return [{ id, at: at * 1000, kind: 'staff', who, detail: [what, target, detail].filter(Boolean).join(' · ') }];
    } catch {
      return [];
    }
  });
}

/** Everything together, the newest first. `kind`: all, joins, staff or command. */
function pick(events, { kind = 'all', text = '' } = {}) {
  const kinds = { joins: ['join', 'leave', 'refused'], staff: ['staff', 'launcher'], command: ['command', 'staff'] }[kind];
  const low = String(text).trim().toLowerCase();
  const fits = events.filter((one) => (!kinds || kinds.includes(one.kind)) && (!low || `${one.who} ${one.what || ''} ${one.detail || ''}`.toLowerCase().includes(low)))
    .sort((a, b) => b.at - a.at)
    .reduce((all, one) => { // the same thing again and again is one line
      const last = all.at(-1);
      if (last && one.detail && ['kind', 'who', 'what', 'detail'].every((key) => last[key] === one[key])) last.times = (last.times || 1) + 1;
      else all.push({ ...one });
      return all;
    }, []);
  return { events: fits.slice(0, MAX_SHOWN), more: fits.length > MAX_SHOWN };
}

module.exports = { fromCubora, fromLauncher, fromLogs, isHistoryLine, note, pick, read, shortened, withStays, withoutEchoes };
