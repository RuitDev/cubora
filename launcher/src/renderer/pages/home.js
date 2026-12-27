'use strict';

/* The first page of a server: is it on, who plays, what next. */

function homePage() {
  const { server, paper, waitingWorlds, waiting, features } = app.state;
  const on = server.state === 'running';
  return h('section.home',
    tourOffer(),
    h('div.hero', { className: `hero ${stateClass(server)}` },
      h('div', h('h1', app.state.name),
        h('div.badges',
          h('p.badge.state', h('i.dot'), stateName(server)),
          h('p.badge', `Minecraft ${paper.version}`),
          on && server.ready && h('p.badge', 'On for ', h('span', { id: 'uptime' }, duration(Date.now() - server.startedAt))))),
      h('div.row', powerButtons()),
      startingPanel()),
    sharedHint(),
    waitingWorlds.length > 0 && server.state === 'stopped' && h('p.hint', `${waitingWorlds.length === 1 ? 'One world is' : `${waitingWorlds.length} worlds are`} made at the next start${app.state.waitingNoLobby ? '' : ', and a lobby where players choose between them'}. This can take some minutes.`),
    waiting > waitingWorlds.length && features && server.state === 'stopped' && h('p.hint', `${waiting - waitingWorlds.length} ${waiting - waitingWorlds.length === 1 ? 'change is' : 'changes are'} waiting for the next start.`),
    homeTodo().map(([text, label, run]) => h('div.hint.line', h('span', text), h('button.small', { onclick: run }, label))),
    consolePanel(),
    howToJoinPanel(),
    phoneCard(),
    statsPanel(),
    homeCode());
}

/** Stands out at the top until the walk through the menu has been taken once. */
function tourOffer() {
  if (['offered', 'on', 'over'].includes(tourState().status)) return null;
  return h('button.primary.big.wide', { id: 'tour-offer', onclick: () => startTour() }, 'Show me all the options, one by one');
}

/** While it starts: what is happening, how long it takes, and that nobody can join yet. */
function startingPanel() {
  const { server, waitingWorlds } = app.state;
  if (server.state !== 'starting' && (server.state !== 'running' || server.ready)) return null;
  const building = server.first || waitingWorlds.length > 0;
  return h('div.coming', { id: 'coming', role: 'status' },
    h('div.line', h('span.runner', { 'aria-hidden': 'true' }, h('i.head-of'), h('i.body-of'), h('i.leg'), h('i.leg')),
      h('p', h('strong', building ? 'Getting ready. Your worlds are being built.' : 'Getting ready.'))),
    h('progress', { max: 100, value: startedSoFar() }),
    h('p.help', h('span', { id: 'coming-left' }, startLeft()), h('span', ' Nobody can join yet. You get a message when they can.')));
}

function startLeft() {
  const { startedAt, expectedMs } = app.state.server;
  const left = startedAt + expectedMs - Date.now();
  return left > 0 ? `Ready in ${roughly(left)}.` : 'It takes a little longer than usual.';
}

/** Never full before it is ready: the time is a guess. */
const startedSoFar = () => Math.min(95, Math.round(((Date.now() - app.state.server.startedAt) / (app.state.server.expectedMs || 1)) * 100));

setInterval(() => {
  if (!$('coming-left')) return;
  $('coming-left').textContent = t(startLeft());
  $('coming').querySelector('progress').value = startedSoFar();
}, 1000);

const LAST_LINES = 5;

/** The end of the console, and a line to type a command in. */
function consolePanel() {
  return h('div.panel.last-lines',
    h('div.line', h('h2', 'Console'), h('button.link', { onclick: () => go('console') }, 'Open the console')),
    app.lines.length ? h('div.log', { id: 'last-log' }, app.lines.slice(-LAST_LINES).map(logLine)) : h('p.help', 'What the server says shows here.'),
    commandForm());
}

function drawLastLines() {
  if (app.page !== 'home') return;
  $('last-log')?.replaceChildren(...app.lines.slice(-LAST_LINES).map(logLine));
}

/** Only what should not wait: [what, button, what the button does]. */
function homeTodo() {
  const { server, settings, updates, canUpdate } = app.state;
  const to = (page) => () => go(page);
  const { tps } = (server.state === 'running' && app.values.stats) || {};
  return [
    typeof tps === 'number' && tps < 15 && ['The server is lagging. A shorter view distance helps most.', 'Server settings', to('settings')],
    settings['online-mode'] === 'false' && !passwordLoginOn() && ['Anyone can join under any name. Switch on password login.', 'Fix', to('settings')],
    updates?.launcher && [`A newer launcher is out: ${updates.launcher.version}.`, canUpdate ? 'Update' : 'Download', to('settings')],
  ].filter(Boolean);
}

/** Everything somebody needs to type to join, side by side. */
function howToJoinPanel() {
  const { addresses, friends, bedrock, paper, settings, server } = app.state;
  const port = addresses.port === 25565 ? '' : `:${addresses.port}`;
  const lan = addresses.lan[0];
  const way = (id, name, note, ...values) => h('div.way-box', { id }, h('strong', name), values, h('p.help', note));
  const settled = ['on', 'waiting'].includes(friends.phase) && friends.address;
  const phones = bedrock.on && bedrock.online && friends.phase !== 'off' && friends.bedrock.address;
  return h('div.panel.lines', { id: 'how-to-join' },
    h('header.line', h('h2', 'How to join'), h('button.link', { onclick: () => go('join') }, 'More about joining')),
    h('div.ways',
      way('home-ip', 'Java', settled ? 'For friends anywhere' : lan ? 'Only on your Wi-Fi so far' : 'Only on this computer so far', copyable(settled ? friends.address : `${lan || 'localhost'}${port}`)),
      way('home-bedrock', 'Bedrock', !bedrock.on ? 'Phones and consoles: off so far' : phones ? 'Phones and consoles, anywhere' : 'Phones and consoles, on your Wi-Fi so far',
        bedrock.on && (phones || lan) && [copyable(phones || lan), h('div.row', h('span', 'Port'), copyable(String(bedrock.port)))],
        !phones && getBedrockButton()),
      way('home-version', 'Version', 'Everyone needs this one', copyable(paper.version))),
    !settled && h('div.join-status', friendsStatus()),
    h('p.help', h('span', 'On this computer: '), h('code', `localhost${port}`),
      settings['white-list'] === 'true' ? h('span', ' Only people you allow can join. ') : h('span', ' Anyone who knows the address can join. '),
      h('button.link', { onclick: () => go('players') }, settings['white-list'] === 'true' ? 'Allow your friends' : 'Let in only people you allow')),
    server.state === 'stopped' && h('p.help', 'The addresses work once the server is on.'));
}

/** How the running server is doing, asked every few seconds while Home or Worlds shows. */
async function readStats() {
  const id = app.state.open;
  if (app.state.server?.state !== 'running' || app.readingStats) return;
  app.readingStats = true;
  try {
    const stats = await call('stats');
    if (app.state.open !== id) return;
    app.values.stats = stats;
    if (app.page === 'home') $('stats')?.replaceWith(statsPanel());
    const worlds = await call('worldLoad');
    if (app.state.open !== id) return;
    const first = !app.values.load;
    app.values.load = worlds;
    if (app.page !== 'worlds' || !worlds) return;
    if (first) render(); else $('load')?.replaceWith(loadPanel());
  } catch { /* the server is stopping; the next round tells */ } finally {
    app.readingStats = false;
  }
}

/** Where the server's work goes. The counts are what is there; the share is worked out from them. */
function loadPanel() {
  const worlds = app.values.load;
  if (!worlds) return null;
  const busy = worlds.filter((one) => one.players || one.chunks || one.things);
  const empty = worlds.filter((one) => !busy.includes(one));
  return h('div.panel', { id: 'load' }, h('h2', 'What each world costs'),
    busy.length > 0 && h('table.load',
      h('thead', h('tr', ['World', 'Share', 'Players', 'Chunks', 'Creatures and items'].map((name) => h('th', name)))),
      h('tbody', busy.map((one) => {
        const bar = h('div.bar', h('i'));
        bar.firstChild.style.width = `${one.share}%`;
        return h('tr', { title: one.busiest ? `Most around ${one.busiest} (${one.near})` : '' },
          h('td', one.name), h('td.share', bar, h('span', `${one.share}%`)), h('td', one.players), h('td', one.chunks), h('td', one.things));
      }))),
    empty.length > 0 && h('p.help', `Nothing loaded in ${empty.map((one) => one.name).join(', ')}.`),
    h('p.help', 'The share is an estimate from loaded chunks, creatures and items; Minecraft does not measure worlds. Hold the mouse over a world to see who it is busiest around.'));
}

/** A number that matters, with how full it is. */
function tile(name, value, note, share = null, tone = '') {
  const bar = share !== null && h('div.bar', h('i'));
  if (bar) bar.firstChild.style.width = `${Math.round(Math.max(0, Math.min(1, share)) * 100)}%`;
  return h('div.tile', { className: `tile ${tone}` }, h('p.help', name), h('p.figure', value), bar, h('p.help', note));
}

/** Only once the server is ready: while it starts, the numbers say nothing. */
function statsPanel() {
  const { server, settings, memoryMb } = app.state;
  if (server.state !== 'running' || !server.ready) return h('div', { id: 'stats' });
  const { tps, memory, processor } = app.values.stats || {};
  const known = (value) => value !== null && value !== undefined;
  const [speed, tone] = !known(tps) ? [null, ''] : tps >= 19 ? ['Good', 'good'] : tps >= 15 ? ['A bit slow', 'slow'] : ['Lagging', 'bad'];
  const max = Number(settings['max-players']) || null;
  const allowed = memoryMb * 1024 * 1024;
  const names = server.players.map((one) => one.name).join(', ');
  return h('div.tiles', { id: 'stats' },
    tile('Players', `${server.players.length} of ${max ?? '?'}`, names ? raw(names) : 'on right now', max ? server.players.length / max : 0),
    tile('Speed', speed || '…', speed ? `${tps.toFixed(1)} of 20 ticks a second` : '20 ticks a second is full speed', speed ? tps / 20 : 0, tone),
    tile('Memory', memory ? size(memory) : '…', `of ${gigabytes(memoryMb)} allowed`, memory ? memory / allowed : 0, memory > allowed * 1.2 ? 'slow' : ''),
    tile('Processor', known(processor) ? `${processor}%` : '…', `of 100% of this computer`, known(processor) ? processor / 100 : 0, processor >= 90 ? 'slow' : ''));
}

/** Off until wanted. */
function widgetPanel() {
  const info = app.values.widget;
  if (!info) return null;
  const change = (changes) => act(null, async () => {
    app.values.widget = await call('setWidget', changes);
    render();
    return true;
  });
  return h('div.panel', { id: 'widget' },
    h('label.line', h('span', h('strong', 'Desktop widget'), h('span.help.block', 'A small window with the server, players, lag, memory and IP. It stays on your desktop. Drag it where you like.')),
      toggle({ id: 'widget-on', checked: info.on, label: 'Desktop widget', onchange: (e) => change({ on: e.target.checked }) })),
    info.on && h('label.line', h('span', 'Keep it above other windows'),
      toggle({ id: 'widget-top', checked: info.onTop, label: 'Keep the widget above other windows', onchange: (e) => change({ onTop: e.target.checked }) })));
}

async function readWidget() {
  try {
    app.values.widget = await call('widget');
    if (app.page === 'launcher') render();
  } catch { /* the page works without it */ }
}
