'use strict';

/* The first page of a server: is it on, who plays, what next. */

function homePage() {
  const { server, paper, waitingWorlds, waiting, features, loader } = app.state;
  const on = server.state === 'running';
  return h('section.home',
    tourOffer(),
    h('div.hero', { className: `hero ${stateClass(server)}` },
      h('div', h('h1', app.state.name),
        h('div.badges',
          h('p.badge.state', h('i.dot'), stateName(server)),
          h('p.badge', `Minecraft ${paper.version}`),
          loader && h('p.badge', `${loader.name} mods`),
          on && server.ready && h('p.badge', 'On for ', h('span', { id: 'uptime' }, duration(Date.now() - server.startedAt))))),
      h('div.row', powerButtons(), h('button.big', { id: 'home-invite', className: `big ${on ? 'primary' : ''}`, onclick: () => go('invite') }, 'Invite friends')),
      startingPanel()),
    thanksCard(),
    troublePanel(),
    server.asleep && (app.state.bedrock.on
      ? h('p.hint.warn', { id: 'asleep' }, h('strong', 'Phone and console players cannot wake the server by joining.'),
        app.state.wakeCommand ? ' Nobody is on, so it sleeps. They type /wake in your Discord, a Java player joins, or you press Wake it up.' : ' Nobody is on, so it sleeps. A Java player wakes it by joining, or press Wake it up.')
      : h('p.hint', { id: 'asleep' }, 'Nobody is on, so the server sleeps. Friends can join at any time: it wakes up by itself.')),
    sharedHint(),
    waitingWorlds.length > 0 && server.state === 'stopped' && h('p.hint', `${waitingWorlds.length === 1 ? 'One world is' : `${waitingWorlds.length} worlds are`} made at the next start${app.state.waitingNoLobby ? '' : ', and a lobby where players choose between them'}. This can take some minutes.`),
    waiting > waitingWorlds.length && features && server.state === 'stopped' && h('p.hint', `${waiting - waitingWorlds.length} ${waiting - waitingWorlds.length === 1 ? 'change is' : 'changes are'} waiting for the next start.`),
    homeTodo().map(([text, label, run]) => h('div.hint.line', h('span', text), h('button.small', { onclick: run }, label))),
    howToJoinPanel(),
    webMapPanel(),
    statsPanel(),
    awayLine(),
    phoneCard(),
    homeCode(),
    consolePanel());
}

/** Why it went off by itself, in plain words, with what helps. */
function troublePanel() {
  const { trouble } = app.state;
  if (!trouble) return null;
  return h('div.panel.warn', { id: 'trouble', role: 'alert' },
    h('div.line', h('h2', trouble.title), h('button.quiet', { id: 'trouble-close', title: 'Close', onclick: (event) => act(event, () => call('dropTrouble')) }, '×')),
    h('p', trouble.text),
    trouble.again && h('p.help', `This was at ${when(trouble.at)}. It was started again.`),
    h('div.row', trouble.page && h('button.primary', { id: 'trouble-fix', onclick: () => go(trouble.page) }, trouble.action),
      h('button', { id: 'trouble-report', onclick: (event) => act(event, async () => { await call('copyReport'); notice('ok', 'Copied. Paste it on our Discord, or into an AI and ask what is wrong. Addresses and passwords are left out, player names are not.'); }) }, 'Copy the report'),
      link('community', 'Ask on Discord')));
}

/** Once, after some time with friends. */
function thanksCard() {
  if (!app.state.thanks) return null;
  const close = (event) => act(event, () => call('dropThanks'));
  return h('div.panel', { id: 'thanks' },
    h('div.line', h('h2', 'Is it fun?'), h('button.quiet', { id: 'thanks-close', title: 'Close', onclick: close }, '×')),
    h('p', 'Cubora is free, and made by people who play too. A star helps others find it, and you can help to build it: with an idea, a world or a translation.'),
    supportButtons(),
    h('p.help', 'You see this only once. The links are always on the Launcher page.'));
}

/** Stands out at the top until the walk through the menu has been taken once. */
function tourOffer() {
  if (['offered', 'on', 'over'].includes(tourState().status)) return null;
  return h('button.primary.big.wide', { id: 'tour-offer', onclick: () => startTour() }, 'Show me around');
}

/** While it starts: what is happening, how long it takes, and that nobody can join yet. */
function startingPanel() {
  const { server, waitingWorlds } = app.state;
  if (server.state !== 'starting' && (server.state !== 'running' || server.ready)) return null;
  const building = (server.first && !app.state.loader) || waitingWorlds.length > 0;
  return h('div.coming', { id: 'coming', role: 'status' },
    h('div.line', h('span.runner', { 'aria-hidden': 'true' }, h('i.head-of'), h('i.body-of'), h('i.leg'), h('i.leg')),
      h('p', h('strong', building ? 'Getting ready. Your worlds are being built.' : 'Getting ready.'))),
    h('progress', { max: 100, value: startedSoFar() }),
    h('p.help', h('span', { id: 'coming-left' }, startLeft()), h('span', ' Nobody can join yet.')));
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

/** What many ask: does it run when this computer is off? */
function awayLine() {
  const { shared, loader } = app.state;
  if (shared || loader) return null; // sharedHint tells whose turn it is
  return h('div.panel.line', { id: 'home-away' }, h('span.away-icon', { 'aria-hidden': 'true' }, glyph('share')),
    h('div.grow', h('strong', 'Computer off? Friends can run it'), h('p.help', 'You take turns with the same world.')),
    h('button', { id: 'home-share', onclick: () => go('share') }, 'How it works'));
}

const LAST_LINES = 5;

/** The end of the console, and a line to type a command in. */
function consolePanel() {
  return h('div.panel.last-lines', fold('console', 'Console',
    h('button.link', { onclick: () => go('console') }, 'Open the whole console'),
    app.lines.length ? h('div.log', { id: 'last-log' }, app.lines.slice(-LAST_LINES).map(logLine)) : h('p.help', 'What the server says shows here.'),
    commandForm()));
}

function drawLastLines() {
  if (app.page !== 'home') return;
  $('last-log')?.replaceChildren(...app.lines.slice(-LAST_LINES).map(logLine));
}

// Building worlds and arenas keeps a server busy after it starts; that passes by itself.
const SETTLING = 3 * 60_000;

/** Only what should not wait: [what, button, what the button does]. */
function homeTodo() {
  const { server, settings, updates, canUpdate } = app.state;
  const to = (page) => () => go(page);
  const { tps } = (server.state === 'running' && app.values.stats) || {};
  const [asking] = app.state.requests;
  const { refused } = app.state.bedrock;
  return [
    refused && !app.values.sawRefused && (refused.newer ? ['A phone has a newer Minecraft than your server knows, so it could not join.', 'Update and restart', updateBedrock]
      : ['A phone has a Minecraft that is too old, so it could not join. Your friend has to update Minecraft.', 'OK', () => { app.values.sawRefused = true; render(); }]),
    asking && [`${asking.name} asks to help run this server.`, 'Answer', to('players')],
    typeof tps === 'number' && tps < 15 && Date.now() - server.startedAt > SETTLING && ['The server is lagging. A shorter view distance helps most.', 'Server settings', to('settings')],
    settings['online-mode'] === 'false' && app.state.loader && settings['white-list'] !== 'true' && ['Anyone can join under any name. Let in only people you allow.', 'Fix', to('players')],
    settings['online-mode'] === 'false' && !app.state.loader && !passwordLoginOn() && ['Anyone can join under any name. Switch on password login.', 'Fix', to('settings')],
    updates?.launcher && [`A newer launcher is out: ${updates.launcher.version}.`, canUpdate ? 'Update' : 'Download', to('settings')],
  ].filter(Boolean);
}

/** Asks for a newer Geyser. People who play are asked for first. */
async function updateBedrock(event) {
  const button = { currentTarget: event.currentTarget };
  const { server } = app.state;
  if (server.players.length && !(await confirmFirst({ title: 'Restart the server?', text: 'Everyone who plays is disconnected for a moment.', yes: 'Update and restart' }))) return;
  const answer = await act(button, () => call('updateBedrock'));
  if (answer) notice('ok', answer);
}

/** Everything somebody needs to type to join: the address large, the rest beside it. */
function howToJoinPanel() {
  const { addresses, friends, bedrock, paper, settings, loader } = app.state;
  const port = addresses.port === 25565 ? '' : `:${addresses.port}`;
  const lan = addresses.lan[0];
  const settled = ['on', 'waiting'].includes(friends.phase) && friends.address;
  const phones = bedrock.on && bedrock.online && friends.phase !== 'off' && friends.bedrock.address;
  const pocket = bedrock.on && (phones || lan);
  const allowed = settings['white-list'] === 'true';
  return h('div.join-card', { id: 'how-to-join' },
    h('div.join-main', { id: 'home-ip' }, h('h2', 'How to join'),
      copyable(settled ? friends.address : `${lan || 'localhost'}${port}`),
      h('span.help', settled ? 'Friends join with this from anywhere.' : lan ? 'Works on your Wi-Fi.' : 'Works on this computer.')),
    h('div.join-side', h('span', 'Version'), h('span', { id: 'home-version' }, copyable(paper.version))),
    fold('join', loader ? 'Mods, and joining on this computer' : 'Phones and consoles, and joining on this computer', h('div.join-side',
      loader ? [h('span', 'Mods'), h('span', `${loader.name} ${paper.build}`)] : [h('span', 'Bedrock'), h('span', { id: 'home-bedrock' }, pocket ? copyable(pocket) : getBedrockButton(true))],
      pocket && [h('span', 'Bedrock port'), copyable(String(bedrock.port))],
      h('span', 'This computer'), copyable(`localhost${port}`))),
    !settled && h('div.join-status', friendsStatus()),
    h('div.line', h('span.help', allowed ? 'Only people you allow can join.' : 'Anyone who knows the address can join.'),
      h('button.link', { id: 'home-allow', onclick: () => go('players') }, allowed ? 'Allow a friend' : 'Let in only people you allow')));
}

/** A map of the world in the browser, see core/web-map.js. Off until switched on. */
function webMapPanel() {
  const { webMap, loader, server } = app.state;
  if (loader || !webMap) return false;
  const change = async (event) => {
    const box = event.target;
    const on = box.checked;
    const yes = !on || await confirmFirst({
      title: 'Switch the web map on?',
      text: 'Anyone with the link can see the world and where the players are. The map is drawn by the free plugin BlueMap, which downloads Minecraft’s textures from Mojang (their EULA applies).',
      yes: 'Switch it on',
    });
    if (!yes) box.checked = false;
    else await act(null, () => call('setWebMap', on));
  };
  return h('div.panel', { id: 'web-map' },
    h('label.line', h('span', h('strong', 'Web map'), tip('Your world as a map in any web browser. The link works while the server is on, and is a new one after every start.')),
      toggle({ id: 'web-map-on', checked: webMap.on, label: 'Web map', disabled: Boolean(app.state.busy), onchange: change })),
    webMap.restart && h('p.hint', 'Restart the server to get the map.'),
    webMap.url && h('div.row', copyable(webMap.url), link('webMap', 'Open the map')),
    webMap.on && !webMap.url && !webMap.restart && server.state === 'running' && h('p.hint', webMap.problem || 'Getting the link…'),
    webMap.on && server.state !== 'running' && h('p.hint', 'The link appears when the server is on.'));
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
  if (!busy.length) return h('div', { id: 'load', hidden: true });
  return h('div.panel', { id: 'load' }, h('h2', 'What each world costs', tip('An estimate from loaded chunks, creatures and items. Hold the mouse over a world to see who it is busiest around.')),
    h('table.load',
      h('thead', h('tr', ['World', 'Share', 'Players', 'Chunks', 'Creatures and items'].map((name) => h('th', name)))),
      h('tbody', busy.map((one) => {
        const bar = h('div.bar', h('i'));
        bar.firstChild.style.width = `${one.share}%`;
        return h('tr', { title: one.busiest ? `Most around ${one.busiest} (${one.near})` : '' },
          h('td', one.name), h('td.share', bar, h('span', `${one.share}%`)), h('td', one.players), h('td', one.chunks), h('td', one.things));
      }))));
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
  if (server.state !== 'running' || !server.ready) return h('div', { id: 'stats', hidden: true });
  const { tps, memory, processor } = app.values.stats || {};
  const known = (value) => value !== null && value !== undefined;
  const [speed, tone] = !known(tps) ? [null, ''] : tps >= 19 ? ['Good', 'good'] : tps >= 15 ? ['A bit slow', 'slow'] : ['Lagging', 'bad'];
  const max = Number(settings['max-players']) || null;
  const allowed = memoryMb * 1024 * 1024;
  const names = server.players.map((one) => one.name).join(', ');
  return h('div.tiles', { id: 'stats' },
    tile('Players', `${server.players.length} of ${max ?? '?'}`, names ? raw(names) : '', max ? server.players.length / max : 0),
    !app.state.loader && tile('Speed', speed || '…', speed ? `${tps.toFixed(1)} of 20 ticks` : '', speed ? tps / 20 : 0, tone),
    tile('Memory', memory ? size(memory) : '…', `of ${gigabytes(memoryMb)}`, memory ? memory / allowed : 0, memory > allowed * 1.2 ? 'slow' : ''),
    tile('Processor', known(processor) ? `${processor}%` : '…', 'of this computer', known(processor) ? processor / 100 : 0, processor >= 90 ? 'slow' : ''));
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
    h('label.line', h('span', h('strong', 'Desktop widget'), tip('A small window on your desktop with the server, players, lag, memory and address.')),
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
