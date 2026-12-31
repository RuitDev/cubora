'use strict';

/**
 * A folder of jars that a server loads: its plugins or its mods. Listing, adding, switching off and removing them. A
 * switched off one keeps its file under another ending, which no server loads. Settings and data always stay.
 */

const fs = require('node:fs');
const path = require('node:path');
const { UserError } = require('./net');

const OFF = '.off';

/**
 * @param kind { what: 'plugin' | 'mod', inspect(file) -> { name, version, key?, depend, ... } or throws words for the user,
 *   problems(info, minecraft) -> string[], missing(one, keys) -> string[], isOurs?(one), ours?: what is said about those }
 */
function jarFolder({ what, inspect, problems, missing, isOurs = () => false, ours = {} }) {
  const folderName = `${what}s`;

  function list(folder, minecraft) {
    let names;
    try {
      names = fs.readdirSync(folder);
    } catch {
      return [];
    }
    const found = names.filter((name) => /\.jar(\.off)?$/i.test(name)).map((file) => {
      const one = { file, on: !file.endsWith(OFF), name: file.replace(/\.jar(\.off)?$/i, ''), version: '', depend: [], problems: [] };
      try {
        const info = inspect(path.join(folder, file));
        Object.assign(one, { name: info.name, version: info.version, depend: info.depend, key: info.key, holds: info.holds });
        one.problems.push(...problems(info, minecraft));
      } catch (error) {
        one.problems.push(error.message);
      }
      one.key ||= one.name.toLowerCase();
      one.cubora = isOurs(one);
      return one;
    });
    const active = new Set(found.filter((one) => one.on).flatMap((one) => [one.key, ...(one.holds || [])]));
    for (const one of found) {
      const gone = one.on ? missing(one, active) : [];
      if (gone.length) one.problems.push(`Needs ${gone.join(' and ')}, which is not installed or switched off.`);
      delete one.holds;
    }
    return found.sort((a, b) => a.name.localeCompare(b.name));
  }

  /** The file of one of them, only if it really is in the folder and is not Cubora itself. */
  function pick(folder, minecraft, file) {
    const one = list(folder, minecraft).find((each) => each.file === file);
    if (!one) throw new UserError(`Unknown ${what}.`);
    if (one.cubora) throw new UserError(ours.change);
    return path.join(folder, one.file);
  }

  /**
   * Copies one into the folder, in place of an older one of the same name. `running` servers hold their files, so only
   * new ones can be added then. Returns what was added, with a warning when it may not work.
   */
  async function add(folder, source, { minecraft, running }) {
    if (!path.isAbsolute(source) || !/\.jar$/i.test(source)) throw new UserError(`A ${what} is a file that ends in .jar.`);
    const info = inspect(source);
    if (isOurs({ ...info, file: path.basename(source) })) throw new UserError(ours.add);
    await fs.promises.mkdir(folder, { recursive: true });
    const there = list(folder, minecraft);
    const old = there.filter((one) => one.key === (info.key || info.name.toLowerCase()));
    const target = path.join(folder, path.basename(source));
    const taken = there.find((one) => one.file === path.basename(source) && !old.some((same) => same.file === one.file));
    if (taken) throw new UserError(`There is already a different ${what} with the file name ${taken.file}. Rename the new file.`);
    if (running && (old.length || fs.existsSync(target))) throw new UserError(`${info.name} is already installed. Stop the server to replace it.`);
    await fs.promises.copyFile(source, `${target}.new`);
    for (const one of old) await fs.promises.rm(path.join(folder, one.file), { force: true });
    await fs.promises.rename(`${target}.new`, target);
    const [problem] = problems(info, minecraft);
    return { name: info.name, warning: problem ? `${info.name} may not work. ${problem}` : null };
  }

  async function remove(folder, minecraft, file) {
    await fs.promises.rm(pick(folder, minecraft, file));
  }

  async function setOn(folder, minecraft, file, on) {
    const source = pick(folder, minecraft, file);
    const target = on ? source.replace(/\.off$/, '') : source.endsWith(OFF) ? source : `${source}${OFF}`;
    if (source === target) return;
    if (fs.existsSync(target)) throw new UserError(`There is already a file with that name in the ${folderName} folder.`);
    await fs.promises.rename(source, target);
  }

  return { add, list, remove, setOn };
}

module.exports = { jarFolder };
