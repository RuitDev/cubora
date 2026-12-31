'use strict';

/* The first steps of a new server: Vanilla, Cubora or mods, and what belongs to each of them. */

const KIND_STEPS = {
  vanilla: ['kind', 'small', 'players', 'bot', 'finish'],
  cubora: ['kind', 'amount', 'shape', 'players', 'customize', 'bot', 'finish'],
  modded: ['kind', 'loader', 'players', 'bot', 'finish'],
};

/** What goes well with Vanilla: small, and nothing that changes how Minecraft is played. The first ones are on. */
const SMALL_EXTRAS_ON = ['homes', 'spawn', 'tpa', 'trade', 'friends', 'social', 'skins'];
const SMALL_EXTRAS = [...SMALL_EXTRAS_ON, 'warps', 'rtp', 'backpacks', 'veinminer', 'combatlog'];

const modded = () => draft.kind === 'modded';

function pickKind(kind) {
  if (kind === draft.kind) return;
  const { loader } = draft;
  // Vanilla and mods are one survival world.
  if (kind !== 'cubora') Object.assign(draft, { several: false, one: 'survival', own: [], picked: new Set(['survival']) });
  // With mods there is no password login, so Minecraft itself checks who somebody is.
  if (!draft.world?.accounts) draft.onlineMode = kind === 'modded';
  Object.assign(draft, { kind, loader: null, mods: [], pack: null, modsWay: 'pack', memoryChosen: false });
  if (loader) {
    draft.version = null;
    loadVersions();
  }
  render();
}

const MODS_WARNING = 'Most Cubora features do NOT work on a server with mods';

/** Said more than once on purpose: it can not be changed later. */
const modsWarning = () => h('div.no-cubora', { id: 'no-cubora', role: 'alert' }, h('strong', MODS_WARNING),
  h('span', 'No game modes, menus, shops or ranks, no password login, and no phones or consoles. What works: this launcher, a small Discord bot, and !home, !tpa and !spawn in the chat.'));

function kindStep() {
  const choice = (kind, picture, title, text, points) => h('button.choice', {
    type: 'button', id: `kind-${kind}`, role: 'radio', 'aria-checked': String(draft.kind === kind), onclick: () => pickKind(kind),
  }, h('span.big-glyph', glyph(picture)), h('strong', title), h('span', text),
  h('ul.points', points.map(([yes, point]) => h('li', { className: yes ? 'yes' : 'no' }, point))));
  return h('div.form',
    h('div.choices.three', { role: 'radiogroup', 'aria-label': 'What kind of server?' },
      choice('vanilla', 'survival', 'Vanilla', 'Normal Minecraft with your friends.', [
        [true, 'Small extras such as /home, each can be off'], [true, 'Discord bot, if you want'], [false, 'No game modes, no mods']]),
      choice('cubora', 'games', 'Cubora', 'Everything Cubora can do.', [
        [true, 'Lifesteal, Skyblock, duels and more'], [true, 'Menus, money, shops, ranks'], [true, 'Discord bot, if you want'], [false, 'No mods']]),
      choice('modded', 'plugins', 'Mods', 'A ready modpack, or your own mods.', [
        [true, 'Modpacks in one click'], [true, 'Friends get the same mods'], [true, 'Small Discord bot, if you want'], [false, 'No Cubora game modes or menus']])),
    modded() && modsWarning());
}

/** Vanilla: one switch for each extra. */
function smallStep() {
  const all = new Map(app.state.categories.flatMap((category) => category.features).map((one) => [one.id, one]));
  const set = (ids) => { draft.small = new Set(ids); render(); };
  const value = !draft.small.size ? 'none' : draft.small.size === SMALL_EXTRAS.length ? 'all' : '';
  return h('div.form',
    h('div.panel.lines',
      h('div.line', h('span', 'Switch off what you do not want. With all of them off it is pure Minecraft.'),
        segment('small', 'Small extras', value, [['none', 'All off'], ['all', 'All on']], (one) => set(one === 'all' ? SMALL_EXTRAS : []))),
      SMALL_EXTRAS.map((id) => h('label.line', h('div', h('strong', all.get(id).name), h('p.help', all.get(id).text)),
        toggle({ id: `small-${id}`, checked: draft.small.has(id), label: all.get(id).name, onchange: (e) => set(e.target.checked ? [...draft.small, id] : [...draft.small].filter((one) => one !== id)) })))));
}

/** Where players go, as a small picture: you and your friends, then perhaps the lobby, then the worlds. */
function worldMap(lobby, worlds) {
  const arrow = () => h('span.to', { 'aria-hidden': 'true' }, '→');
  return h('span.world-map',
    h('span.stop', glyph('friends'), h('span', 'You and friends')), arrow(),
    lobby && [h('span.stop.lobby', glyph('home'), h('span', lobby)), arrow()],
    h('span.ends', worlds.map((one) => h('span.stop.world', one))));
}

function amountStep() {
  const choice = (several, id, title, text, map) => h('button.choice', {
    type: 'button', id, role: 'radio', 'aria-checked': String(draft.several === several), onclick: () => {
      if (several && !draft.several) draft.picked = new Set([draft.one]);
      if (!several && draft.several) {
        draft.one = [...draft.picked][0] || 'survival';
        draft.own = draft.own.filter((one) => one.id === draft.one);
      }
      draft.several = several;
      render();
    },
  }, h('strong', title), h('span', text), map);
  return h('div.form',
    h('div.choices.one-below', { role: 'radiogroup', 'aria-label': 'How many worlds?' },
      choice(false, 'one-world', 'One world', 'You join and you are in it, all together. Best for a few friends.', worldMap(null, ['Survival'])),
      choice(true, 'more-worlds', 'Several worlds', 'You join in a lobby and choose where to play. You can change worlds at any time, and each world has its own items.', worldMap('Lobby', ['Survival', 'Creative', 'Duels']))),
    h('p.help', 'You choose what is in them on the next page. More worlds can be added later.'));
}

const LOADER_TEXTS = {
  fabric: 'Quick and light. Many small mods.',
  neoforge: 'Most big mods for newer Minecraft.',
  forge: 'Big mods, mostly for older Minecraft.',
};

/** What a modpack is made for is not a choice any more. */
function takePack(pack) {
  Object.assign(draft, { pack, loader: pack.loader, version: pack.minecraft, mods: [], memoryChosen: false });
  if (['My server', ''].includes(draft.name.trim())) draft.name = pack.name.slice(0, NAME_MAX).trim();
  render();
}

function dropPack() {
  Object.assign(draft, { pack: null, loader: null, version: null, versions: null, mods: [] });
}

async function findPacks(event) {
  const found = await act(event, () => call('searchPacks', app.values.packQuery || ''));
  if (!found) return;
  app.values.packs = found;
  render();
}

const PACK_TRUST = {
  title: 'Take this modpack?',
  text: 'The mods in it can do anything the server can, also with files on this computer. Only take a modpack you trust.',
  yes: 'Take it',
};

function packPart() {
  const { pack } = draft;
  if (pack) {
    return h('div.panel.line', { id: 'pack' }, h('div', h('strong', raw(`${pack.name} ${pack.number}`)),
      h('p.help', `${programName()} for Minecraft ${pack.minecraft}, ${pack.mods} mods`)),
    h('button', { type: 'button', id: 'pack-other', onclick: () => { dropPack(); render(); } }, 'Choose another'));
  }
  const { packs } = app.values;
  const take = (get) => async (event) => {
    const button = { currentTarget: event.currentTarget };
    const mine = draft;
    if (!(await confirmFirst(PACK_TRUST))) return;
    const found = await act(button, get);
    if (found && mine === draft) takePack(found);
  };
  if (!packs && !app.values.packsAsked) {
    app.values.packsAsked = true;
    queueMicrotask(() => findPacks(null));
  }
  return h('div.panel',
    h('form.row', { onsubmit: (e) => { e.preventDefault(); findPacks({ currentTarget: $('pack-go') }); } },
      h('input', { id: 'pack-query', type: 'search', placeholder: 'For example: Cobblemon', 'aria-label': 'Look for a modpack', value: app.values.packQuery || '', oninput: (e) => { app.values.packQuery = e.target.value; } }),
      h('button', { id: 'pack-go', type: 'submit' }, 'Search'),
      h('button', { type: 'button', id: 'pack-file', onclick: take(() => call('choosePack')) }, 'I have the file'), tip('A modpack file ends in .mrpack. What you type here is sent to modrinth.com, a free library.')),
    !packs ? h('p.help', 'Looking for modpacks…') : packs.length ? h('ul.people', packs.map((one) => h('li',
      h('div', h('strong', raw(one.name)), h('span.help.block', raw(`${one.text} · Minecraft ${one.minecraft}`))),
      h('button.small', { type: 'button', id: `pack-${one.id}`, onclick: take(() => call('lookIntoPack', one.id)) }, 'Take it')))) : h('p.help', 'Nothing found. Try another word.'));
}

function loaderStep() {
  const pick = (id) => {
    if (id === draft.loader) return;
    Object.assign(draft, { loader: id, version: null });
    loadVersions();
    render();
  };
  const add = (files) => { draft.mods = [...new Set([...draft.mods, ...files])]; render(); };
  const nameOf = (file) => file.split(/[\\/]/).at(-1);
  const own = draft.modsWay === 'own';
  return h('div.form',
    modsWarning(),
    segment('mods-way', 'Which mods?', draft.modsWay, [['pack', 'A ready modpack'], ['own', 'My own mods']], (way) => {
      if (way !== draft.modsWay) dropPack();
      draft.modsWay = way;
      render();
    }),
    !own && packPart(),
    own && h('div.field', h('span.label', 'What are your mods made for?'),
      h('div.types', { role: 'radiogroup', 'aria-label': 'What are your mods made for?' }, app.state.loaders.map(({ id, name }) => h('button.card', {
        type: 'button', id: `loader-${id}`, role: 'radio', 'aria-checked': String(draft.loader === id), onclick: () => pick(id),
      }, h('strong', name), h('span.help', LOADER_TEXTS[id])))),
      h('span.help', 'The page where you got a mod says it. All of them have to be for the same one.')),
    own && draft.loader && versionField('Take the one your mods are made for. It can not be changed later.'),
    own && draft.loader && h('div.field', h('span.label', 'Mods'),
      draft.mods.length > 0 && h('ul.people', draft.mods.map((file, i) => h('li', raw(nameOf(file)), h('button.small', { type: 'button', id: `drop-mod-${i}`, onclick: () => { draft.mods = draft.mods.filter((one) => one !== file); render(); } }, 'Remove')))),
      h('div.row', h('button', { type: 'button', id: 'choose-mods', onclick: async (event) => { const files = await act(event, () => call('choosePlugins', true)); if (files?.length && await trusted()) add(files); } }, 'Choose mod files'),
        h('span.help', 'Or add them later on the Mods page.'))),
    h('p.hint', 'Everyone who plays needs the same mods in their own Minecraft. Friends with this launcher get them in one click, on the Play page.'));
}
