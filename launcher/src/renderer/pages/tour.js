'use strict';

/*
 * The tour: a walk through the menu, one page at a time, with a bar on top of the page. Where it stands is remembered on
 * this computer, so it goes on after closing the launcher or looking at another server.
 */

const TOUR = [
  ['home', 'Your server is here: start and stop it, type commands, and copy the address your friends type to join.'],
  ['worlds', 'What you play. Add a mode, or start a world over.'],
  ['features', 'Switch on homes, money, a shop and more. What is off is simply not there.'],
  ['plugins', 'Add other plugins to the server, or switch them off.'],
  ['sounds', 'Be the pig: record the sounds of the game with your friends.'],
  ['discord', 'Optional: your own bot joins the game chat with Discord and can build your Discord server.'],
  ['invite', 'Send friends one link to play, and choose who may switch the server on or help you.'],
  ['players', 'Who may join, who is an operator, and who is banned.'],
  ['join', 'Play together: get an address that works from anywhere.'],
  ['share', 'Let friends run the same server when you are away.'],
  ['console', 'Everything the server says, and a line for commands.'],
  ['files', 'Change the settings files of the server and its plugins, as a form or as text.'],
  ['logs', 'When something is wrong: find what makes it lag, search the logs, and copy a report.'],
  ['history', 'Who joined, who left, and who changed what.'],
  ['backups', 'Make a copy of your worlds, or go back to an older one.'],
  ['settings', 'Name, players, memory, passwords and updates.'],
  ['developer', 'For people who build their own additions.'],
  ['play', 'For playing elsewhere: who is on your friends’ servers, and copies of your own worlds.'],
  ['launcher', 'Language, theme and the colour of the buttons and icons.'],
  ['phone', 'Scan a code with your phone, then look after the server from the sofa. That is all!'],
];

/** A server with mods has fewer pages. */
const tourStops = () => TOUR.filter(([id]) => hasPage(id)).map(([id, text]) => (id === 'plugins' && app.state.loader ? [id, 'Add mods to the server, or switch them off.'] : [id, text]));

/** { status: 'offered' | 'on' | 'over', at, opened: the part of the menu the tour has unfolded } */
function tourState() {
  try {
    return JSON.parse(localStorage.getItem('tour')) || {};
  } catch {
    return {};
  }
}

const saveTour = (state) => localStorage.setItem('tour', JSON.stringify(state));

/** The menu entry the tour is at, or null. */
function tourStop() {
  const { status, at } = tourState();
  return status === 'on' ? tourStops()[at]?.[0] ?? null : null;
}

/** Asks once whether someone wants the tour; the question stays on Home until it is answered. */
function offerTour() {
  if (!tourState().status) saveTour({ status: 'offered' });
}

/** Shows one stop: its page, with its part of the menu unfolded. The part opened for the stop before closes again. */
function showStop(at) {
  const [page] = tourStops()[at];
  const { group } = PAGES[page];
  let { opened } = tourState();
  if (opened && opened !== group) {
    foldMenu(opened, false);
    opened = null;
  }
  if (group && !unfolded.has(group)) opened = group;
  saveTour({ status: 'on', at, opened });
  go(page);
  if (group) foldMenu(group, true); // after the menu is drawn, so that it slides
  $(`nav-${page}`)?.scrollIntoView({ block: 'nearest' });
}

const startTour = () => showStop(0);

function endTour() {
  const { opened } = tourState();
  if (opened) foldMenu(opened, false);
  saveTour({ status: 'over' });
  render();
}

/** The bar above the page: the question, the current stop, or on Home the way back to it. */
function tourBar() {
  const { status, at } = tourState();
  if (!app.state.open || !PAGES[app.page].name) return null;
  const bar = (title, text, ...buttons) => h('div.panel.line.tour', h('div', h('strong', title), h('p.help', text)), h('div.row', buttons));
  const skip = () => h('button', { id: 'tour-skip', onclick: endTour }, 'Skip tour');
  if (status === 'offered' && app.page === 'home') {
    return bar('Shall we show you around?', 'A walk through every page in the menu, one short stop each.',
      h('button', { id: 'tour-skip', onclick: endTour }, 'No thanks'), h('button.primary', { id: 'tour-start', onclick: startTour }, 'Show me around'));
  }
  if (status !== 'on' || !tourStops()[at]) return null;
  const [page, text] = tourStops()[at];
  const where = `${at + 1} of ${tourStops().length}`;
  if (app.page !== page) {
    return app.page === 'home' ? bar('The tour is waiting', `Next is ${where}.`, skip(), h('button.primary', { id: 'tour-resume', onclick: () => showStop(at) }, 'Go on')) : null;
  }
  const last = at === tourStops().length - 1;
  return bar(`${where}: ${pageName(page)}`, text, skip(),
    h('button', { id: 'tour-back', disabled: at === 0, onclick: () => showStop(at - 1) }, 'Back'),
    h('button.primary', { id: 'tour-next', onclick: () => (last ? endTour() : showStop(at + 1)) }, last ? 'Done' : 'Next'));
}
