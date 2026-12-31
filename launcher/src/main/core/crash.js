'use strict';

/**
 * Why a server did not come up or fell over, in words that help: { id, title, text, page, action, plugin }. `page` is
 * where the launcher can do something about it. The first cause that fits wins, so the exact ones stand first.
 */

const CAUSES = [
  { id: 'client-mod', test: /invalid dist DEDICATED_SERVER|Cannot load class .{0,80} in environment type SERVER/,
    title: 'A mod only works in the players’ own game', text: 'It tried to draw something, which a server can not do. The console names it. Switch it off here; players can keep it in their own game.', page: 'plugins', action: 'See the mods' },
  { id: 'mods', test: /Incompatible mods? (?:set|found)|Some of your mods are incompatible|Missing or unsupported mandatory dependencies|Mod resolution (?:failed|encountered)/i,
    title: 'The mods do not fit together', text: 'One of them needs another mod that is missing, or is made for another version. The console says which one.', page: 'plugins', action: 'See the mods' },
  { id: 'no-memory-here', test: /Could not reserve enough space|insufficient memory for the Java Runtime|There is insufficient memory|error='(?:Cannot allocate memory|The paging file is too small)/i,
    title: 'This computer has too little free memory', text: 'Java could not get the memory that is set for this server. Close other programs, or give the server less.', page: 'settings', action: 'Change the memory' },
  { id: 'memory', test: /OutOfMemoryError/,
    title: 'The server ran out of memory', text: 'It needed more than it was given. Give it more, lower the view distance, or remove plugins you do not need.', page: 'settings', action: 'Change the memory' },
  { id: 'port', test: /FAILED TO BIND TO PORT|Address already in use/i,
    title: 'Something else uses the same port', text: 'Most likely another Minecraft server is still on. Close it, or give this server another port.', page: 'settings', action: 'Change the port' },
  { id: 'locked', test: /DirectoryLock|already locked|session\.lock/i,
    title: 'The world is already open', text: 'Another server is using the same world, perhaps one that did not close properly. Close it, or restart this computer.' },
  { id: 'disk', test: /No space left on device|not enough space on the disk|There is not enough space/i,
    title: 'The disk is full', text: 'Free some space and start again. Old backups are the quickest thing to delete.', page: 'backups', action: 'See the backups' },
  { id: 'download', test: /UnknownHostException|Failed to download|Unable to download/i,
    title: 'Something could not be downloaded', text: 'The server gets some of its files at the first start. Check your internet connection and start again.' },
  { id: 'newer-world', test: /(?:World|chunk|level).{0,80}(?:newer version|saved with a newer|was last (?:opened|saved) in (?:a )?newer)|Server attempted to load (?:chunk|world) saved with newer version/i,
    title: 'The world comes from a newer Minecraft', text: 'A world can not go back to an older Minecraft. Move the server to the newer version, or go back to a backup from before.', page: 'backups', action: 'See the backups' },
  { id: 'java', test: /UnsupportedClassVersionError|requires running the server with Java|Unsupported Java detected/i,
    title: 'Something needs a newer Java', text: 'Usually a plugin that was made for a newer Minecraft. Look for a version of it that fits yours, or switch it off.', page: 'plugins', action: 'See the plugins' },
  { id: 'world', test: /(?:Failed to load|Couldn't load|Exception reading) .{0,40}(?:level\.dat|level data|world)|level\.dat.{0,60}(?:corrupt|ZipException|EOFException)|RegionFile.{0,80}(?:corrupt|invalid)/i,
    title: 'Part of the world can not be read', text: 'A file of the world is damaged, for example because the computer went off while it was being saved. Go back to a backup.', page: 'backups', action: 'See the backups' },
  { id: 'stuck', test: /The server has stopped responding|Paper(?:MC)? Watchdog|A single server tick took/i,
    title: 'The server hung', text: 'It did not get on for about a minute and was ended. Often a plugin or a very large machine is the cause, or the computer was busy with something else.', page: 'plugins', action: 'See the plugins' },
  { id: 'native', test: /A fatal error has been detected by the Java Runtime Environment/,
    title: 'Java itself crashed', text: 'This is rare and mostly comes from the computer: memory that fails, or a processor that is overclocked. If it happens again, ask for help with the report.' },
];

const NAME = '[A-Za-z0-9_.+-]{2,40}';
/* Where a plugin is named as the one that went wrong, best first. */
const BLAMED = [
  new RegExp(`Could not load '(?:plugins[\\\\/])?(${NAME}?)(?:-[\\d][^'\\\\/]*)?\\.jar'`),
  new RegExp(`Error occurred while enabling (${NAME}) v`),
  new RegExp(`Could not pass event \\w+ to (${NAME}) v`),
  new RegExp(`(?:Task #\\d+ for|Plugin) (${NAME}) v?\\S* ?generated an exception`),
];
/* Failures of a plugin that explain why the whole server is gone, not just a line somewhere. */
const TOOK_IT_DOWN = /Encountered an unexpected exception|Failed to start the minecraft server|Exception in server tick loop|This crash report has been saved to|Preparing crash report/;
/* A line of a stack trace names the jar it is in: "at Shop-2.1.jar//com.example.Shop.tick(Shop.java:10)". */
const IN_JAR = new RegExp(`^\\s*at (${NAME}?)(?:-[\\d][^/]*)?\\.jar//`);

function blamed(lines) {
  const from = lines.findLastIndex((line) => TOOK_IT_DOWN.test(line));
  if (from < 0) return null;
  for (const line of lines.slice(from, from + 40)) {
    const jar = IN_JAR.exec(line)?.[1];
    if (jar && !/^(paper|cubora)$/i.test(jar)) return jar;
  }
  const near = lines.slice(Math.max(0, from - 60), from + 40);
  for (const pattern of BLAMED) {
    const name = near.map((line) => pattern.exec(line)?.[1]).findLast(Boolean);
    if (name && !/^cubora$/i.test(name)) return name;
  }
  return null;
}

/** @param {string[]} all lines of the console, the newest last. `ready`: it had been running. */
function explain(all, { ready = false, code = null } = {}) {
  // Players can write anything into the chat, also the words this looks for.
  const lines = all.slice(-400).filter((line) => !/^\[[\d:]+ INFO\]: (?:\[Not Secure\] )?</.test(line));
  const text = lines.join('\n');
  const cause = CAUSES.find((one) => one.test.test(text));
  if (cause) {
    const { test, ...told } = cause;
    return told;
  }
  const plugin = blamed(lines);
  if (plugin) {
    return { id: 'plugin', plugin, title: `The plugin ${plugin} went wrong`, text: 'Switch it off and start again. If it then works, look for a newer version of this plugin.', page: 'plugins', action: 'See the plugins' };
  }
  if (code !== null && [137, 143, -1, 1073807364].includes(code)) {
    return { id: 'killed', title: 'The server was ended from outside', text: 'Something closed Java: the Task Manager, a shutdown, or a program that cleans up. Start it again.' };
  }
  return {
    id: 'unknown', title: ready ? 'The server stopped by itself' : 'The server closed while it was starting',
    text: 'The launcher does not know this problem. Copy the report and ask on our Discord, or give it to an AI and ask what it means.',
  };
}

module.exports = { explain };
