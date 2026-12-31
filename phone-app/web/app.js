'use strict';

/*
 * The servers somebody plays on, and the frame around the launcher's page: which computers this phone can control, connecting to a new one, and running
 * the page of the chosen one in a sandbox. The keys stay here.
 */

const KEPT = 'cubora-computers';
const APP = 'io.github.botikaolife.cubora';
const inApp = /CuboraApp\//.test(navigator.userAgent);
/* Opened by the Cubora Launcher of somebody whom the owner has just said yes to. */
const inLauncher = /CuboraLauncher\//.test(navigator.userAgent);
const apple = /iPhone|iPad|iPod/.test(navigator.userAgent) || (/Macintosh/.test(navigator.userAgent) && navigator.maxTouchPoints > 1);
const installed = inApp || inLauncher || navigator.standalone === true || matchMedia('(display-mode: standalone)').matches;
const PLAY_LINK = /#play=([^&]+)/;
const INVITATION = /#pair=([\w-]{43})\.([\w-]{43})/;
const APK = 'https://github.com/RuitDev/cubora/releases/latest/download/Cubora-Phone.apk';
const PROJECT = 'https://github.com/RuitDev/cubora#download';
const LATEST = 'https://api.github.com/repos/RuitDev/cubora/releases/latest';
const android = /Android/.test(navigator.userAgent) && !inApp;
const version = /CuboraApp\/([\w.-]+)/.exec(navigator.userAgent)?.[1] || '';

const $ = (id) => document.getElementById(id);
function h(tag, props = {}, ...children) {
  const [name, ...classes] = tag.split('.');
  const element = Object.assign(document.createElement(name), props);
  if (classes.length) element.className = classes.join(' ');
  element.append(...children.flat().filter(Boolean));
  return element;
}

/* ---- the look ---- */

// The same ids as the launcher's themes. The launcher's page says which one is chosen; the app's own screens follow it.
const THEMES = ['dark', 'black', 'ocean', 'nether', 'end', 'light'];

function wear(theme) {
  if (!THEMES.includes(theme)) return;
  document.documentElement.dataset.theme = theme;
  document.querySelector('meta[name=theme-color]').content = getComputedStyle(document.documentElement).getPropertyValue('--ground').trim();
  try { localStorage.setItem('theme', theme); } catch { /* private window */ }
}

try { wear(localStorage.getItem('theme')); } catch { /* as above */ }

/* ---- what is kept ---- */

let computers = [];
let plays = [];

/* iPhones keep the storage of a page on the home screen apart from Safari's, so there the keys travel in its address. */
function keep() {
  try { localStorage.setItem(KEPT, JSON.stringify(computers)); } catch { /* private window: works until it is closed */ }
  try { localStorage.setItem(PLAYS_KEPT, JSON.stringify(plays)); } catch { /* as above */ }
  const parts = apple ? [computers.length && `have=${computers.map((one) => [one.id, one.key, one.beacon, encodeURIComponent(one.name).replace(/\./g, '%2E')].join('.')).join(',')}`, plays.length && `mine=${writePlays(plays)}`].filter(Boolean) : [];
  history.replaceState(null, '', location.pathname + (parts.length ? `#${parts.join('&')}` : ''));
}

function remember() {
  try { computers = JSON.parse(localStorage.getItem(KEPT)) || []; } catch { /* as above */ }
  try { plays = readPlays(writePlays(JSON.parse(localStorage.getItem(PLAYS_KEPT)) || [])); } catch { /* as above */ }
  plays = joinPlays(plays, readPlays(/[#&]mine=([^&]+)/.exec(location.hash)?.[1]).filter((one) => !plays.some((other) => other.address === one.address)));
  const have = /[#&]have=([^&]+)/.exec(location.hash)?.[1];
  for (const text of have ? have.split(',') : []) {
    const [id, key, beacon, name] = text.split('.');
    if (/^[0-9a-f]{12}$/.test(id) && /^[\w-]{43}$/.test(key) && /^[\w-]{43}$/.test(beacon) && !computers.some((one) => one.id === id)) computers.push({ id, key, beacon, name: decodeURIComponent(name || 'Computer') });
  }
}

const quiet = {
  get: () => { try { return localStorage.getItem('quiet') === 'yes'; } catch { return false; } },
  set: (value) => { try { localStorage.setItem('quiet', value ? 'yes' : 'no'); } catch { /* as above */ } },
};

/* ---- the pages of the app itself ---- */

let shown = 0; // what still loads for an earlier page is dropped

function show(...content) {
  shown += 1;
  document.body.classList.remove('running');
  document.querySelector('iframe')?.remove();
  $('page').hidden = false;
  $('page').replaceChildren(...content.flat().filter(Boolean));
}

const logo = () => h('img.logo', { src: 'logo.svg', alt: '' });

function home(problem) {
  if (inLauncher) {
    show(h('header', {}, logo(), h('h1', {}, computers.length ? computers[0].name : 'No access')),
      h('p.problem', {}, problem || (computers.length ? '' : 'This launcher has no access to the server any more.')),
      computers.length ? h('button.primary', { onclick: () => run(computers[0]) }, 'Try again') : h('p', {}, 'Close this window, take the server off your list and ask for access again.'));
    return;
  }
  // Somebody new says first what they want; afterwards the app opens on what it was used for last.
  const part = problem ? 'control' : side.get() || (computers.length ? 'control' : plays.length ? 'play' : null);
  const turn = (to) => { side.set(to); home(); };
  if (!part) {
    show(h('header', {}, logo(), h('h1', {}, 'What do you want to do?')),
      h('button.way', { id: 'way-play', onclick: () => turn('play') }, h('strong', {}, 'I play on a server'), h('span', {}, 'See who is on, and join.')),
      h('button.way', { id: 'way-control', onclick: () => turn('control') }, h('strong', {}, 'I have a Cubora server'), h('span', {}, 'Control it from this phone.')),
      android && getApp(), !installed && installHint());
    return;
  }
  const tab = (id, name) => h('button', { id: `tab-${id}`, role: 'tab', ariaSelected: String(part === id), onclick: () => part !== id && turn(id) }, name);
  const tabs = h('div.tabs', { role: 'tablist' }, tab('play', 'Play'), tab('control', 'Control'));
  show(tabs, part === 'play' ? playPart() : controlPart(problem),
    h('p.small', {}, h('a', { href: PROJECT.split('#')[0], target: '_blank', rel: 'noopener' }, '★ Like Cubora? Star it on GitHub')),
    android && getApp(), !installed && installHint(),
    inApp && h('button', { id: 'update', onclick: () => lookForUpdate() }, 'Look for an update'));
  if (part === 'play') lookAtAll();
}

const side = {
  get: () => { try { return localStorage.getItem('side'); } catch { return null; } },
  set: (value) => { try { localStorage.setItem('side', value); } catch { /* as above */ } },
};

/* ---- the servers somebody plays on ---- */

const known = new Map(); // address -> what was said last

function playPart() {
  const address = h('input', { id: 'address', placeholder: 'play.example.com', autocomplete: 'off', autocapitalize: 'off', spellcheck: false, inputMode: 'url', ariaLabel: 'Address of the server' });
  const wrong = h('p.problem', { hidden: true });
  return [
    h('h1', {}, 'My servers'),
    ...plays.map((one) => playCard(one, h('button.quiet', { onclick: () => { plays = plays.filter((other) => other !== one); keep(); home(); } }, 'Remove'))),
    h('form', { onsubmit: (event) => {
      event.preventDefault();
      const clean = cleanAddress(address.value);
      wrong.hidden = Boolean(clean);
      wrong.textContent = 'This is not the address of a server. It looks like play.example.com.';
      if (!clean) return;
      plays = joinPlays(plays, plays.some((one) => one.address === clean) ? [] : [{ address: clean, name: clean, bedrock: '' }]);
      keep();
      home();
    } }, h('h2', {}, plays.length ? 'Add another one' : 'Add a server you play on'), address, wrong, h('button.primary', { id: 'add' }, 'Add')),
    h('p.small', {}, 'Who is on comes from mcstatus.io. It gets the address of the server, and like any website it sees your internet address.'),
  ];
}

/** One server; what is known about it is filled in when it comes. */
function playCard(one, ...more) {
  const card = h('section.play', {}, h('strong', {}, one.name), h('p.now', {}, 'Looking…'), h('p.who', { hidden: true }), h('p.small', {}, one.name === one.address ? '' : one.address), h('div.row.join', {}), ...more);
  card.dataset.address = one.address;
  fillCard(card, one);
  return card;
}

function fillCard(card, one) {
  const now = known.get(one.address);
  if (now === undefined) return;
  card.classList.toggle('on', now?.on === true);
  card.querySelector('.now').textContent = !now ? 'Could not look just now' : !now.on ? 'Off, or it does not answer'
    : now.players === null ? 'On' : now.players ? `${now.players} of ${now.most ?? '?'} playing` : 'On, nobody is playing';
  const who = card.querySelector('.who');
  who.hidden = !now?.who.length;
  who.textContent = now?.who.join(', ') || '';
  const copy = h('button', { onclick: async () => {
    try { await navigator.clipboard.writeText(one.address); copy.textContent = 'Copied'; } catch { copy.textContent = one.address; }
  } }, 'Copy the address');
  card.querySelector('.join').replaceChildren(...[now?.bedrock && h('a.button.primary', { href: openInMinecraft(one) }, 'Open in Minecraft'), copy].filter(Boolean));
}

async function lookAtAll(list = plays) {
  const mine = shown;
  await Promise.all(list.map(async (one) => {
    const now = await statusOf(one);
    known.set(one.address, now);
    if (shown !== mine) return;
    for (const card of document.querySelectorAll('.play')) if (card.dataset.address === one.address) fillCard(card, one);
  }));
}

setInterval(() => { if (document.visibilityState === 'visible' && document.querySelector('.play')) lookAtAll(looking); }, 60_000);
document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'visible' && document.querySelector('.play')) lookAtAll(looking); });
let looking; // the servers of a link that is not in the list yet

/** A link from the launcher: one server of a friend, or somebody's whole list for their phone. */
function invitedToPlay(servers) {
  const [one] = servers;
  const isNew = servers.filter((other) => !plays.some((mine) => mine.address === other.address));
  const add = () => { plays = joinPlays(plays, servers); looking = undefined; side.set('play'); keep(); home(); };
  if (!isNew.length) { add(); return; }
  looking = servers;
  show(h('header', {}, logo(), h('h1', {}, servers.length === 1 ? 'Come and play' : 'Your servers')),
    ...servers.map((each) => playCard(each)),
    h('button.primary', { id: 'keep', onclick: add }, servers.length === 1 ? 'Keep it, to see who is on' : 'Put them on this phone'),
    servers.length === 1 && h('section', {}, h('h2', {}, 'How to join'),
      one.mods ? h('p', {}, `This server has mods: ${one.mods}. Get the free Cubora launcher on your computer, open Play, paste the address and press “Get the mods”. Everything it needs comes by itself.`)
        : h('p', {}, 'On a computer: in Minecraft choose Multiplayer, Add Server, and paste the address.'),
      !one.mods && h('p', {}, one.bedrock ? 'On a phone: press Open in Minecraft when it shows above. The server is then in Minecraft under Play, Servers.' : 'On a phone it works only if the server lets phones in. Then Open in Minecraft shows above.')),
    android && h('a.button', { id: 'in-app', href: `intent://play/${writePlays(servers)}#Intent;scheme=cubora;package=${APP};S.browser_fallback_url=${encodeURIComponent(APK)};end` }, 'I have the app: open in it'),
    h('section.notice', { id: 'get-cubora' }, h('h2', {}, 'This server runs with Cubora'),
      h('p', {}, 'Get it too: you see when friends come on, and you can run a server of your own. It is free, and a star helps us a lot.'),
      h('div.row', h('a.button', { href: PROJECT, target: '_blank', rel: 'noopener' }, 'Get Cubora'), h('a.button', { id: 'star', href: PROJECT.split('#')[0], target: '_blank', rel: 'noopener' }, '★ Star it on GitHub'))),
    h('button.quiet', { onclick: () => { looking = undefined; home(); } }, 'Not now'));
  lookAtAll(servers);
}

/* ---- the computers this phone can control ---- */

function controlPart(problem) {
  const paste = h('input', { id: 'invitation', placeholder: 'Paste an invitation link', autocomplete: 'off', autocapitalize: 'off', spellcheck: false });
  const wrong = h('p.problem', { hidden: !problem, textContent: problem || '' });
  return [
    h('h1', {}, computers.length ? 'My computers' : 'Control a Cubora server'),
    !computers.length && needsComputer(),
    computers.length > 0 && h('div.list', {}, computers.map((one) => h('div.computer', {},
      h('button.open', { onclick: () => run(one) }, h('strong', {}, one.name)),
      h('button.forget', { onclick: () => sure(one) }, 'Forget')))),
    h('section', {}, h('h2', {}, computers.length ? 'Add another one' : 'Connect'),
      h('p', {}, 'On the computer, open the Cubora Launcher, choose Phone control and scan the code with your camera. Or paste the link a friend sent you.'),
      h('form', { onsubmit: (event) => {
        event.preventDefault();
        const found = INVITATION.exec(paste.value);
        const servers = readPlays(PLAY_LINK.exec(paste.value)?.[1]);
        if (found) { invitation(found[1], found[2]); return; }
        if (servers.length) { invitedToPlay(servers); return; }
        wrong.textContent = 'This is not a Cubora invitation. Copy the whole link.';
        wrong.hidden = false;
      } }, paste, h('button.primary', {}, 'Connect'))),
    wrong,
  ];
}

/** People expect the app to host the server, and ask where to get an invitation link. */
function needsComputer() {
  return h('section.notice', {}, h('h2', {}, 'A phone cannot run the server'),
    h('p', {}, 'This app only controls a server that runs on a computer. On a Windows or Linux computer, install the free Cubora Launcher: the invitation link and the code to scan come from there, under Phone control.'),
    h('a.button', { href: PROJECT, target: '_blank', rel: 'noopener' }, 'Get the launcher (for the computer)'),
    h('p.small', {}, 'On the computer, go to github.com/RuitDev/cubora'));
}

/** The download, for someone who does not have the app yet. */
function getApp() {
  return h('section', {}, h('a.button', { id: 'get-app', href: APK }, 'Get the Android app'),
    h('p.small', {}, 'Open the downloaded file. The first time, Android asks you to allow your browser to install apps: allow it, then tap Install.'));
}

/* ---- updates of the Android app ---- */

/** Whether version a is newer than b, such as 1.0.0 over 1.0.0-beta.5 over 1.0.0-beta.4. */
function newer(a, b) {
  const parts = (text) => {
    const [main, ...early] = text.replace(/^v/, '').split('-');
    return [main.split('.').map(Number), early.join('-').split(/[.-]/).filter(Boolean)];
  };
  const [[mainA, earlyA], [mainB, earlyB]] = [parts(a), parts(b)];
  for (let i = 0; i < 3; i++) if ((mainA[i] || 0) !== (mainB[i] || 0)) return (mainA[i] || 0) > (mainB[i] || 0);
  if (!earlyA.length || !earlyB.length) return !earlyA.length && earlyB.length > 0;
  for (let i = 0; i < Math.max(earlyA.length, earlyB.length); i++) {
    if (earlyA[i] === earlyB[i]) continue;
    if (earlyA[i] === undefined || earlyB[i] === undefined) return earlyB[i] === undefined;
    const [x, y] = [Number(earlyA[i]), Number(earlyB[i])];
    return Number.isNaN(x) || Number.isNaN(y) ? earlyA[i] > earlyB[i] : x > y;
  }
  return false;
}

/** The newest version with an app, when it is newer than this one; null when there is none. */
async function newestApp() {
  const response = await fetch(LATEST, { cache: 'no-store', signal: AbortSignal.timeout(15_000) });
  if (!response.ok) throw new Error(`GitHub answered ${response.status}`);
  const release = await response.json();
  const latest = String(release.tag_name).replace(/^v/, '');
  const numbered = /^\d+\.\d+\.\d+/.test(version);
  return release.assets.some((one) => one.name === 'Cubora-Phone.apk') && (!numbered || newer(latest, version)) ? latest : null;
}

/** Android hands the app what happens while it fetches and installs the update, see Updater.java. */
let heard = () => {};
window.updateSaid = (what, number) => heard(what, number);

/** The answer comes in a box in the middle. */
async function lookForUpdate(found = null) {
  const title = h('h2', {}, 'Looking for an update…');
  const text = h('p');
  const go = h('button.primary', { id: 'install', hidden: true, onclick: () => {
    go.disabled = true;
    title.textContent = 'Downloading…';
    text.textContent = 'Stay in the app until Android asks.';
    location.href = 'update'; // the app itself listens for this one
  } }, 'Update now');
  const browser = h('a.button', { href: APK, hidden: true }, 'Download it in the browser');
  const close = h('button', { onclick: () => box.close() }, 'Close');
  const box = h('dialog', {}, title, text, go, browser, close);
  document.body.append(box);
  box.showModal();
  box.addEventListener('close', () => { heard = () => {}; box.remove(); });
  const failed = (headline, words) => {
    title.textContent = headline;
    text.textContent = words;
    go.disabled = false;
    go.textContent = 'Try again';
    browser.hidden = false;
  };
  heard = (what, number) => {
    if (what === 'loading') title.textContent = `Downloading… ${number} %`;
    else if (what === 'asking') { title.textContent = 'Almost done'; text.textContent = 'Tap Update when Android asks. The app then closes: open it again.'; go.disabled = false; go.textContent = 'Ask again'; }
    else if (what === 'allow') { title.textContent = 'One switch first'; text.textContent = 'Allow Cubora to install apps on the page that opened, then come back here. It goes on by itself.'; go.disabled = false; }
    else if (what === 'same') { title.textContent = 'You have the newest app'; text.textContent = 'Nothing to do.'; go.hidden = true; }
    else if (what === 'stopped') failed('Not updated', 'It was cancelled. Your app works as before.');
    else failed('The update did not work', 'Check that the phone is online and has free space. Your app works as before.');
  };
  try {
    const latest = found || await newestApp();
    title.textContent = latest ? 'A new version is ready' : 'You have the newest app';
    text.textContent = latest ? `Version ${latest}${version ? `, you have ${version}` : ''}. Your servers and computers stay.` : 'Nothing to do.';
    go.hidden = !latest;
  } catch (error) {
    console.warn(`No look for an update: ${error.message}`);
    title.textContent = 'Could not look just now';
    text.textContent = 'Check that the phone is online, and try again in a few minutes.';
  }
}

const LOOK_EVERY = 20 * 3_600_000;

/** Whoever controls one computer never sees the app's first page, so an update is offered on top of every page. */
async function offerUpdate() {
  try {
    // What was found stays on offer at every start, until it is installed or put off.
    let latest = localStorage.getItem('update-found');
    if (Date.now() - Number(localStorage.getItem('update-looked')) > LOOK_EVERY) {
      latest = await newestApp();
      localStorage.setItem('update-looked', String(Date.now()));
      localStorage.setItem('update-found', latest || '');
    }
    if (!latest || (/^\d/.test(version) && !newer(latest, version))) return;
    const bar = h('div', { id: 'update-bar' }, h('span', {}, 'A new version of the app is ready'),
      h('button.primary', { onclick: () => { gone(); lookForUpdate(latest); } }, 'Update'), h('button.quiet', { onclick: () => { localStorage.setItem('update-found', ''); gone(); } }, 'Later'));
    const gone = () => { bar.remove(); document.body.classList.remove('told'); };
    document.body.append(bar);
    document.body.classList.add('told');
  } catch { /* offline: at the next start */ }
}

function installHint() {
  if (apple) return h('p.small', {}, 'To have this like an app: tap Share, then Add to Home Screen. Connect first, so that the app knows your computer.');
  return h('p.small', {}, 'To have this like an app: open the menu of the browser and choose Install or Add to Home Screen.');
}

function sure(one) {
  show(h('header', {}, h('h1', {}, `Forget ${one.name}?`)), h('p', {}, 'This phone can not control it any more. To use it again you need a new code or invitation.'),
    h('div.row', {}, h('button', { onclick: () => home() }, 'Cancel'), h('button.danger', { onclick: () => forget(one) }, 'Forget')));
}

function forget(one) {
  computers = computers.filter((other) => other !== one);
  try { localStorage.removeItem(`cubora-page-${one.id}`); } catch { /* as above */ }
  keep();
  home();
}

const model = () => (inLauncher ? 'Launcher' : /iPhone/.test(navigator.userAgent) ? 'iPhone' : apple ? 'iPad'
  : /Android [\d.]+; (?!K\))([^;)]{2,30})/.exec(navigator.userAgent)?.[1].replace(/ Build.*/, '') || (/Android/.test(navigator.userAgent) ? 'Android phone' : 'Browser'));

/** A link works once, so nothing happens before the button is pressed. */
function invitation(secret, beacon) {
  const wrong = h('p.problem', { hidden: true });
  const name = h('input', { id: 'who', value: model(), maxLength: 40, autocomplete: 'off' });
  const connect = h('button.primary', { id: 'connect', onclick: async () => {
    connect.disabled = true;
    connect.textContent = 'Connecting…';
    wrong.hidden = true;
    try {
      const one = await new Computer({ beacon }).pair(secret, name.value.trim() || model());
      computers.push(one);
      keep();
      navigator.storage?.persist?.().catch(() => {});
      run(one);
    } catch (error) {
      wrong.textContent = error.message;
      wrong.hidden = false;
      connect.disabled = false;
      connect.textContent = 'Try again';
    }
  } }, 'Connect');
  show(h('header', {}, logo(), h('h1', {}, 'Control a Cubora server')),
    !inLauncher && h('p', {}, 'You were invited to control a Minecraft server from this phone. Only accept this from someone you know.'),
    !inLauncher && h('p.small', {}, 'The server stays on their computer. The phone only controls it.'),
    !inLauncher && h('label', {}, h('span', {}, 'Your name, so that they know who this is'), name), connect,
    wrong,
    // Without the fallback, a phone without the app is sent to the Play Store, which does not have it.
    android && [getApp(), h('a.button', { id: 'in-app', href: `intent://pair/${secret}.${beacon}#Intent;scheme=cubora;package=${APP};S.browser_fallback_url=${encodeURIComponent(APK)};end` }, 'I have the app: open in it')],
    !inLauncher && h('button.quiet', { onclick: () => home() }, 'Cancel'));
  if (inLauncher) connect.click(); // they asked for it themselves, a moment ago
}

/* ---- running the page of a launcher ---- */

/** The launcher sends its page once for each version; it is kept here. */
async function pageOf(one, link) {
  const place = `cubora-page-${one.id}`;
  let saved = null;
  try { saved = JSON.parse(localStorage.getItem(place)); } catch { /* as above */ }
  const { value } = await link.send('page', null, [saved?.tag]);
  if (!value.scripts) return saved;
  try { localStorage.setItem(place, JSON.stringify(value)); } catch { /* full: fetched each time */ }
  return value;
}

async function run(one) {
  side.set('control');
  show(h('header', {}, logo(), h('h1', {}, one.name)), h('p', { id: 'doing' }, 'Looking for the launcher…'), !inLauncher && h('button', { onclick: () => home() }, computers.length > 1 ? 'My computers' : 'Back'));
  const mine = shown;
  const link = new Computer(one);
  let page = null;
  while (!page) {
    try {
      page = await pageOf(one, link);
    } catch (error) {
      if (shown !== mine) return;
      if (error.kind === 'gone') { home(`${one.name} does not know this ${inLauncher ? 'launcher any more' : 'phone any more. Ask for a new code'}.`); return; }
      $('doing').textContent = 'The launcher does not answer. The computer has to be on, with the launcher open. This page tries again by itself.';
      await new Promise((resolve) => { setTimeout(resolve, 5000); });
    }
    if (shown !== mine) return;
  }
  const frame = h('iframe', { src: 'frame.html', title: one.name });
  frame.setAttribute('sandbox', 'allow-scripts allow-forms');
  const answer = async (data) => {
    const reply = (what) => frame.contentWindow?.postMessage({ id: data.id, ...what }, '*');
    try {
      const answered = await link.send(String(data.action), data.server, data.args);
      if (data.action === 'look') wear(answered.value?.state?.app?.theme);
      reply({ answer: answered });
    } catch (error) {
      reply({ error: { message: error.message, kind: error.kind } });
    }
  };
  frame.hear = (data) => {
    if (data.ready) frame.contentWindow.postMessage({ begin: { page, quiet: quiet.get() } }, '*');
    else if (data.id) answer(data);
    else if ('quiet' in data) quiet.set(data.quiet === true);
    else if (data.vibrate) navigator.vibrate?.(data.vibrate);
    else if (data.copy) navigator.clipboard?.writeText(String(data.copy)).catch(() => {});
    else if (data.open && /^https:\/\//.test(data.open)) window.open(data.open, '_blank', 'noopener');
    else if (data.leave) home();
    else if (data.forget) forget(one);
  };
  $('page').hidden = true;
  document.body.classList.add('running');
  document.body.append(frame);
}

addEventListener('message', ({ source, data }) => {
  const frame = document.querySelector('iframe');
  if (frame && source === frame.contentWindow && data && typeof data === 'object') frame.hear(data);
});

/* ---- start ---- */

function start() {
  const found = INVITATION.exec(location.hash);
  const toPlay = readPlays(PLAY_LINK.exec(location.hash)?.[1]);
  if (!computers.length && !plays.length) remember();
  keep();
  if (found) invitation(found[1], found[2]);
  else if (toPlay.length) invitedToPlay(toPlay);
  else if (computers.length === 1 && side.get() !== 'play') run(computers[0]);
  else home();
}

// Not on iPhones: there the icon must keep the address with the keys, and a manifest replaces it.
if (!apple && !inApp && !inLauncher) document.head.append(h('link', { rel: 'manifest', href: 'manifest.json' }));
if (!inApp && !inLauncher && 'serviceWorker' in navigator && location.protocol === 'https:') navigator.serviceWorker.register('offline.js').catch(() => {});
addEventListener('hashchange', () => { if (INVITATION.test(location.hash) || PLAY_LINK.test(location.hash)) start(); });
start();
if (inApp) offerUpdate();
