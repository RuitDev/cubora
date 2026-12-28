'use strict';

/* Settings that belong to one world, and making more worlds. */

const readWorlds = () => app.state.server.state === 'running' && act(null, async () => { await call('readWorlds'); await call('readWorld'); });

function worldsPage() {
  const { worlds, server } = app.state;
  const all = worlds?.list.filter((one) => !one.removed) || [];
  const world = all.find((one) => one.id === app.values.world) || all[0];
  const adding = app.values.addWorld;
  const hasLobby = worlds?.lobby === 'ready' && server.state === 'running';
  const inLobby = hasLobby && app.values.world === 'lobby';
  if (app.values.sendWorld) return h('section', head('Send in a world'), sendWorldPage());
  if (adding) return h('section', head('Add a world'), addWorldPanel(adding));
  return h('section', head('Worlds', h('button', { id: 'add-world', disabled: ['starting', 'stopping'].includes(server.state), onclick: () => { app.values.addWorld = {}; render(); } }, 'Add a world')),
    waitingWorldsPanel(),
    worlds && h('div.row.tabs', { role: 'tablist', 'aria-label': 'Worlds' }, all.map((one) => h('button', {
      id: `world-${one.id}`, role: 'tab', 'aria-selected': String(one === world && !inLobby), onclick: () => { app.values.world = one.id; render(); },
    }, one.name)), hasLobby && h('button', {
      id: 'world-lobby', role: 'tab', 'aria-selected': String(inLobby), onclick: () => { app.values.world = 'lobby'; render(); },
    }, 'Lobby')),
    worlds?.lobby === 'building' && h('p.hint', 'The lobby is still being built. This takes about a minute.'),
    !worlds && plainTypePanel(),
    server.state !== 'running'
      ? h('div.panel', h('p', server.state === 'stopped' ? 'Start the server to change its worlds.' : 'One moment…'), h('div.row', server.state === 'stopped' && powerButtons()), server.state === 'stopped' && !worlds && startOverRow())
      : inLobby ? lobbyPanel(worlds) : world ? worldPanels(world) : plainWorldPanels(),
    server.state === 'running' && !app.phone && loadPanel(),
    !app.phone && h('p', h('button.link', { id: 'send-in', onclick: () => { app.values.sendWorld = {}; render(true); } }, 'Send in a world for everyone')),
    removedWorldsPanel());
}

const pressIn = (id) => (action, text) => h('button', { id: `do-${action}`, onclick: (event) => act(event, () => call('world', action, id)) }, text);

function skyPanel(id) {
  const press = pressIn(id);
  return h('div.columns',
    h('div.panel', h('h2', 'Time of day'), h('div.row', press('morning', 'Morning'), press('noon', 'Noon'), press('evening', 'Evening'), press('night', 'Night'))),
    h('div.panel', h('h2', 'Weather'), h('div.row', press('clear', 'Clear'), press('rain', 'Rain'), press('thunder', 'Thunder'))));
}

/** Normal, Lifesteal or Hardcore for a server with one world; also while it is off. */
function plainTypePanel() {
  const { features, waitingSettings } = app.state;
  const modules = ['hearts', 'hardcore'].map((id) => features?.find((one) => one.id === id));
  if (modules.some((one) => !one)) return null;
  const [hearts, hardcore] = modules.map(isOn);
  const waiting = Object.keys(waitingSettings).some((key) => key === 'hearts.enabled' || key === 'hardcore.enabled');
  return h('div.panel', survivalTypes('type', hearts ? 'lifesteal' : hardcore ? 'hardcore' : 'normal', (type) => act(null, () => call('setSurvivalType', type)).then(() => render())),
    waiting && h('p.help', 'It changes at the next start.'));
}

/** The same choice for one of several survival worlds. The other one goes off first: a world has one of the two. */
function worldType(world) {
  const [hearts, hardcore] = ['hearts', 'hardcore'].map((id) => world.features.find((one) => one.id === id));
  if (world.kind !== 'survival' || !hearts || !hardcore || hearts.locked || hardcore.locked) return null;
  return h('div.panel', survivalTypes('type', hearts.on ? 'lifesteal' : hardcore.on ? 'hardcore' : 'normal', async (type) => {
    await act(null, async () => {
      if (hearts.on) await call('setInWorld', world.id, 'hearts', false);
      if (hardcore.on) await call('setInWorld', world.id, 'hardcore', false);
      if (type !== 'normal') await call('setInWorld', world.id, type === 'lifesteal' ? 'hearts' : 'hardcore', true);
    });
    render();
  }));
}

/** The rules people look for first, above everything else. */
const mainRules = (...lines) => h('div.panel.lines', { id: 'main-rules' }, h('h2', 'Main rules'), lines);

/** The day the Nether or the End opens, when that is later than the first one. */
function opensOn(id) {
  const module = app.state.features?.find((one) => one.id === 'unlocks');
  const setting = module && isOn(module) && module.settings.find((one) => one.key === `unlocks.${id}-day`);
  const day = setting ? Number(app.state.waitingSettings[setting.key] ?? setting.value) : 1;
  const minutes = setting && Number(app.state.waitingSettings[`unlocks.${id}-minutes`] ?? module.settings.find((one) => one.key === `unlocks.${id}-minutes`)?.value);
  if (day > 0 && minutes > 0) return `Opens after ${minutes < 60 ? `${minutes} minutes` : minutes === 60 ? '1 hour' : `${Math.round(minutes / 60)} hours`}.`;
  return day > 1 && `Opens on day ${day}.`;
}

/** The Nether and the End of a server with one world, which are settings of the whole server. */
function sideLines() {
  const module = app.state.features?.find((one) => one.id === 'mainrules');
  if (!module) return null;
  const waiting = app.state.waitingSettings;
  return [['nether', 'The Nether is open'], ['end', 'The End is open']].map(([id, title]) => {
    const setting = module.settings.find((one) => one.key === `mainrules.${id}`);
    if (!setting) return null;
    const open = !isOn(module) || (waiting[setting.key] ?? setting.value) === 'on';
    return h('div.line', h('div', h('strong', title), h('p.help', (open && opensOn(id)) || 'Off: nobody gets in, and who is inside is brought out. Nothing there is deleted.')),
      toggle({ id: `side-${id}`, checked: open, label: title, onchange: async (e) => {
        const on = e.target.checked;
        if (!isOn(module)) await act(null, () => call('setFeature', 'mainrules.enabled', true));
        changeFeature(setting.key, on);
      } }));
  });
}

/** A server with one plain world: the buttons and switches Minecraft has itself. */
function plainWorldPanels() {
  const { rules, settings } = app.state;
  const rule = (id, title, text) => h('div.line', h('div', h('strong', title), h('p.help', text)),
    toggle({ id: `rule-${id}`, checked: rules[id], disabled: !(id in rules), label: title, onchange: (event) => act(null, () => call('setRule', id, event.target.checked)) }));
  return [
    h('div.panel.line', h('strong', 'Start this world over'), startOverRow()),
    mainRules(rule('keepInventory', 'Keep inventory', 'Players keep their items and XP when they die.'), sideLines()),
    skyPanel(),
    h('div.panel.lines',
      rule('alwaysDay', 'Always day', 'The sun stays up.'),
      rule('sameWeather', 'Always clear weather', 'No rain or storms.'),
      rule('noGriefing', 'Mobs do not damage blocks', 'Creepers leave your house alone. Villagers then stop farming too.'),
      // Only newer Minecraft has this as a rule; older versions have it under Server settings.
      !('pvp' in settings) && rule('pvp', 'Players can hurt each other', 'Also called PvP.'),
      rule('mobSpawning', 'Animals and monsters appear', 'Off: no new ones appear by themselves.'),
      rule('fallDamage', 'Falling hurts', 'Off: no damage from heights.'),
      rule('healing', 'Health comes back by itself', 'When players have eaten enough.'),
      rule('quickRespawn', 'Respawn at once', 'No death screen.'),
      rule('phantoms', 'Phantoms', 'They attack players who do not sleep for days.'),
      rule('advancements', 'Tell everyone about advancements', 'The message in the chat.'),
      h('div.line', h('div', h('strong', 'Difficulty'), h('p.help', 'Peaceful removes the monsters.')),
        select({ id: 'world-difficulty', value: settings.difficulty, options: ['peaceful', 'easy', 'normal', 'hard'], onchange: (e) => act(null, () => call('saveSettings', { difficulty: e.target.value })) }))),
    h('p.small', 'To use more commands in the game, make yourself an operator on the Players page.')];
}

/** One of several worlds, as Cubora describes it. */
function worldPanels(world) {
  const set = async (key, value) => {
    const answer = await act(null, () => call('setInWorld', world.id, key, value));
    if (answer) notice('ok', answer);
    render(); // also puts a switch back that was refused
  };
  const control = (rule) => (rule.id === 'twist' ? null : rule.type === 'choice'
    ? select({ id: `rule-${rule.id}`, value: rule.value, options: rule.labels ? rule.options.map((one) => [one, rule.labels[one] || one]) : rule.options, onchange: (e) => set(rule.id, e.target.value) })
    : toggle({ id: `rule-${rule.id}`, checked: rule.value === 'on', label: rule.name, onchange: (e) => set(rule.id, e.target.checked) }));
  // The kind of survival has cards of its own above them.
  const types = worldType(world);
  const featureGroups = sorted(world.features.filter((one) => !one.locked && !(types && ['hearts', 'hardcore'].includes(one.id))))
    .map((group) => ({ ...group, modules: group.modules.filter((one) => one.on || ['hearts', 'hardcore'].includes(one.id) || !['modes', 'games'].includes(group.id)) })) // a mode is a world of its own
    .filter((group) => group.modules.length);
  const othersOpen = app.state.worlds.list.some((one) => !one.removed && one.id !== world.id);
  const twist = world.rules.some((one) => one.id === 'twist');
  const first = ['keep-inventory', 'nether', 'end'].map((id) => world.rules.find((one) => one.id === id)).filter(Boolean);
  const ruleLine = (rule) => h('div.line', h('div', h('strong', rule.name), h('p.help', (rule.value === 'on' && ['nether', 'end'].includes(rule.id) && opensOn(rule.id)) || rule.about)), control(rule));
  const parts = [['features', 'Features'], ['rules', 'Rules'], ...(twist ? [['twists', 'Funny twists']] : []), ['sky', 'Time and weather'], ['map', 'Name and spawn']];
  const part = parts.some(([id]) => id === app.values.worldPart) ? app.values.worldPart : 'features';
  const content = {
    features: () => [types, h('div.panel.form', h('h2', `Features in ${world.name}`),
      featureGroups.map((group) => h('div.field', h('span.label', group.name), h('div.chip-set', group.modules.map((one) => {
        const { name, text } = describe(one.id, { name: one.name, text: one.about });
        return chip(`in-world-${one.id}`, name, text, one.on, () => set(one.id, !one.on));
      })))))],
    rules: () => h('div.panel.lines', h('h2', `Rules in ${world.name}`), world.rules.filter((rule) => rule.id !== 'twist' && !first.includes(rule)).map(ruleLine)),
    twists: () => twistPanel(world, set),
    sky: () => skyPanel(world.id),
    map: () => [
      (world.build || world.plain) && h('div.panel', h('h2', 'Spawn', world.build && !app.phone && tip('A .schem file, from WorldEdit or a website with buildings, or a .nbt file from a structure block.')),
        h('div.row',
          world.build && !app.phone && h('button', { id: 'build-spawn', onclick: (event) => bringBuild(event, world.id, `Build it at the spawn of ${world.name}?`, 'Everything that stands in its place at the spawn is replaced. Make a backup on the Backups page first if you are not sure.') }, 'Upload a spawn'),
          world.plain && h('button', { id: 'plain-world', onclick: (event) => plainWorld(event, world) }, 'Make it plain Minecraft'))),
      (!world.main || othersOpen) && h('div.panel', h('h2', 'This world'), h('div.row',
        !world.main && h('input', { id: 'world-name', maxLength: 32, value: app.values.worldName ?? world.name, 'aria-label': 'Name of the world', oninput: (e) => { app.values.worldName = e.target.value; } }),
        !world.main && h('button', { id: 'rename-world', onclick: (event) => worldTask(event, 'rename', world.id, $('world-name').value) }, 'Rename'),
        othersOpen && h('button', {
          id: 'remove-world',
          onclick: async (event) => {
            const button = { currentTarget: event.currentTarget };
            if (await confirmFirst({ title: `Close ${world.name}?`, text: 'Everyone in it is taken out, and nobody can go there until you open it again. Its files stay.', yes: 'Close it', danger: true })) worldTask(button, 'remove', world.id);
          },
        }, 'Close this world'))),
    ],
  };
  return [
    world.renew && h('div.panel.line', h('div', h('strong', world.kind === 'skyblock' ? 'Start all islands over' : 'Start this world over'), world.seed && h('p.help', h('span', 'Seed '), h('code', raw(world.seed)))),
      h('button', { id: 'new-map', onclick: (event) => renewWorld(event, world) }, 'Start over')),
    first.length > 0 && mainRules(first.map(ruleLine)),
    h('div.row.tabs.parts', { role: 'tablist', 'aria-label': `Settings of ${world.name}` }, parts.map(([id, name]) => h('button', {
      id: `part-${id}`, role: 'tab', 'aria-selected': String(id === part), onclick: () => { app.values.worldPart = id; render(); },
    }, name, id === 'features' && h('span.count', `${world.features.filter((one) => one.on).length} on`)))),
    content[part](),
  ];
}

async function afterWorld(event, ...request) {
  const answer = await act(event, () => call(...request));
  if (!answer) return;
  notice('ok', answer);
  render();
}

/** Asks how a world starts over. Resolves { same, seed }, or null. */
function askStartOver({ title, seeded, same, text }) {
  const dialog = $('dialog');
  let how = 'new';
  let seed = '';
  return new Promise((resolve) => {
    const draw = () => {
      dialog.replaceChildren(h('h2', title), h('p', text),
        h('div.form',
          (same || seeded) && segment('over', 'Which map?', how, [['new', 'A new map'], same && ['same', 'The same map'], seeded && ['seed', 'From a seed']].filter(Boolean), (value) => { how = value; draw(); $('over-text')?.focus(); }),
          how === 'seed' && field('Seed', h('input', { id: 'over-text', type: 'text', maxLength: 60, placeholder: 'Paste it here', value: seed, oninput: (e) => { seed = e.target.value; $('over-yes').disabled = !seed.trim(); } }))),
        h('div.row.end', h('button', { onclick: () => dialog.close('no') }, 'Cancel'),
          h('button.danger', { id: 'over-yes', disabled: how === 'seed' && !seed.trim(), onclick: () => dialog.close('yes') }, 'Start over')));
    };
    draw();
    dialog.classList.add('start-over');
    dialog.returnValue = '';
    dialog.onclose = () => {
      dialog.classList.remove('start-over');
      resolve(dialog.returnValue === 'yes' ? { same: how === 'same', seed: how === 'seed' ? seed : '' } : null);
    };
    dialog.showModal();
  });
}

async function renewWorld({ currentTarget }, world) {
  const islands = world.kind === 'skyblock';
  const wanted = await askStartOver({
    title: `Start over in ${world.name}?`, seeded: world.seeded, same: !islands && world.kind !== 'plots',
    text: islands ? 'Every island is given up, and everyone starts without items.' : 'Everyone starts without items. The old map stays on your disk.',
  });
  if (wanted) afterWorld({ currentTarget }, 'renewWorld', world.id, wanted.same, wanted.seed);
}

async function plainWorld({ currentTarget }, world) {
  if (await confirmFirst({ title: `Plain Minecraft in ${world.name}?`, text: 'Everything Cubora adds to the game is switched off in this world. You can switch single features on again below.', yes: 'Switch off' })) afterWorld({ currentTarget }, 'plainWorld', world.id);
}

async function bringBuild({ currentTarget }, id, title, text) {
  const file = await act({ currentTarget }, () => call('chooseBuild'));
  if (file && await confirmFirst({ title, text, yes: 'Build it' })) afterWorld({ currentTarget }, 'placeBuild', id, file);
}

function lobbyPanel(worlds) {
  if (app.phone) return h('div.panel', h('h2', 'Lobby'), h('p.help', 'You can bring a lobby of your own on the computer.'), worlds.ownLobby && h('div.row', h('button', { id: 'village-lobby', onclick: (event) => afterWorld(event, 'villageLobby') }, 'Back to the village')));
  return h('div.panel', h('h2', 'Lobby'),
    h('p.help', worlds.ownLobby ? 'Players arrive in the lobby you uploaded.' : 'Players arrive in the village. You can also use a lobby of your own, from a .schem or .nbt file.'),
    h('div.row', h('button', { id: 'build-lobby', onclick: (event) => bringBuild(event, 'lobby', 'Use this as the lobby?', 'Players arrive in it from now on, with the figures in front of them. The village stays, and you can go back to it here.') }, 'Upload a lobby'),
      worlds.ownLobby && h('button', { id: 'village-lobby', onclick: (event) => afterWorld(event, 'villageLobby') }, 'Back to the village')));
}

/** For a server with one plain world. It is off or restarts for it. */
function startOverRow() {
  return h('div.row', h('button', {
    id: 'start-over',
    onclick: async ({ currentTarget }) => {
      const on = app.state.server.state !== 'stopped';
      const wanted = await askStartOver({ title: 'Start over with a new world?', seeded: true, same: false, text: `Everyone starts without items. The old world stays on your disk, in the folder old-worlds.${on ? ' The server restarts.' : ''}` });
      if (wanted) afterWorld({ currentTarget }, 'startOver', wanted.seed);
    },
  }, 'Start over'));
}

/** One line with a box to tick. */
const tickLine = (id, title, text, checked, onchange) => h('div.line', h('div', h('strong', title), h('p.help', text)),
  h('input', { id, type: 'checkbox', checked, 'aria-label': title, onchange }));

/** The funny twists of one world: tick as many as you like. */
function twistPanel(world, set) {
  const rule = world.rules.find((one) => one.id === 'twist');
  if (!rule) return null;
  const picked = ['off', 'random'].includes(rule.value) ? [] : rule.value.split(',');
  const offered = app.state.twists.filter((one) => rule.options.includes(one.id));
  // The one just ticked goes last, so that it replaces what does not go with it, such as giant and tiny.
  const tick = (id, on) => {
    const list = picked.filter((one) => one !== id);
    if (on) list.push(id);
    set('twist', list.join(',') || 'off');
  };
  const line = (one) => tickLine(`twist-${one.id}`, one.name, one.text, picked.includes(one.id), (e) => tick(one.id, e.target.checked));
  // A variant, such as tiny legs, is one tick under its mode and changes it.
  const mode = (one) => {
    const variant = offered.find((other) => other.of === one.id);
    if (!variant) return line(one);
    const legs = picked.includes(variant.id);
    return [
      tickLine(`twist-${one.id}`, one.name, one.text, legs || picked.includes(one.id), (e) => tick(legs ? variant.id : one.id, e.target.checked)),
      (legs || picked.includes(one.id)) && h('div.variant', tickLine(`twist-${variant.id}`, variant.name, variant.text, legs, (e) => tick(e.target.checked ? variant.id : one.id, true))),
    ];
  };
  return h('div.panel.lines', h('h2', `Challenges in ${world.name}`),
    tickLine('twist-random', 'Surprise us', 'A new mode by chance every 20 minutes.', rule.value === 'random', (e) => set('twist', e.target.checked ? 'random' : 'off')),
    offered.filter((one) => !one.of && !one.apart).map(mode),
    h('h3', 'Sounds'),
    offered.filter((one) => one.apart).map(line),
    soundsButton());
}

const soundsButton = () => !app.phone && h('div.row', h('button', { id: 'open-sounds', onclick: () => go('sounds') }, 'Record our own sounds'));

async function worldTask(event, task, id, name) {
  const answer = await act(event, () => call('worldTask', task, id, name));
  if (!answer) return;
  app.values.worldName = undefined;
  notice('ok', answer);
  render();
}

/** The same tiles as in the setup. A name, challenges and extras make it a mode of one's own. */
function addWorldPanel(adding) {
  const { worldKinds, worlds, waitingWorlds, server, busy, modeCategories } = app.state;
  // A running Cubora says itself what it can make; plain words for it come from the launcher.
  const list = worldKinds.map((kind) => {
    const real = worlds?.kinds.find((one) => one.id === kind.id);
    const there = !kind.many && (real?.exists || waitingWorlds.some((one) => one.kind === kind.id));
    return { ...kind, off: there ? 'There is one already' : worlds && !real ? 'Update Cubora first' : null };
  });
  if (adding.open === undefined) adding.open = modeCategories[0].id;
  // A world of one's own becomes a survival world with the user's map in it.
  const own = adding.kind === 'own';
  const kind = own ? { id: 'survival', category: 'survival', name: adding.world?.name || 'My world' } : list.find((one) => one.id === adding.kind);
  const change = (values) => { Object.assign(adding, values); render(); };
  const make = async (event) => {
    event.preventDefault();
    if (own && !adding.world) return notice('warn', 'Choose your world first.');
    if (own && server.state === 'running' && !(await confirmFirst({ title: 'Add your world now?', text: 'The server starts again to load it. Everyone who is on is disconnected for a moment.', yes: 'Add it' }))) return;
    const fits = (id) => app.state.worldExtras.some((one) => one.id === id && !one.not.includes(kind.id));
    const answer = await act({ currentTarget: $('make-world') }, () => call('createWorld', kind.id, $('new-world-name').value,
      kind.id === 'fun' ? adding.twists || [] : [], (adding.features || []).filter(fits), own ? adding.world.folder : null));
    if (!answer) return;
    app.values.addWorld = null;
    notice('ok', answer);
    render();
  };
  return h('form.form', { onsubmit: make },
    modeTiles({
      list, chosen: (id) => id === adding.kind, open: adding.open, onopen: (open) => change({ open }), onpick: (id) => change({ kind: id, name: undefined }),
      extra: adding.open === 'survival' && !app.phone && h('button.card.add', { type: 'button', id: 'mode-own', 'aria-pressed': String(own), onclick: () => change({ kind: 'own', name: undefined }) }, h('strong', '+ A world I have')),
    }),
    !app.phone && communityPanel(own && adding.world, (world) => { change({ kind: 'own', name: undefined, world }); $('make-world')?.scrollIntoView({ block: 'end' }); }),
    kind && h('div.panel.form',
      own && h('div.field', h('span.label', 'Your world'), worldPicker(adding.world, (world) => change({ world }))),
      field('Name', h('input', { id: 'new-world-name', maxLength: 32, value: adding.name ?? kind.name, oninput: (e) => { adding.name = e.target.value; } })),
      kind.id === 'fun' && h('div.field', h('span.label', 'What is different?', tip('With nothing chosen, players pick one in the game: /challenge.')), twistChips(adding.twists || [], (twists) => change({ twists }))),
      kind.category !== 'games' && h('div.field', h('span.label', 'Also in it'), extraChips(kind.id, adding.features || [], (features) => change({ features })))),
    h('div.row.end', h('button', { type: 'button', onclick: () => { app.values.addWorld = null; render(); } }, 'Cancel'),
      h('button.primary', { id: 'make-world', disabled: Boolean(busy) || !kind }, server.state === 'stopped' ? 'Make it at the next start' : 'Make the world')));
}

function waitingWorldsPanel() {
  const { waitingWorlds, server } = app.state;
  if (!waitingWorlds.length) return null;
  return h('div.panel.lines', h('h2', server.state === 'stopped' ? 'Made at the next start' : 'Being made'),
    waitingWorlds.map((one) => h('div.line', h('span', one.name),
      server.state === 'stopped' && h('button.small', { onclick: (event) => act(event, () => call('dropWaitingWorld', one.id)) }, 'Leave out'))));
}

function removedWorldsPanel() {
  const { worlds, server } = app.state;
  const removed = worlds?.list.filter((one) => one.removed) || [];
  if (!removed.length || server.state !== 'running') return null;
  return h('div.panel.lines', h('h2', 'Closed worlds'),
    removed.map((one) => h('div.line', h('span', one.name), h('button.small', { onclick: (event) => worldTask(event, 'restore', one.id) }, 'Open again'))));
}
