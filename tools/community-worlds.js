'use strict';

/*
 * The worlds that players sent in (community/worlds/<id>.zip). "node tools/community-worlds.js" looks through all of
 * them and says what is wrong; the website is built with publish(), which puts them next to a list for the launcher.
 * Needs the packages of launcher/ (npm ci in there).
 */

const fs = require('node:fs');
const path = require('node:path');
const core = path.join(__dirname, '..', 'launcher', 'src', 'main', 'core');
const community = require(path.join(core, 'community'));
const { sha256 } = require(path.join(core, 'net'));

const FOLDER = path.join(__dirname, '..', 'community', 'worlds');

/** Every file there: { file, id, told } or { file, problem }. */
async function look(folder = FOLDER) {
  const out = [];
  for (const file of fs.readdirSync(folder).filter((name) => !name.startsWith('.') && name !== 'README.md').sort()) {
    try {
      const id = file.replace(/\.zip$/, '');
      if (id === file || !community.ID.test(id)) throw new Error('Name it like jungle-jumps.zip: small letters, digits and hyphens.');
      out.push({ file, id, told: await community.inspect(path.join(folder, file)) });
    } catch (error) {
      out.push({ file, problem: error.message });
    }
  }
  return out;
}

/** One that is broken is left out, so that it does not hold up the others. */
async function publish(target, folder = FOLDER) {
  fs.mkdirSync(target, { recursive: true });
  const worlds = [];
  for (const { file, id, told, problem } of await look(folder)) {
    if (problem) { console.error(`${file}: ${problem}`); continue; }
    fs.copyFileSync(path.join(folder, file), path.join(target, file));
    worlds.push({ id, ...told, size: fs.statSync(path.join(folder, file)).size, sha256: await sha256(path.join(folder, file)) });
  }
  fs.writeFileSync(path.join(target, 'list.json'), JSON.stringify({ worlds }, null, 1));
}

module.exports = { look, publish };

if (require.main === module) {
  look(process.argv[2]).then((all) => {
    for (const { file, told, problem } of all) console.log(problem ? `✗ ${file}: ${problem}` : `✓ ${file}: ${told.name} by ${told.by}, Minecraft ${told.minecraft}`);
    if (all.some((one) => one.problem)) process.exitCode = 1;
  });
}
