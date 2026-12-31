'use strict';

/* Setting up a server on this computer: a new one, a copy of one the user already has, or something from a friend. */

/** What the setup switches on unless somebody says otherwise. Money, the starter kit and goals belong to plain survival. */
function usualExtras() {
  const { worldKinds } = app.state;
  const fights = worldKinds.some((kind) => isPicked(kind.id) && kind.category !== 'creative') || draft.own.some((one) => isPicked(one.id));
  return ['homes', 'spawn', 'tpa', 'veinminer', 'protection', 'social', 'friends', 'parties', 'chat', 'announcements', 'troll', ...(fights ? ['combatlog'] : []), ...(hasSurvival() ? ['rtp', 'warps', 'trade'] : []),
    'adminutils', 'moderation', 'staff', 'reports', 'appeals', 'activity', 'groups'];
}

/** Nobody gets these together with everything else: one changes how all fights work, one covers a part of the screen. */
const NOT_IN_ALL = ['oldcombat', 'panel'];

const newDraft = () => ({
  step: 0, kind: 'cubora', small: new Set(SMALL_EXTRAS_ON), loader: null, mods: [], pack: null, modsWay: 'pack', several: false, one: 'survival', picked: new Set(['survival']), openGroup: 'survival', own: [], plotLimit: 0, seed: '',
  wantBot: null, language: 'en', world: null, onlineMode: false, passwords: true, bedrock: true, java: null, javaFor: null, found: null, setup: null, shared: null,
  me: '', name: 'My server', moderation: true, keepInventory: false,
  // What opens when: { mode: open | later | locked, minutes }.
  opens: Object.fromEntries(app.state.gear.stages.map(({ id, advised }) => [id, { mode: 'open', minutes: advised || 24 * 60 }])),
  limits: { armor: 'netherite', tools: 'netherite', enchants: {} }, antiCheat: false, botView: 'ask',
  features: new Set(), extrasChosen: false, extraTab: 'basics', root: null, rootFor: null, rootChosen: false, version: null,
  maxPlayers: 10, difficulty: 'normal', whitelist: false, owner: '', memoryMb: null, token: '', bot: null, discordGuilds: null, discordGuild: null, discordFresh: true, discordBuild: false, discordUses: null, eula: false, versions: null, versionsError: null,
});
let draft = null;

// Longer names are cut off in Minecraft's server list.
const NAME_MAX = 32;

const STEPS = {
  kind: { title: 'What kind of server?', body: kindStep },
  small: { title: 'Small extras', body: smallStep },
  loader: { title: 'Your mods', body: loaderStep, ready: () => Boolean((draft.modsWay === 'own' || draft.pack) && draft.loader && draft.version) },
  amount: { title: 'One world or several?', body: amountStep },
  shape: { title: () => (draft.several ? 'Which worlds do you want?' : 'What do you want to play?'), body: shapeStep, ready: () => !draft.several || draft.picked.size > 1 },
  found: { title: 'This is what we found', body: foundStep, ready: () => Boolean(draft.name.trim() && draft.version) },
  received: { title: 'This is what you get', body: receivedStep, ready: () => Boolean(draft.name.trim() && draft.version) },
  turns: { title: 'Run this server in turns', body: turnsStep, ready: () => Boolean(draft.me.trim()) },
  players: { title: 'Server basics', body: playersStep },
  customize: { title: () => (survivalRules() ? 'Customize survival' : 'Extras'), body: customizeStep },
  bot: { title: () => BOT_VIEWS[draft.botView].title, body: () => BOT_VIEWS[draft.botView].body(), blue: true, ready: () => draft.botView !== 'token' || Boolean(draft.bot || draft.token), next: () => (draft.botView === 'token' && (draft.token || !draft.bot) ? 'Check the token' : draft.botView === 'ask' && !draft.wantBot ? 'Skip' : 'Next') },
  finish: { title: 'Ready to install', body: finishStep, ready: () => draft.eula && Boolean(draft.version && draft.name.trim()) && !nameIsBad(draft.owner) && !playersIsBad(draft.maxPlayers), next: () => 'Install' },
};

const steps = () => (draft.found ? ['found', 'bot', 'finish'] : draft.shared ? ['turns', 'finish'] : draft.setup ? ['received', 'players', 'bot', 'finish'] : KIND_STEPS[draft.kind]);

function startSetup(found = null) {
  draft = newDraft();
  draft.owner = app.state.lastOwner || '';
  draft.language = app.state.app.language || 'en';
  if (found) Object.assign(draft, { found, name: found.motd.replace(/§./g, '').trim().slice(0, NAME_MAX).trim() || 'My old server' });
  act(null, () => call('dropSetupBot'));
  loadVersions();
  go('setup');
}

/** With a world that was played elsewhere, as the first world of a new server. */
function startWithWorld(world) {
  startSetup();
  draft.name = world.name.slice(0, NAME_MAX).trim() || draft.name;
  useWorld(world);
  render(true);
}

/** What players carry is kept under their account or under their name, so the server has to check them as before. */
function useWorld(world) {
  draft.world = world;
  if (world?.accounts) draft.onlineMode = world.accounts === 'microsoft';
  if (!possibleVersions().includes(draft.version)) draft.version = possibleVersions()[0] || null;
}

/** What runs the server, as people know it. */
const programName = () => app.state.loaders.find((one) => one.id === draft.loader)?.name || 'Paper';

/** Newer versions that Paper has not finished: shown crossed out, so nobody wonders where they are. */
function unfinishedVersions() {
  const possible = possibleVersions();
  return (draft.versions?.early || []).filter((one) => !possible.includes(one));
}

const crossedOut = (text) => [...text].map((letter) => `${letter}\u0336`).join('');

/** With the setup of a friend, as the main process read it. */
function startFromSetup(setup) {
  startSetup();
  Object.assign(draft, { setup, name: setup.name.slice(0, NAME_MAX), maxPlayers: Number(setup.server['max-players']) || 10, difficulty: setup.server.difficulty || 'normal' });
  render(true);
}

/** With a server that friends run in turns. */
function startJoining(shared) {
  startSetup();
  Object.assign(draft, { shared, name: shared.name, version: shared.minecraft, me: app.state.google.name || '' });
  render(true);
}

/**
 * Only versions that work: those Paper has finished, and for a server that is brought in or set up like a friend's,
 * the one it already had. A brought-in server can not go back to an older one.
 */
function possibleVersions() {
  const { versions, found, setup } = draft;
  if (!versions) return [];
  const had = found?.version || setup?.minecraft;
  // A world can not go back to an older Minecraft than it was played with.
  const atLeast = draft.world?.version;
  const usable = versions.versions.filter((one) => (!versions.early.includes(one) || one === had) && !(atLeast && atLeast.localeCompare(one, 'en', { numeric: true }) > 0));
  if (!found?.version) return usable;
  const at = versions.versions.indexOf(found.version);
  const newer = (a, b) => a.localeCompare(b, 'en', { numeric: true }) > 0;
  return usable.filter((one) => (at >= 0 ? versions.versions.indexOf(one) <= at : newer(one, found.version)));
}

function loadVersions() {
  const mine = draft;
  const { loader } = mine;
  Object.assign(mine, { versions: null, versionsError: null });
  call('versions', loader).then((all) => {
    if (mine.loader !== loader) return; // another one was chosen meanwhile
    mine.versions = all;
    const possible = possibleVersions();
    // An old server stays on the version it had, so nobody has to change theirs.
    const before = mine.found?.version || mine.setup?.minecraft;
    mine.version ||= possible.includes(before) ? before : possible.includes(all.recommended) ? all.recommended : possible[0] || null;
  }).catch((error) => { if (mine.loader === loader) mine.versionsError = error.message; }).finally(() => app.page === 'setup' && render());
}

function setupPage() {
  if (app.state.installing) return installingPage();
  const all = steps();
  const step = STEPS[all[draft.step]];
  queueMicrotask(refreshNext); // once the page is in place
  return h(step.blue ? 'section.setup.blue' : 'section.setup',
    h('div.step-bar', { role: 'img', 'aria-label': `Step ${draft.step + 1} of ${all.length}` }, all.map((_, i) => h('i', { className: i <= draft.step ? 'done' : '' }))),
    h('h1', typeof step.title === 'function' ? step.title() : step.title),
    step.body(),
    h('div.row.end.actions',
      h('button', { id: 'back', onclick: () => { goBack(); } }, 'Back'),
      h('button.primary', { id: 'next', onclick: next })));
}

/** One window back. The bot has several of its own. */
function goBack() {
  const before = { token: 'ask', invite: 'token', build: 'invite' }[draft.botView];
  if (steps()[draft.step] === 'bot' && before) draft.botView = before;
  else if (draft.step) draft.step--;
  else return go('add');
  clearProblems();
  return render(true);
}

/** The state of the Next button follows what is typed, without drawing the page again. */
function refreshNext() {
  const step = STEPS[steps()[draft.step]];
  const button = $('next');
  if (!button) return;
  button.disabled = step.ready ? !step.ready() : false;
  button.textContent = t(step.next?.() || 'Next');
}

const change = (values) => { Object.assign(draft, values); refreshNext(); };

function nameField(help) {
  return field('Name of the server', h('input', { id: 'name', value: draft.name, maxLength: NAME_MAX, oninput: (e) => { change({ name: e.target.value }); suggestFolder(); } }), help);
}

/** A folder named like the server, until the user chooses one. The page is not drawn again, since the name is being typed. */
async function suggestFolder() {
  const mine = draft;
  if (mine.rootChosen || mine.rootFor === mine.name) return;
  const name = mine.name;
  mine.rootFor = name;
  const root = await act(null, () => call('suggestRoot', name, mine.found?.from || mine.shared?.from));
  if (!root || mine.name !== name || mine.rootChosen) return;
  mine.root = root;
  if (mine === draft && $('root')) $('root').textContent = root;
}

function versionField(help) {
  const { versions, versionsError } = draft;
  const possible = possibleVersions();
  return field('Minecraft version',
    versions && possible.length
      ? select({ id: 'version', value: draft.version, onchange: (e) => change({ version: e.target.value }),
        options: [
          ...unfinishedVersions().map((v) => [v, `${crossedOut(v)}  (${programName()} does not support it yet)`, true]),
          ...possible.map((v) => [v, v === draft.found?.version ? `${v} (as before)` : v === versions.recommended ? `${v} (recommended)` : versions.early.includes(v) ? `${v} (${programName()} still unfinished)` : v]),
        ] })
      : versions ? h('span.problem', `${programName()} has no version yet that can open worlds from Minecraft ${draft.found?.version || draft.world?.version || ''}.`)
        : versionsError ? h('span', `${versionsError} `, h('button.link', { type: 'button', onclick: () => { loadVersions(); render(); } }, 'Try again'))
          : h('span', 'Looking up versions…'),
    help);
}

/* What is played, in one world or in several. */

/** Everything that can be chosen: the modes and what the user made up. */
function modes() {
  const { worldKinds } = app.state;
  return [...worldKinds,
    ...draft.own.map((one) => ({ ...one, category: worldKinds.find((kind) => kind.id === one.kind).category, text: 'Your own mode' }))];
}

const isPicked = (id) => (draft.several ? draft.picked.has(id) : draft.one === id);

/** The worlds beside plain survival, as kinds. */
const chosenKinds = () => app.state.worldKinds.filter((kind) => kind.id !== 'survival' && isPicked(kind.id));
const chosenOwn = () => draft.own.filter((one) => isPicked(one.id));

/** Whether the server's first world, which is survival, stays open. */
const hasSurvival = () => isPicked('survival');

/** Whether the Nether, the End and gear matter here. */
const survivalRules = () => modes().some((one) => isPicked(one.id) && one.category === 'survival');

/** One world that is not survival: players join straight into it, without a lobby. */
const alone = () => !draft.several && draft.one !== 'survival';

function pickMode(id) {
  const own = draft.own.find((one) => one.id === id);
  if (!draft.several) draft.one = id;
  else if (draft.picked.has(id)) draft.picked.delete(id);
  else draft.picked.add(id);
  if (own && !isPicked(id)) draft.own = draft.own.filter((one) => one !== own); // it was made here, so it goes with its tick
  if (!hasSurvival()) draft.world = null;
  render();
}

function pickAll(on) {
  draft.picked = new Set(on ? modes().map((one) => one.id) : []);
  if (!on) Object.assign(draft, { own: [], world: null });
  render();
}

function shapeStep() {
  const addOwn = async () => {
    const made = await ownMode(draft.openGroup);
    if (!made) return;
    made.id = `own-${Date.now()}`;
    draft.own = draft.several ? [...draft.own, made] : [made];
    draft.openGroup = app.state.worldKinds.find((one) => one.id === made.kind).category;
    pickMode(made.id);
  };
  return h('div.form',
    draft.world && h('p.hint', { id: 'world-comes' }, h('span', 'Your world comes along: '), raw(draft.world.name), h('span', '. Keep Survival chosen, that is where it goes.'),
      draft.world.accounts === 'microsoft' && h('span', ' Everyone joins with their Microsoft account, so that they find their items.')),
    draft.several ? h('div.line.pick-all', h('span', h('span', 'Choose two or more. Each one becomes a world of its own.'), h('span.help.block', `${draft.picked.size} chosen`)), allOnOff('modes', pickAll))
      : h('p', 'Choose one. Everyone plays it together.'),
    modeTiles({
      list: modes(), chosen: isPicked, open: draft.openGroup, onpick: pickMode, onopen: (id) => { draft.openGroup = id; render(); },
      extra: [
        draft.openGroup !== 'games' && h('button.card.add', { type: 'button', id: 'mode-own', onclick: addOwn }, h('strong', '+ Your own mode')),
        draft.openGroup === 'creative' && isPicked('plots') && h('div.mode-option', h('span', 'How many plots?'),
          segment('plot-limit', 'How many plots?', String(draft.plotLimit), [['10', '10'], ['25', '25'], ['50', '50'], ['100', '100'], ['0', 'No limit']], (value) => { draft.plotLimit = Number(value); render(); })),
      ],
    }),
    draft.several && draft.picked.size > 1 && h('div.panel', worldMap('Lobby', modes().filter((one) => isPicked(one.id)).map((one) => raw(t(one.name))))));
}

/** What players read in the game. The list is the launcher's: both come from the same translations. */
function languageField() {
  const { languages } = app.state;
  if (languages.length < 2) return null;
  return field('Language in the game',
    select({ id: 'server-language', value: draft.language, options: languages.map((one) => [one.id, one.name]), onchange: (e) => change({ language: e.target.value }) }));
}

function foundStep() {
  const { found } = draft;
  const list = (title, names) => h('div.found', h('strong', title), h('span', names.length ? names.join(', ') : 'none'));
  return h('div.form',
    h('div.panel', list('Worlds', found.worlds), list('Plugins', found.plugins),
      h('div.found', h('strong', 'Minecraft'), h('span', found.version || 'not known')),
      h('div.found', h('strong', 'Size'), h('span', size(found.size))),
      h('p.help', found.file || found.folder)),
    found.mods > 0 && h('p.hint.warn', `This server also has ${found.mods} mods. Mods do not run on Paper, so blocks and items from them would be lost in the copy. The old server is not touched.`),
    h('p', 'Turn the old server off before you go on. You get a copy: worlds, plugins, players and settings. ',
      found.hasCubora ? 'Your Cubora settings stay.' : 'Cubora is added to it with every extra switched off, so it plays as before.'),
    nameField('Only for the list in this launcher.'),
    versionField(found.version ? 'A newer version is possible, but its worlds can not go back.' : 'Choose the version the server had, or a newer one. Worlds can not go back to an older one.'));
}

function receivedStep() {
  const { setup } = draft;
  const names = new Map(app.state.categories.flatMap((category) => category.features).map((feature) => [feature.id, feature.name]));
  const line = (title, list) => h('div.found', h('strong', title), h('span', list.length ? list.join(', ') : 'none'));
  const changed = Object.keys(setup.settings).length;
  return h('div.form',
    h('div.panel',
      line('Worlds', ['Survival', ...setup.worlds.map((one) => one.name), setup.games && 'Duels'].filter(Boolean)),
      line('Extras', setup.features.map((id) => names.get(id) || id)),
      line('Settings', [changed && `${changed} changed by your friend`, 'the rules of each world'].filter(Boolean))),
    setup.plugins.length > 0 && h('p.hint.warn', `Your friend also uses these plugins, which are not included: ${setup.plugins.join(', ')}. You can add them on the Plugins page.`),
    h('p', 'The worlds are new and empty. What your friend built is not in a setup.'),
    nameField(`What your friends see in their server list. Up to ${NAME_MAX} letters.`),
    versionField(`Your friend uses ${setup.minecraft}.`));
}

function turnsStep() {
  const { shared } = draft;
  return h('div.form',
    h('div.panel',
      h('div.found', h('strong', 'Server'), h('span', shared.name)),
      h('div.found', h('strong', 'Minecraft'), h('span', shared.minecraft)),
      h('div.found', h('strong', 'Newest world'), h('span', `${when(shared.at)}, from ${shared.by}, ${size(shared.size)}`)),
      shared.holder && h('div.found', h('strong', 'Running now'), h('span', `at ${shared.holder}`))),
    h('p', 'It always runs on one computer. When you start it here, the newest world is fetched first. When you stop it, your world goes back and a friend can go on.'),
    h('p.hint.warn', 'Only join people you trust. Their plugins run on your computer, and everything on the server is in your hands and theirs.'),
    field('Your name', h('input', { id: 'me', value: draft.me, maxLength: 30, oninput: (e) => change({ me: e.target.value }) }), 'Your friends see it when you run the server.'));
}

/* Which features the setup offers: those that work with a switch alone and are not modes of their own. */
const NOT_OFFERED = ['factions', 'hearts', 'hardcore', 'arenas', 'login'];

function offered() {
  return app.state.categories.filter((category) => !category.advanced && !category.bot).map((category) => ({
    ...category,
    features: category.features.filter((feature) => !feature.later && !NOT_OFFERED.includes(feature.id)),
  })).filter((category) => category.features.length);
}

function choose(id, on) {
  const all = new Map(app.state.categories.flatMap((category) => category.features).map((feature) => [feature.id, feature]));
  if (!on) {
    draft.features.delete(id);
    for (const other of [...draft.features]) if (all.get(other).needs?.includes(id)) choose(other, false);
    return;
  }
  const feature = all.get(id);
  for (const other of feature.clashes || []) if (draft.features.has(other)) choose(other, false);
  for (const need of feature.needs || []) choose(need, true);
  draft.features.add(id);
}

const waitText = (minutes) => (minutes < 60 ? `${minutes} minutes` : minutes === 60 ? '1 hour' : minutes < 24 * 60 ? `${minutes / 60} hours` : `Day ${minutes / 60 / 24 + 1}`);

/** The Nether, the End and better gear: open at once, after a while, or never. */
function opensPanel() {
  const { stages, waits } = app.state.gear;
  const row = ({ id, name }) => {
    const one = draft.opens[id];
    const wait = h('output', waitText(one.minutes));
    return h('div.opens', h('div.line', h('span.titled', glyph(id), h('strong', name)),
      segment(`opens-${id}`, name, one.mode, [['open', 'Open'], ['later', 'Later'], ['locked', 'Locked']], (mode) => { one.mode = mode; render(); })),
    // The steps get larger, so the slider goes by their place in the list.
    one.mode === 'later' && h('div.day', h('input', { id: `wait-${id}`, type: 'range', min: 0, max: waits.length - 1, value: waits.indexOf(one.minutes), 'aria-label': `${name}: opens after`, oninput: (e) => { one.minutes = waits[Number(e.target.value)]; wait.textContent = t(waitText(one.minutes)); } }), wait));
  };
  const opened = stages.every(({ id }) => draft.opens[id].mode === 'open');
  const advised = stages.every(({ id, advised: minutes }) => (minutes ? draft.opens[id].mode === 'later' && draft.opens[id].minutes === minutes : draft.opens[id].mode === 'open'));
  const preset = (value) => {
    for (const { id, advised: minutes } of stages) draft.opens[id] = { mode: value === 'advised' && minutes ? 'later' : 'open', minutes: minutes || 24 * 60 };
    render();
  };
  return h('div.panel.lines', h('div.line', h('h2', 'When things unlock'),
    segment('unlock', 'When things unlock', opened ? 'open' : advised ? 'advised' : '', [['open', 'All open'], ['advised', 'Recommended']], preset)),
  stages.map(row));
}

const ROMAN = ['Off', 'I', 'II', 'III', 'IV', 'V'];

/** The best gear, and in a part that is closed at first the highest level of each enchantment. */
function limitsPanel() {
  const { tiers, enchants } = app.state.gear;
  const { limits } = draft;
  const tier = (key, name) => h('div.line', h('span.titled', glyph(key), h('strong', name)),
    segment(`limit-${key}`, name, limits[key], tiers.map((one) => [one.id, one.name]), (value) => { limits[key] = value; render(); }));
  const level = ({ id, name, max }) => h('div.line', h('span', raw(t(name))),
    segment(`limit-${id}`, name, String(limits.enchants[id] ?? max), ROMAN.slice(0, max + 1).map((roman, i) => [String(i), roman]), (value) => { limits.enchants[id] = Number(value); render(); }));
  const changed = enchants.filter((one) => (limits.enchants[one.id] ?? one.max) !== one.max).length;
  const group = (of, title) => h('div.enchants', h('h3', title), enchants.filter((one) => one.of === of).map(level));
  return h('div.panel.lines', h('h2', 'Best gear allowed', tip('Better gear can not be crafted, worn or used. A stronger enchantment goes down to the limit.')),
    tier('armor', 'Armor'), tier('tools', 'Tools and weapons'),
    h('details.fold', { open: Boolean(app.values.enchantsOpen), ontoggle: (event) => { app.values.enchantsOpen = event.currentTarget.open; } },
      h('summary', 'Highest enchantments', changed > 0 && h('span.count', String(changed))),
      group('armor', 'Armor'), group('weapons', 'Weapons'), group('tools', 'Tools')));
}

/** Until somebody chooses extras, they follow the modes. */
function settleExtras() {
  if (draft.extrasChosen) return;
  draft.features = new Set();
  usualExtras().forEach((id) => choose(id, true));
}

function customizeStep() {
  settleExtras();
  const all = offered();
  const tab = all.find((one) => one.id === draft.extraTab) || all[0];
  const ids = (category) => category.features.map((one) => one.id);
  const everything = all.flatMap(ids).filter((id) => !NOT_IN_ALL.includes(id));
  const usual = usualExtras();
  const pick = (work) => { draft.extrasChosen = true; work(); render(); };
  const set = (wanted) => pick(() => { draft.features = new Set(); wanted.forEach((id) => choose(id, true)); });
  const preset = !draft.features.size ? 'none' : everything.every((id) => draft.features.has(id)) ? 'all'
    : draft.features.size === usual.length && usual.every((id) => draft.features.has(id)) ? 'popular' : '';
  return h('div.form',
    survivalRules() && [opensPanel(), limitsPanel()],
    h('div.panel',
      h('div.line', h('h2', 'Extras'), segment('extras', 'Extras', preset, [['none', 'All off'], ['popular', 'Popular'], ['all', 'All on']], (value) => set({ none: [], popular: usual, all: everything }[value]))),
      h('div.row.tabs.parts', { role: 'tablist', 'aria-label': 'Extras' }, all.map((one) => {
        const on = ids(one).filter((id) => draft.features.has(id)).length;
        return h('button', { type: 'button', id: `extras-${one.id}`, role: 'tab', 'aria-selected': String(one === tab), onclick: () => { draft.extraTab = one.id; render(); } }, one.name, on > 0 && h('span.count', String(on)));
      })),
      h('div.chip-set', tab.features.map((feature) => chip(`feature-${feature.id}`, feature.name, feature.text, draft.features.has(feature.id), () => pick(() => choose(feature.id, !draft.features.has(feature.id))))))));
}

// The same rule the main process checks at Install.
const PLAYER_NAME = /^\.?[A-Za-z0-9_]{1,17}$/;
const NAME_PROBLEM = 'A Minecraft name has only letters, numbers and _, without spaces or accents.';

const nameIsBad = (name) => Boolean(name.trim()) && !PLAYER_NAME.test(name.trim());

// The same limits as SERVER_SETTINGS in the main process.
const MAX_PLAYERS = 1_000_000;
const playersIsBad = (value) => !(Number.isInteger(Number(value)) && Number(value) >= 1 && Number(value) <= MAX_PLAYERS);

/** Only switches, one like the other. Everything that is typed waits on the last page. */
function playersStep() {
  const mods = modded();
  const line = (id, picture, title, key, help = null) => h('label.line', h('span.titled', glyph(picture), h('strong', title), help && tip(help)),
    toggle({ id, checked: draft[key], label: title, onchange: (e) => { draft[key] = e.target.checked; render(); } }));
  return h('div.form',
    h('div.panel.lines',
      !mods && line('bedrock', 'phone', 'Phones and consoles can join (Bedrock)', 'bedrock'),
      line('whitelist', 'lock', 'Only people I allow can join (whitelist)', 'whitelist'),
      line('online-mode', 'account', 'Only Microsoft accounts can join (online mode)', 'onlineMode', MICROSOFT_HELP),
      !mods && !draft.onlineMode && h('div.sub', line('password-login', 'key', 'Password login (strongly recommended)', 'passwords')),
      mods && !draft.onlineMode && h('p.hint.warn', 'Anyone can join under your name, and password login does not work with mods. Let in only people you allow.'),
      !mods && !draft.onlineMode && !draft.passwords && h('p.hint.warn', 'Without passwords anyone can join under your name.'),
      !mods && line('anti-cheat', 'shield', 'Anti-cheat', 'antiCheat', ANTI_CHEAT_HELP),
      !draft.setup && !mods && line('keep-inventory', 'keep', 'Keep inventory', 'keepInventory', 'Everyone keeps their items and XP when they die.'),
      !draft.setup && draft.kind === 'cubora' && line('moderation', 'moderation', 'Moderation', 'moderation', 'Mute and warn, a chat filter, reports from players, and AutoMod for Discord. Good when strangers can join.'),
      h('div.line', h('span.titled', glyph('difficulty'), h('strong', 'Difficulty')), segment('difficulty', 'Difficulty', draft.difficulty, [['peaceful', 'Peaceful'], ['easy', 'Easy'], ['normal', 'Normal'], ['hard', 'Hard']], (difficulty) => { draft.difficulty = difficulty; render(); }))));
}

/** Who the owner is. Without a name the server works too, but nobody is its operator yet. */
function ownerField() {
  const problem = h('span.problem', { id: 'owner-problem', hidden: !nameIsBad(draft.owner) }, NAME_PROBLEM);
  // The whitelist would keep the owner out of their own server.
  const noName = h('span.help', { id: 'owner-missing', hidden: Boolean(draft.owner.trim()) }, 'Needed to join: your server only lets in people you allow.');
  return h('div.field.owner', { className: draft.owner.trim() ? 'field owner' : 'field owner empty' }, h('label.label', { htmlFor: 'owner' }, 'Your Minecraft name'), h('input', {
    id: 'owner', value: draft.owner, maxLength: 17, placeholder: 'For example Alex_123', 'aria-invalid': nameIsBad(draft.owner) ? 'true' : undefined,
    oninput: (e) => {
      change({ owner: e.target.value });
      problem.hidden = !nameIsBad(draft.owner);
      noName.hidden = Boolean(draft.owner.trim());
      e.target.parentElement.classList.toggle('empty', !draft.owner.trim());
      e.target.setAttribute('aria-invalid', String(nameIsBad(draft.owner)));
    },
  }), problem, draft.whitelist && noName);
}

function maxPlayersField(memory) {
  const tooMany = h('span.problem', { id: 'max-problem', hidden: !playersIsBad(draft.maxPlayers) }, `Enter a whole number from 1 to ${MAX_PLAYERS}.`);
  return [field('Most players at once', h('input', {
    id: 'max', type: 'number', min: 1, max: MAX_PLAYERS, value: draft.maxPlayers, 'aria-invalid': playersIsBad(draft.maxPlayers) ? 'true' : undefined,
    oninput: (e) => {
      change({ maxPlayers: e.target.value });
      tooMany.hidden = !playersIsBad(draft.maxPlayers);
      e.target.setAttribute('aria-invalid', String(playersIsBad(draft.maxPlayers)));
      if (!playersIsBad(draft.maxPlayers)) memory.replaceChildren(memoryBlock());
    },
  })), tooMany];
}

/** Mods need a good deal more than Minecraft alone. */
function suggestMemory() {
  if (!draft.memoryChosen) draft.memoryMb = Math.min(app.state.memory.max, memoryFor(draft.maxPlayers).mb + (!modded() ? 0 : draft.pack?.mods > 80 ? 4096 : 2048));
}

/** The memory, which follows the number of players until the slider is moved. */
function memoryBlock() {
  suggestMemory();
  if (draft.version && draft.javaFor !== draft.version) {
    const mine = draft;
    mine.javaFor = mine.version;
    mine.java = null;
    call('javaFor', mine.version, mine.loader).then((java) => { mine.java = java; if (app.page === 'setup') render(); }).catch(() => {});
  }
  return memoryField(draft.memoryMb, (value) => { draft.memoryMb = value; draft.memoryChosen = true; }, draft.maxPlayers, { version: draft.version, java: draft.java });
}

/** Looks by itself whether the bot has arrived on a Discord server. */
async function lookForInvite() {
  if (app.page !== 'setup' || !draft?.bot || draft.discordGuilds?.length || steps()[draft.step] !== 'bot') return;
  const mine = draft;
  try {
    const guilds = await call('setupServers');
    if (mine !== draft || !guilds.length) return;
    Object.assign(mine, { discordGuilds: guilds, discordGuild: guilds.length === 1 ? guilds[0].id : null });
    if (mine.botView === 'invite' && mine.kind !== 'modded') mine.botView = 'build'; // it has arrived, so on to the next window
    render();
  } catch { /* the next round asks again */ }
}
setInterval(lookForInvite, 4000);

/** Once the bot is in: one button, and it builds the whole Discord server when the Minecraft server starts. */
function discordChoice() {
  const guilds = draft.discordGuilds;
  const name = guilds.find((one) => one.id === draft.discordGuild)?.name;
  if (draft.discordBuild) {
    return h('div.panel.line', h('p.good', h('span', raw(name)), h('span', ' gets built as soon as your server is on.')),
      h('button.link', { type: 'button', id: 'discord-undo', onclick: () => { draft.discordBuild = false; render(); } }, 'Undo'));
  }
  return h('div.form',
    guilds.length > 1 && field('Which Discord server?', select({
      id: 'discord-guild', value: draft.discordGuild || '', options: [...(draft.discordGuild ? [] : [['', 'Choose one…']]), ...guilds.map((one) => [one.id, one.name])],
      onchange: (e) => { draft.discordGuild = e.target.value; render(); },
    })),
    h('button.primary.big.wide', {
      type: 'button', id: 'discord-build', disabled: !name, onclick: async () => {
        const answer = await confirmDiscordBuild(name, draft.discordUses);
        if (!answer) return;
        draft.discordUses = answer.uses;
        draft.discordBuild = true;
        render();
      },
    }, 'Build my Discord server'));
}

/* The windows of the bot, in their order. Back goes through them one by one. */
const BOT_VIEWS = {
  ask: { title: 'Do you want a Discord bot?', body: botQuestion },
  token: { title: 'Make your bot', body: () => botSteps(draft.token, (token) => change({ token }), draft.bot?.name) },
  invite: { title: 'Invite your bot', body: botInvite },
  build: { title: 'Your Discord server', body: discordChoice },
};

function botQuestion() {
  const choice = (wanted, id, picture, title, text) => h('button.choice', {
    type: 'button', id, role: 'radio', 'aria-checked': String(draft.wantBot === wanted), onclick: () => { draft.wantBot = wanted; render(); },
  }, glyph(picture), h('strong', title), h('span', text));
  return h('div.form',
    h('div.choices', { role: 'radiogroup', 'aria-label': 'Do you want a Discord bot?' },
      choice(true, 'bot-yes', 'discord', 'Yes, set it up', modded() ? 'It joins the game chat with your Discord server, and starts and stops the server from there. Five minutes.' : 'It builds your Discord server and joins it with the game chat. Five minutes.'),
      choice(false, 'bot-no', 'clock', 'Not now', 'You can add it any time.')));
}

function botInvite() {
  const there = draft.discordGuilds?.length > 0;
  return h('div.form',
    h('p', h('span', there ? 'It has arrived: ' : 'The token works. Now invite '), h('b', raw(there ? draft.discordGuilds.map((one) => one.name).join(', ') : draft.bot.name)), !there && h('span', ' to your Discord server.')),
    inviteBox((smaller) => call('inviteSetupBot', smaller), there ? { button: 'Invite it to another server', main: false } : {}),
    !there && h('div.waiting', h('progress'), h('span', 'Waiting for the bot to join your Discord server…')));
}

function finishStep() {
  // A brought or shared server skips the basics, so the memory is suggested here.
  suggestMemory();
  suggestFolder();
  const fresh = !(draft.found || draft.shared || draft.setup);
  const memory = h('div', memoryBlock());
  const folder = h('div.field', h('span.label', 'Folder'), h('div.row', h('code.path', { id: 'root' }, raw(draft.root || '…')), h('button', {
    type: 'button', id: 'folder', onclick: (event) => act(event, async () => { const chosen = await call('chooseFolder'); if (chosen) { Object.assign(draft, { root: chosen, rootChosen: true }); render(); } }),
  }, 'Change')), draft.found && h('span.help', `Needs about ${size(draft.found.size + INSTALL_SIZE)} of free space.`));
  return h('div.form',
    fresh ? h('div.panel.form', nameField(), modded() ? h('p', `${programName()} for Minecraft ${draft.version}`) : versionField(), ownerField())
      : h('div.panel.line', h('strong', raw(draft.name)), h('span', `Minecraft ${draft.version}`)),
    draft.setup && h('div.panel', ownerField()),
    h('div.panel.form', !draft.found && !draft.shared && maxPlayersField(memory), memory),
    h('details.fold', { open: Boolean(app.values.finishMore), ontoggle: (event) => { app.values.finishMore = event.currentTarget.open; } }, h('summary', 'More options'),
      folder,
      fresh && !modded() && languageField(),
      fresh && hasSurvival() && !draft.world && field('Seed', h('input', { id: 'seed', type: 'text', maxLength: 60, placeholder: 'Empty: a surprise', value: draft.seed, oninput: (e) => change({ seed: e.target.value }) })),
      fresh && hasSurvival() && h('div.field', h('span.label', 'Your own world'),
        worldPicker(draft.world, (world) => {
          useWorld(world);
          render();
        }))),
    h('label.agree', h('input', { id: 'eula', type: 'checkbox', checked: draft.eula, onchange: (e) => change({ eula: e.target.checked }) }),
      h('span', 'I agree to the ', link('eula', 'Minecraft End User License Agreement'), '.')));
}

/** What Paper and Java take, for a server that is copied. */
const INSTALL_SIZE = 500 * 1024 ** 2;

/** Crystal SMP lives from strong gear, so there the limits only count when it is what the server is for and has some. */
function crystalOnly() {
  const { limits, opens } = draft;
  return !modes().some((one) => one.id !== 'crystal' && one.category === 'survival' && isPicked(one.id))
    && (Object.values(opens).some((one) => one.mode !== 'open') || limits.armor !== 'netherite' || limits.tools !== 'netherite' || Object.keys(limits.enchants).length > 0);
}

/** The worlds to make beside survival. */
const chosenWorlds = () => [...chosenKinds().map((kind) => ({ kind: kind.id, name: kind.name, ...(kind.id === 'crystal' && crystalOnly() && { features: ['unlocks', 'gearlimits'] }) })), ...chosenOwn().map(({ kind, name, twists, features }) => ({ kind, name, twists, features }))];

/** What opens when and what is limited, as the main process takes it: 0 is from the start, -1 is never. */
function chosenRules() {
  const opens = Object.fromEntries(Object.entries(draft.opens).map(([key, one]) => [key, { open: 0, locked: -1, later: one.minutes }[one.mode]]));
  return { keepInventory: draft.keepInventory, ...(survivalRules() && { opens, limits: draft.limits }) };
}

async function next(event) {
  const step = steps()[draft.step];
  if (step === 'finish') return install(event);
  if (step === 'bot') {
    const view = await nextBotView(event);
    if (view === null) return undefined;
    if (view) {
      draft.botView = view;
      clearProblems();
      return render(true);
    }
  }
  draft.step++;
  clearProblems();
  return render(true);
}

/** The bot's next window, false after the last one, or null when this one is not done. */
async function nextBotView(event) {
  const { botView: view, wantBot, token, bot, discordGuilds } = draft;
  if (view === 'ask') return wantBot === true && 'token';
  if (view === 'token') {
    if (!token) return bot ? 'invite' : null;
    // The main process keeps the token until the installation takes it.
    const result = await act(event, () => call('prepareBot', token));
    if (!result) return null;
    // Another bot is in other servers.
    if (result.bot.id !== bot?.id) Object.assign(draft, { discordGuilds: null, discordGuild: null, discordBuild: false });
    Object.assign(draft, { bot: result.bot, token: '' });
    if (result.missing.length) notice('warn', `Still switched off on the Bot page: ${result.missing.join(', ')}. The bot can not start without it.`);
    return 'invite';
  }
  // The whole Discord server is built by Cubora's plugin, which a server with mods does not have.
  return view === 'invite' && discordGuilds?.length > 0 && !modded() && 'build';
}

async function install(event) {
  if (draft.kind === 'cubora') settleExtras();
  const { root, version, memoryMb, name, maxPlayers, difficulty, whitelist, owner, eula, found, features, setup, shared, me } = draft;
  const { world, onlineMode, passwords, bedrock, language, wantBot } = draft;
  const fresh = !(found || setup || shared);
  const { kind, loader, mods, pack } = draft;
  const own = fresh && kind === 'cubora';
  const options = {
    discordBuild: draft.discordBuild ? { guild: draft.discordGuild, fresh: draft.discordFresh, uses: draft.discordUses } : undefined,
    loader: loader || undefined, mods: loader ? mods : undefined, pack: loader && pack ? { file: pack.file, version: pack.version } : undefined,
    onlineMode, passwordLogin: passwords, bedrock, world: world?.folder,
    root, version, memoryMb, name, maxPlayers, difficulty, whitelist, owner, eula, from: found?.from,
    plotLimit: fresh ? draft.plotLimit : undefined, seed: fresh && hasSurvival() ? draft.seed : undefined,
    moderation: fresh ? draft.moderation && own : undefined, closeMain: fresh && !hasSurvival(), noLobby: fresh && alone(),
    language: fresh ? language : undefined, rules: own ? chosenRules() : fresh && kind === 'vanilla' && draft.keepInventory ? { keepInventory: true } : undefined,
    worlds: fresh ? chosenWorlds() : [], features: own ? [...features] : fresh && kind === 'vanilla' ? [...draft.small] : [], antiCheat: draft.antiCheat,
    setup: setup || undefined, shared: shared ? { place: shared.place, me } : undefined,
  };
  // A bot that was checked and then turned down is not wanted.
  if (wantBot === false) await act(null, () => call('dropSetupBot'));
  if (!(await act(event, async () => { await call('install', options); app.state = await call('state'); return true; }))) return;
  Object.assign(app, { values: {}, heads: {}, history: [], historyAt: 0 });
  draft = null;
  if (app.state.servers.length === 1) offerTour(); // once, after the first server
  go('home');
  // A new server starts by itself. One that was brought in or is shared waits: its old place may still be running it.
  const starts = !found && !shared;
  notice('ok', starts ? 'Everything is installed. The server is starting.' : 'Everything is installed. Press Start.');
  if (starts) await startServer({ currentTarget: null });
}

function installingPage() {
  const { shared, found, world, loader, mods, pack } = draft || {};
  const { antiCheat, bedrock } = loader ? {} : draft || {};
  const all = shared ? [['fetch', 'The newest world'], ['java', 'Java'], ['paper', 'Paper, the Minecraft server'], ['unpack', 'Everything in its place']]
    : [(found || world) && ['copy', found ? 'Copy of your server' : 'Copy of your world'], ['java', 'Java'], ...(loader ? [pack && ['modpack', pack.name], ['loader', programName()], mods.length > 0 && ['mods', 'Your mods']] : [['paper', 'Paper, the Minecraft server'], ['plugin', 'Cubora']]), antiCheat && ['anticheat', 'Anti-cheat'], bedrock && ['addon', 'Phones and consoles']].filter(Boolean);
  const now = all.findIndex(([one]) => one === app.progress?.step);
  return h('section.setup', h('h1', 'Installing'),
    h('p', 'This takes a few minutes.'),
    h('ol.stages', all.map(([, name], i) => h('li', { className: i < now ? 'done' : i === now ? 'now' : '' }, name))),
    workLine(),
    h('div.row', h('button', { id: 'cancel', onclick: () => call('cancel') }, 'Cancel')));
}
