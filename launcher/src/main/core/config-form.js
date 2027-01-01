'use strict';

/**
 * A settings file (.yml, .properties, .toml) as a form: which line holds which value. Only that part of the line is
 * changed, so comments and order stay. Lists and texts over several lines are left to the text view.
 */

const path = require('node:path');
const yaml = require('js-yaml');
const properties = require('./properties');

const MAX_FIELDS = 600;

const kindOf = (file) => ({ '.yml': 'yml', '.yaml': 'yml', '.properties': 'properties', '.toml': 'toml' })[path.extname(String(file)).toLowerCase()] || null;

const YML = /^(\s*)((?:"[^"]*"|'[^']*'|[^\s#'"[\]{},&*!|>%@`-][^:#]*?|-[^\s:][^:#]*?)):(?:(\s+)(.*))?$/;
const TOML = /^(\s*)([\w.-]+|"[^"]*")(\s*=\s*)(.*)$/;
/* A value in quotes, or a plain one up to a comment. */
const VALUE = /^("(?:[^"\\]|\\.)*"|'(?:[^']|'')*'|[^#]*?(?:#\S[^#]*?)*)(\s*(?:\s#.*)?)$/;

function plain(raw) {
  if (raw.startsWith('"')) {
    try { return JSON.parse(raw); } catch { return null; }
  }
  if (raw.startsWith('\'')) return raw.slice(1, -1).replace(/''/g, '\'');
  return raw;
}

function typeOf(raw) {
  if (/^(?:true|false)$/.test(raw)) return 'switch';
  return /^-?\d+(?:\.\d+)?$/.test(raw) ? 'number' : 'text';
}

/** { line, before, raw, after } of a line with one value on it, or null. */
function split(kind, text) {
  if (kind === 'properties') {
    const found = /^(\s*[^#!=:\s][^=:\s]*\s*[=:]\s?)(.*)$/.exec(text);
    return found && { before: found[1], raw: found[2], after: '' };
  }
  const found = (kind === 'yml' ? YML : TOML).exec(text);
  if (!found || found[4] === undefined) return null;
  const value = VALUE.exec(found[4]);
  if (!value || !value[1] || /^[[{|>&*!]/.test(value[1]) || (kind === 'toml' && /^(?:"""|''')/.test(found[4]))) return null;
  return { before: text.slice(0, text.length - found[4].length), raw: value[1], after: value[2] };
}

/** The values of a file in order: { line, path, type, value, help }. Null when it is not a file with settings. */
function fields(file, text) {
  const kind = kindOf(file);
  if (!kind) return null;
  const out = [];
  let help = [];
  let parents = []; // { indent, key }
  let table = [];
  let skipDeeper = null; // the lines of a text over several lines, or of a list
  for (const [line, row] of text.split(/\r?\n/).entries()) {
    const trimmed = row.trim();
    if (!trimmed) { help = []; continue; }
    const indent = row.length - row.trimStart().length;
    if (skipDeeper !== null && (indent > skipDeeper || (indent === skipDeeper && trimmed.startsWith('-')))) continue;
    skipDeeper = null;
    if (/^[#!]/.test(trimmed)) { help.push(trimmed.replace(/^[#!]+\s?/, '')); continue; }
    const about = help.join(' ').replace(/[#=-]{4,}/g, '').trim().slice(0, 300);
    help = [];
    if (kind === 'toml' && /^\[/.test(trimmed)) { table = [trimmed.replace(/^\[+\s*|\s*\]+.*$/g, '')]; continue; }
    if (kind === 'yml') {
      const key = YML.exec(row);
      if (!key) { skipDeeper = indent; continue; }
      parents = parents.filter((one) => one.indent < indent);
      const found = split(kind, row);
      if (!found) {
        const rest = (key[4] || '').trim();
        // Nothing behind it, or only a comment: a group. Anything else goes on in a way only the text view shows.
        if (!rest || rest.startsWith('#')) parents.push({ indent, key: plain(key[2].trim()) });
        else skipDeeper = indent;
        continue;
      }
    }
    const found = split(kind, row);
    if (!found) continue;
    const name = kind === 'properties' ? found.before.replace(/\s*[=:]\s?$/, '').trim() : plain((kind === 'yml' ? YML : TOML).exec(row)[2].trim());
    const value = kind === 'properties' ? Object.values(properties.parse(row))[0] ?? '' : plain(found.raw);
    if (value === null) continue;
    out.push({ line, path: [...table, ...parents.map((one) => one.key), name], type: typeOf(found.raw), value, help: about });
    if (out.length > MAX_FIELDS) return null; // the text view is quicker then
  }
  return out;
}

function written(kind, type, raw, value) {
  if (type === 'switch') return value === true || value === 'true' ? 'true' : 'false';
  const text = String(value).replace(/[\r\n]+/g, ' ');
  if (type === 'number' && /^-?\d+(?:\.\d+)?$/.test(text.trim())) return text.trim();
  if (kind === 'properties') return properties.parse(properties.change('', { a: text })).a === undefined ? '' : properties.change('', { a: text }).slice(2, -1);
  if (raw.startsWith('\'') && kind === 'yml') return `'${text.replace(/'/g, '\'\'')}'`;
  if (raw.startsWith('\'') && !text.includes('\'')) return `'${text}'`;
  if (kind === 'toml' || raw.startsWith('"')) return JSON.stringify(text);
  // Without quotes only when it reads as the same text again.
  try {
    if (yaml.load(`a: ${text}`)?.a === text) return text;
  } catch { /* needs quotes */ }
  return JSON.stringify(text);
}

/** The text with one value changed. */
function change(file, text, line, value) {
  const kind = kindOf(file);
  const rows = text.split('\n');
  const end = rows[line]?.endsWith('\r') ? '\r' : '';
  const found = kind && rows[line] !== undefined && split(kind, end ? rows[line].slice(0, -1) : rows[line]);
  if (!found) return text;
  rows[line] = `${found.before}${written(kind, typeOf(found.raw), found.raw, value)}${found.after}${end}`;
  return rows.join('\n');
}

/** What is wrong with the text, in one line with the place, or null. The server would not read such a file. */
function problem(file, text) {
  const type = path.extname(String(file)).toLowerCase();
  if (type === '.json' || type === '.mcmeta') {
    try { JSON.parse(text); return null; } catch (error) { return error.message.slice(0, 200); }
  }
  if (type !== '.yml' && type !== '.yaml') return null;
  try {
    yaml.loadAll(text);
    return null;
  } catch (error) {
    if (/unknown tag/.test(error.reason || '')) return null; // some plugins have their own
    return `Line ${(error.mark?.line ?? 0) + 1}: ${error.reason || 'this can not be read'}`;
  }
}

module.exports = { change, fields, kindOf, problem };
