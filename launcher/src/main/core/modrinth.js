'use strict';

/** Finds plugins on modrinth.com, a free and open library of plugins and mods. */

const path = require('node:path');
const sources = require('./sources');
const { OLDEST, compareVersions } = require('./paper');
const { UserError, download, getJson } = require('./net');

const PAPER = ['paper', 'spigot', 'bukkit'];
/** What a server with this loader can run; without one it is Paper. */
const loadersOf = (loader) => (loader ? [loader] : PAPER);
const ID = /^[A-Za-z0-9_-]{1,64}$/;

const query = (values) => Object.entries(values).map(([key, value]) => `${key}=${encodeURIComponent(value)}`).join('&');

async function search(text, minecraft, loader = null) {
  const facets = [[loader ? 'project_type:mod' : 'project_type:plugin'], [`versions:${minecraft}`], loadersOf(loader).map((one) => `categories:${one}`),
    ...(loader ? [['server_side:required', 'server_side:optional']] : [])];
  const { hits } = await getJson(`${sources.modrinth}/search?${query({ query: String(text).slice(0, 100), facets: JSON.stringify(facets), limit: 15 })}`);
  return hits.map((hit) => ({ id: hit.project_id, name: hit.title, text: hit.description, downloads: hit.downloads }));
}

/** The newest file of a project for this Minecraft: a finished release when there is one. */
async function newest(id, minecraft, loader = null) {
  if (!ID.test(id)) throw new UserError(loader ? 'Unknown mod.' : 'Unknown plugin.');
  const versions = await getJson(`${sources.modrinth}/project/${id}/version?${query({ loaders: JSON.stringify(loadersOf(loader)), game_versions: JSON.stringify([minecraft]) })}`);
  const version = versions.find((one) => one.version_type === 'release') || versions[0];
  const file = version?.files.find((one) => one.primary) || version?.files[0];
  if (!file || !/\.jar$/i.test(file.filename)) return null;
  return {
    version: version.version_number, file: path.basename(file.filename), url: file.url, sha512: file.hashes.sha512, size: file.size,
    needs: version.dependencies.filter((one) => one.dependency_type === 'required' && one.project_id).map((one) => one.project_id),
  };
}

/** Downloads a plugin and what it needs into `folder`. Resolves with the files, the one asked for last. */
async function fetchPlugin(id, minecraft, folder, options, loader = null, seen = new Set()) {
  if (seen.has(id) || seen.size > (loader ? 30 : 8)) return [];
  seen.add(id);
  const found = await newest(id, minecraft, loader);
  if (!found) throw new UserError(`There is no version of this ${loader ? 'mod' : 'plugin'} for Minecraft ${minecraft}.`);
  const needed = [];
  for (const one of found.needs) needed.push(...await fetchPlugin(one, minecraft, folder, options, loader, seen));
  const file = path.join(folder, found.file);
  await download(found.url, file, { sha512: found.sha512, size: found.size, ...options });
  return [...needed, file];
}

// ---- modpacks ------------------------------------------------------------------------------------------

const PACK_LOADERS = ['fabric', 'neoforge', 'forge'];
const runs = (minecraft) => /^\d+(\.\d+)+$/.test(minecraft) && compareVersions(minecraft, OLDEST) >= 0;

/** Modpacks that also work on a server, for a Minecraft the launcher can run. */
async function searchPacks(text) {
  const facets = [['project_type:modpack'], PACK_LOADERS.map((one) => `categories:${one}`), ['server_side:required', 'server_side:optional', 'server_side:unknown']];
  const { hits } = await getJson(`${sources.modrinth}/search?${query({ query: String(text).slice(0, 100), facets: JSON.stringify(facets), limit: 40 })}`);
  return hits.filter((hit) => hit.server_side !== 'unsupported' && hit.versions.some(runs)).slice(0, 15).map((hit) => ({
    id: hit.project_id, name: hit.title, text: hit.description, downloads: hit.downloads, minecraft: hit.versions.filter(runs).sort(compareVersions).at(-1),
  }));
}

/** The file of one version, as `download` needs it. */
function fileOf(version) {
  const file = version.files.find((one) => one.primary) || version.files[0];
  if (!file) throw new UserError('Modrinth has no file for this.');
  return { file: path.basename(file.filename), url: file.url, sha1: file.hashes.sha1, sha512: file.hashes.sha512, size: file.size };
}

/** The newest version of a pack that the launcher can run: a finished one when there is one. */
async function newestPack(id) {
  if (!ID.test(id)) throw new UserError('Unknown modpack.');
  const versions = (await getJson(`${sources.modrinth}/project/${id}/version?${query({ loaders: JSON.stringify(PACK_LOADERS) })}`)).filter((one) => one.game_versions.some(runs));
  const version = versions.find((one) => one.version_type === 'release') || versions[0];
  if (!version) throw new UserError('There is no version of this modpack that the launcher can run.');
  return { version: version.id, ...fileOf(version) };
}

const some = (all, size = 100) => Array.from({ length: Math.ceil(all.length / size) }, (_, i) => all.slice(i * size, (i + 1) * size));

/** Files by the ids of their versions. What is gone from Modrinth is left out. */
async function byVersion(ids) {
  const found = [];
  for (const part of some(ids)) found.push(...await getJson(`${sources.modrinth}/versions?${query({ ids: JSON.stringify(part) })}`));
  return found.map((one) => ({ version: one.id, project: one.project_id, ...fileOf(one) }));
}

/** Where projects work: id -> { client, server }, each required, optional, unsupported or unknown. */
async function sides(ids) {
  const found = new Map();
  for (const part of some([...new Set(ids)])) for (const one of await getJson(`${sources.modrinth}/projects?${query({ ids: JSON.stringify(part) })}`)) found.set(one.id, { client: one.client_side, server: one.server_side });
  return found;
}

/** Which of these files Modrinth knows: sha1 -> { version, project, url, sha1, sha512, size }. */
async function byHash(hashes) {
  const answer = await getJson(`${sources.modrinth}/version_files`, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ hashes, algorithm: 'sha1' }) });
  return new Map(Object.entries(answer).flatMap(([hash, version]) => {
    const file = version.files.find((one) => one.hashes.sha1 === hash);
    // In a link only the version is named, so it has to be its main file.
    const main = fileOf(version);
    return file && main.sha1 === hash ? [[hash, { version: version.id, project: version.project_id, ...main }]] : [];
  }));
}

module.exports = { byHash, byVersion, fetchPlugin, newest, newestPack, search, searchPacks, sides };
