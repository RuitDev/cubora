'use strict';

/** The daily restart, at a time of the user's clock such as "04:30". */

const TIME = /^([01]\d|2[0-3]):([0-5]\d)$/;
const WARN = [5, 1]; // minutes before

/** What is to do in this minute: a number of minutes to warn of, 0 to restart now, or null. */
function due(at, now = new Date()) {
  const match = TIME.exec(at || '');
  if (!match) return null;
  const left = (Number(match[1]) * 60 + Number(match[2]) - now.getHours() * 60 - now.getMinutes() + 1440) % 1440;
  return left === 0 || WARN.includes(left) ? left : null;
}

module.exports = { TIME, due };
