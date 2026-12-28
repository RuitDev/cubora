'use strict';

/** What this computer is made of, whether it can run a server, and a text to ask an AI with. Nothing is sent anywhere. */

const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const memoryTable = require('./memory-table');
const { run } = require('./run');

/** The names Windows gives in SMBIOSMemoryType. */
const MEMORY_TYPES = { 20: 'DDR', 21: 'DDR2', 24: 'DDR3', 26: 'DDR4', 34: 'DDR5', 29: 'LPDDR3', 30: 'LPDDR4', 35: 'LPDDR5' };
const NEEDED_DISK_GB = 5;
/** Computers from before about 2015: their single cores are slow, and that is what Minecraft needs most. */
const OLD = /\bL?P?DDR[23]?\b(?!\d)|\bi[357]-[1-4]\d{3}\b|\b(?:Core ?2|Pentium|Celeron|Atom|FX-\d{4}|Phenom|Athlon)\b/i;

const tidy = (text) => String(text || '').replace(/\((?:R|TM|C)\)/gi, '').replace(/\s+/g, ' ').trim().slice(0, 80);

/** What only the system itself knows. Everything here may be missing. */
async function details() {
  try {
    if (process.platform === 'win32') {
      const shell = path.join(process.env.SystemRoot || 'C:\\Windows', 'System32', 'WindowsPowerShell', 'v1.0', 'powershell.exe');
      const { stdout } = await run(shell, ['-NoProfile', '-NonInteractive', '-Command',
        '$m = Get-CimInstance Win32_PhysicalMemory | Select-Object -First 1; $c = Get-CimInstance Win32_ComputerSystem; $p = Get-CimInstance Win32_Processor | Select-Object -First 1; $o = Get-CimInstance Win32_OperatingSystem; '
        + '$d = try { (Get-Partition -DriveLetter $env:SystemDrive[0] | Get-Disk | Get-PhysicalDisk).MediaType } catch { "" }; '
        + '[pscustomobject]@{ type = $m.SMBIOSMemoryType; speed = $m.Speed; model = "$($c.Manufacturer) $($c.Model)"; cores = $p.NumberOfCores; system = $o.Caption; disk = "$d" } | ConvertTo-Json -Compress'], { timeout: 20_000 });
      const said = JSON.parse(stdout.trim());
      return {
        memoryType: [MEMORY_TYPES[said.type], said.speed && `${said.speed} MT/s`].filter(Boolean).join(' '), model: tidy(said.model).replace(/^(?:System manufacturer|To Be Filled).*$/i, ''),
        cores: Number(said.cores) || null, system: tidy(said.system).replace(/^Microsoft /, ''), disk: /^(SSD|HDD)$/.test(said.disk) ? said.disk : '',
      };
    }
    if (process.platform === 'linux') {
      const read = (file) => { try { return fs.readFileSync(file, 'utf8').trim(); } catch { return ''; } };
      const pairs = new Set([...read('/proc/cpuinfo').matchAll(/^physical id\s*: (\d+)[^]*?^core id\s*: (\d+)/gm)].map(([, chip, core]) => `${chip} ${core}`));
      return {
        model: tidy(`${read('/sys/devices/virtual/dmi/id/sys_vendor')} ${read('/sys/devices/virtual/dmi/id/product_name')}`),
        cores: pairs.size || null, system: tidy(/^PRETTY_NAME="?([^"\n]+)/m.exec(read('/etc/os-release'))?.[1]), memoryType: '', disk: '',
      };
    }
    const { stdout } = await run('sysctl', ['-n', 'hw.model', 'hw.physicalcpu'], { timeout: 10_000 });
    const [model, cores] = stdout.trim().split('\n');
    return { model: tidy(model), cores: Number(cores) || null, system: `macOS (Darwin ${os.release()})`, memoryType: '', disk: '' };
  } catch {
    return {};
  }
}

/**
 * Our own estimate, careful rather than kind: { verdict: good|small|no, players, memoryGb, notes }. `same` means that
 * Minecraft is played on the same computer. The numbers behind it are in docs/PERFORMANCE.md.
 */
function estimate({ totalMb, threads, disk = '', freeGb = null, same = true, bits64 = true, old = false }) {
  const total = Math.round(totalMb / 1024);
  const spare = total - (same ? memoryTable.SYSTEM_GB : 3); // the system alone needs about 3 GB
  const memoryGb = Math.min(8, Math.max(0, spare));
  const notes = [];
  if (!bits64) return { verdict: 'no', players: 0, memoryGb: 0, notes: ['It needs a 64-bit system.'] };
  if (memoryGb < 1 || threads < 2) {
    return { verdict: 'no', players: 0, memoryGb: 0, notes: [memoryGb < 1 ? (same && total - 3 >= 1 ? 'There is too little memory for the game and the server together. It can work if you play on another computer.' : 'It has too little memory for a server.') : 'The processor can do too little at the same time.'] };
  }
  let players = memoryTable.players(memoryGb * 1024, same ? Math.max(1, threads - 2) : threads);
  if (old && players > 10) players = 10;
  if (old) notes.push('It is an older computer. Start with a view distance of 6 to 8.');
  if (memoryGb < 2) players = Math.min(players, 3);
  if (threads < 4) { players = Math.min(players, 5); notes.push('The processor has few threads, so keep the view distance low.'); }
  if (disk === 'HDD') { players = Math.min(players, 10); notes.push('A hard disk is slow at loading new land. An SSD makes the biggest difference.'); }
  if (memoryGb < 2) notes.push('Memory is tight. Close other programs while you play.');
  if (freeGb !== null && freeGb < NEEDED_DISK_GB) notes.push(`Only ${freeGb} GB are free on the disk. Make room for at least ${NEEDED_DISK_GB} GB.`);
  return { verdict: players >= 10 ? 'good' : 'small', players, memoryGb: Math.min(memoryGb, players > 20 ? 4 : players > 10 ? 3 : 2), notes };
}

/** What somebody pastes into ChatGPT, Claude or another AI. `lines` describe the computer. */
function question(lines, { minecraft = '' } = {}) {
  return [
    'I want to run a Minecraft server for my friends on my own computer, and usually play Minecraft on it myself at the same time. Can it do that?',
    '',
    'The computer:',
    ...lines.map((line) => `- ${line}`),
    '',
    'What will run on it:',
    `- Cubora, a free program that sets up a Paper server${minecraft ? ` (Minecraft ${minecraft})` : ' (the newest Minecraft Java Edition)'} with one plugin, on Java 21 or newer. It is open source: https://github.com/RuitDev/cubora`,
    '- Measured: with 10 players the server needs about 2 GB of memory, with 20 about 3 GB. The system and the game itself need about 6 GB more if I play on the same computer.',
    '- Minecraft does most of its work on one processor core, so the speed of a single core counts more than how many there are.',
    '',
    'Please answer in simple, friendly words, short, and do not make it sound worse than it is:',
    '1. Can it run the server: yes, just about, or no?',
    '2. How many friends can play at once, if I play on this computer too, and if I play on another one?',
    '3. How much memory should I give the server, and which view distance should I choose (3 to 32)?',
    '4. What is the weakest part, and what is the cheapest thing that would help?',
    'If something about the computer is missing, look up what is usual for this model and say that you guessed.',
  ].join('\n');
}

async function check(folder = os.homedir()) {
  const cpus = os.cpus();
  const more = await details();
  const totalMb = Math.floor(os.totalmem() / 1024 / 1024);
  const threads = os.availableParallelism();
  let freeGb = null;
  try {
    const { bavail, bsize } = await fs.promises.statfs(folder);
    freeGb = Math.floor((bavail * bsize) / 1024 ** 3);
  } catch { /* then it is not mentioned */ }
  const facts = {
    Processor: `${tidy(cpus[0]?.model) || 'unknown'}, ${more.cores ? `${more.cores} cores, ` : ''}${threads} threads${cpus[0]?.speed ? `, ${(cpus[0].speed / 1000).toFixed(1)} GHz` : ''}`,
    Memory: `${Math.round(totalMb / 1024)} GB${more.memoryType ? ` ${more.memoryType}` : ''}`,
    ...(freeGb !== null && { Disk: `${freeGb} GB free${more.disk ? `, ${more.disk}` : ''}` }),
    System: `${more.system || os.type()} (${process.arch})`,
    ...(more.model && { Model: more.model }),
  };
  const known = { totalMb, threads, disk: more.disk, freeGb, old: OLD.test(`${more.memoryType || ''} ${facts.Processor}`), bits64: ['x64', 'arm64'].includes(process.arch) };
  return {
    facts, same: estimate({ ...known, same: true }), apart: estimate({ ...known, same: false }),
    question: question(Object.entries(facts).map(([name, value]) => `${name}: ${value}`)),
  };
}

/** For another computer, such as an old one in a cupboard: `text` is what the user knows about it. */
function checkOther({ memoryGb, threads, disk, text }) {
  const known = { totalMb: Math.max(1, Math.min(1024, Number(memoryGb) || 1)) * 1024, threads: Math.max(1, Math.min(256, Number(threads) || 1)), disk: disk === 'HDD' ? 'HDD' : disk === 'SSD' ? 'SSD' : '', old: OLD.test(String(text || '')) };
  const about = String(text || '').replace(/[\u0000-\u001f\u007f]+/g, ' ').trim().slice(0, 600);
  const lines = [about && `What I know about it: ${about}`, `Memory: ${known.totalMb / 1024} GB`, `Processor threads: ${known.threads}`, known.disk && `Disk: ${known.disk}`].filter(Boolean);
  return { same: estimate({ ...known, same: true }), apart: estimate({ ...known, same: false }), question: question(lines) };
}

module.exports = { check, checkOther, estimate, question };
