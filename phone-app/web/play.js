'use strict';

/*
 * For whoever only plays: servers they join, who is on, and how to get in. Works without any launcher. A web page can
 * not ask a Minecraft server itself, so mcstatus.io does, and gets the address of the server for it.
 */

const STATUS = 'https://api.mcstatus.io/v2/status';
const PLAYS_KEPT = 'cubora-plays';
const PLAYS_MOST = 30;
const SERVER = /^(?=.{1,253}(:|$))[a-z0-9_]([a-z0-9_-]*[a-z0-9_])?(\.[a-z0-9_]([a-z0-9_-]*[a-z0-9_])?)*(:\d{1,5})?$/;
const BEDROCK_PORT = 19132;
const MODS = /^(Fabric|NeoForge|Forge) \d+(\.\d+)+$/;

/** An address as people type it, or null. */
function cleanAddress(text) {
  const address = String(text || '').trim().toLowerCase().replace(/^[a-z]+:\/\//, '').replace(/\/.*$/, '');
  return SERVER.test(address) && !(Number(address.split(':')[1]) > 65535) ? address : null;
}

/** The servers in a link the launcher made, see launcher/src/main/core/plays.js. Anybody can write such a link. */
function readPlays(text) {
  return String(text || '').split(',').slice(0, PLAYS_MOST).map((one) => {
    try {
      const [address, name, bedrock, mods] = one.split('~').map((part) => decodeURIComponent(part));
      const clean = cleanAddress(address);
      return clean && { address: clean, name: (name || clean).trim().slice(0, 60), bedrock: cleanAddress(bedrock) || '', ...(MODS.test(mods || '') && { mods }) };
    } catch {
      return null;
    }
  }).filter(Boolean);
}

const writePlays = (plays) => plays.map((one) => [one.address, one.name, one.bedrock, one.mods].slice(0, one.mods ? 4 : 3).map((part) => encodeURIComponent(part || '').replace(/~/g, '%7E')).join('~')).join(',');

/** The new ones at the end; a known address takes the newer name. */
const joinPlays = (plays, more) => [...plays.map((one) => more.find((other) => other.address === one.address) || one), ...more.filter((one) => !plays.some((other) => other.address === one.address))].slice(0, PLAYS_MOST);

async function askStatus(kind, address) {
  const response = await fetch(`${STATUS}/${kind}/${encodeURIComponent(address)}`, { signal: AbortSignal.timeout(20_000) });
  if (!response.ok) throw new Error('No answer');
  return response.json();
}

/** How a server is: { on, players, most, who, version, bedrock }, or null when nobody could be asked. */
async function statusOf({ address, bedrock }) {
  const [java, phones] = await Promise.all([askStatus('java', address), askStatus('bedrock', bedrock || address)].map((one) => one.catch(() => null)));
  if (!java && !phones) return null;
  const from = java?.online ? java : phones?.online ? phones : null;
  const text = (value) => (typeof value === 'string' ? value.slice(0, 60) : '');
  const number = (value) => (Number.isInteger(value) ? value : null);
  return {
    on: Boolean(from), players: number(from?.players?.online), most: number(from?.players?.max),
    who: (Array.isArray(java?.players?.list) ? java.players.list : []).map((one) => text(one?.name_clean)).filter((name) => /^[\w.]{1,20}$/.test(name)).slice(0, 12),
    version: text(java?.online ? java.version?.name_clean : ''), bedrock: phones?.online === true,
  };
}

/** Opens Minecraft on a phone or Windows with this server put into its list. */
function openInMinecraft({ address, name, bedrock }) {
  const [host, port] = (bedrock || address).split(':');
  return `minecraft://?addExternalServer=${encodeURIComponent(name.replace(/[|\\]/g, ' '))}|${host}:${port || BEDROCK_PORT}`;
}

if (typeof module !== 'undefined') module.exports = { cleanAddress, joinPlays, openInMinecraft, readPlays, statusOf, writePlays };
