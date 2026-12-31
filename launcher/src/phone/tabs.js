'use strict';

/* The other tabs: the world, the players, and the way to everything else. */

const RULES = {
  alwaysDay: 'Always day', sameWeather: 'Always clear weather', keepInventory: 'Keep inventory', pvp: 'Players can hurt each other',
  noGriefing: 'Mobs do not damage blocks', mobSpawning: 'Animals and monsters appear', fallDamage: 'Falling hurts', healing: 'Health comes back by itself',
  quickRespawn: 'Respawn at once', phantoms: 'Phantoms', advancements: 'Tell everyone about advancements',
};

const offHint = () => h('p.hint', app.state.server.state === 'stopped' ? 'Start the server to change this.' : 'One moment…');

/** A row that leads somewhere. */
function row({ id, picture, name, note, className = '', onclick }) {
  return h('button.entry', { id, className: `entry ${className}`, onclick }, picture, h('span', h('strong', name), note && h('span.help.block', note)), icon('chevron-right'));
}

function worldTab() {
  const { worlds, rules, settings } = app.state;
  if (!running()) return h('section', h('h1', 'World'), offHint());
  const all = worlds?.list.filter((one) => !one.removed) || [];
  const world = all.find((one) => one.id === app.values.world) || all[0];
  const change = async (event, ...request) => {
    const done = await act(event, async () => { await call(...request); return true; });
    if (done) buzz(20);
    else render(); // a switch goes back to what is so
  };
  const sky = (...list) => h('div.sky', list.map(([action, picture, name]) => h('button', { id: `sky-${action}`, onclick: (event) => change(event, 'world', action, world?.id) }, icon(picture), h('span', name))));
  const rule = (id, name, on, ...request) => h('label.line', h('span', name), toggle({ id, checked: on, label: name, onchange: () => change(null, ...request, !on) }));
  const choice = (one) => h('label.line', h('span', one.name), select({ id: `rule-${one.id}`, value: one.value, options: one.options.map((value) => [value, one.labels?.[value] || value[0].toUpperCase() + value.slice(1)]), onchange: (event) => change(null, 'setInWorld', world.id, one.id, event.target.value) }));
  const difficulty = (value, set) => h('div.levels', { role: 'group', 'aria-label': 'Difficulty' }, ['peaceful', 'easy', 'normal', 'hard'].map((one) => h('button', {
    id: `difficulty-${one}`, 'aria-pressed': String(one === value), onclick: (event) => set(event, one),
  }, one[0].toUpperCase() + one.slice(1))));
  const level = world?.rules.find((one) => one.id === 'difficulty');
  return h('section',
    h('h1', 'World'),
    all.length > 1 && h('div.chips', all.map((one) => h('button', { id: `world-${one.id}`, 'aria-pressed': String(one === world), onclick: () => { app.values.world = one.id; render(); } }, raw(one.name)))),
    h('h2', 'Time'), sky(['morning', 'sunrise', 'Morning'], ['noon', 'sun', 'Noon'], ['evening', 'sunset', 'Evening'], ['night', 'moon', 'Night']),
    h('h2', 'Weather'), sky(['clear', 'cloud-sun', 'Clear'], ['rain', 'cloud-rain', 'Rain'], ['thunder', 'cloud-lightning', 'Thunder']),
    (!world || level) && [h('h2', 'Difficulty'),
      world ? difficulty(level.value, (event, one) => change(event, 'setInWorld', world.id, 'difficulty', one))
        : difficulty(settings.difficulty, (event, one) => change(event, 'setDifficulty', one))],
    h('h2', 'Rules'),
    h('div.panel.rules', world ? world.rules.filter((one) => one.type === 'switch').map((one) => rule(`rule-${one.id}`, one.name, one.value === 'on', 'setInWorld', world.id, one.id)).concat(world.rules.filter((one) => one.type === 'choice' && !['difficulty', 'twist'].includes(one.id)).map(choice))
      : Object.entries(RULES).filter(([id]) => id in rules).map(([id, name]) => rule(`rule-${id}`, name, rules[id], 'setRule', id))),
    !helper() && !app.state.loader && row({ id: 'more-worlds', picture: icon('map'), name: 'All worlds', note: 'Add one, start one over, more rules', onclick: () => go('worlds') }));
}

function peopleTab() {
  const { server, operators = [], settings = {} } = app.state;
  const operator = (name) => operators.some((one) => one.toLowerCase() === name.toLowerCase());
  return h('section', h('h1', 'Players'),
    !running() ? offHint() : !server.players.length ? h('p.hint', 'Nobody is on right now.')
      : h('div.group', server.players.map(({ name, since }) => row({ id: `player-${name}`, picture: playerHead(name), name: raw(name), note: `${operator(name) ? 'Operator · ' : ''}${duration(Date.now() - since)}`, onclick: () => playerSheet(name) })),
        server.players.length > 1 && row({ id: 'player-everyone', picture: icon('users'), name: 'Everyone', note: 'Food, effects, pranks for all at once', onclick: () => playerSheet('*') })),
    !helper() && h('label.panel.line', h('span', 'Only people you allow can join'), toggle({ id: 'only-allowed', checked: settings['white-list'] === 'true', label: 'Only people you allow can join',
      onchange: (event) => act(null, () => call('saveSettings', { 'white-list': event.target.checked })).then(() => render()) })),
    !helper() && row({ id: 'all-players', picture: icon('shield'), name: 'Who may join', note: 'Whitelist, operators, bans', onclick: () => go('players') }));
}

/* The page behind a player, and behind everyone together: name is * then. */
function playerSheet(name) {
  const everyone = name === '*';
  const others = app.state.server.players.map((one) => one.name).filter((one) => one !== name);
  const pranks = app.state.features?.find((module) => module.id === 'troll');
  const isOperator = (app.state.operators || []).some((one) => one.toLowerCase() === name.toLowerCase());
  const called = everyone ? 'Everyone' : raw(name);
  const small = (action, picture, text) => h('button', { id: `to-${action}`, onclick: (event) => press(event, 'toPlayer', action, name) }, picture && icon(picture), h('span', text));
  const list = async (action, question) => {
    $('dialog').close();
    if (question && !(await confirmFirst(question))) return;
    if (await act(null, async () => { await call('player', action, name); return true; })) { buzz(20); notice('ok', 'Done.'); }
  };
  // A sheet on top of this one, with a way back.
  const deeper = (title, ...content) => sheet(title, h('button.back', { id: 'sheet-back', onclick: () => playerSheet(name) }, icon('chevron-left'), h('span', called)), ...content);
  const to = (action, title) => deeper(title, h('div.group', others.map((other) => row({ picture: playerHead(other), name: raw(other), onclick: () => { $('dialog').close(); press(null, 'toPlayer', action, name, other); } }))));
  const options = (id) => app.state.deckSteps?.find((one) => one.id === id)?.options || [];
  const choose = (id, title) => deeper(title, h('div.grid', options(id).map(([value, text]) => small(`${id}-${value}`, null, text))));
  const write = () => {
    const input = h('input', { id: 'message-text', maxLength: 60, placeholder: 'Your text', autocomplete: 'off' });
    deeper('Big text on the screen', h('form.stack', { onsubmit: (event) => {
      event.preventDefault();
      if (!input.value.trim()) return;
      press(null, 'toPlayer', 'message', name, input.value.trim());
      $('dialog').close();
    } }, input, h('button.primary.big', 'Send')));
    input.focus();
  };
  const prankSheet = () => deeper('Pranks',
    h('div.grid', small('troll-random', 'sparkles', 'Surprise me'), small('troll-stop', 'x', 'Stop')),
    PRANKS.map(([mood, all]) => [h('h3', mood), h('div.grid.three', all.map(([word, text]) => small(`troll-${word}`, null, text)))]));
  const leads = (id, picture, text, onclick) => h('button', { id, onclick }, icon(picture), h('span', text));
  sheet(called,
    h('div.grid',
      !everyone && others.length > 0 && [leads('to-goto', 'compass', 'Send to…', () => to('goto', 'Send to whom?')), leads('to-bring', 'magnet', 'Bring here…', () => to('bring', 'Bring whom?'))],
      small('heal', 'heart-pulse', 'Heal'), small('food', 'utensils', 'Give food'),
      options('give').length > 0 && [leads('give', 'gift', 'Give…', () => choose('give', 'Give what?')), leads('effect', 'zap', 'Effect…', () => choose('effect', 'Which effect?'))],
      leads('message', 'message-square', 'Big text…', write),
      pranks && isOn(pranks) && leads('pranks', 'sparkles', 'Pranks…', prankSheet)),
    h('h3', 'Game mode'),
    h('div.grid', small('survival', 'pickaxe', 'Survival'), small('creative', 'box', 'Creative'), small('adventure', 'map', 'Adventure'), small('spectator', 'eye', 'Spectator')),
    !everyone && [h('h3', 'Rights'),
      h('div.grid.three',
        !helper() && h('button', { id: 'op', onclick: () => list(isOperator ? 'deop' : 'op', !isOperator && { title: `Make ${name} an operator?`, text: 'Operators can use every command, also those that stop the server.', yes: 'Make operator' }) }, isOperator ? 'Remove operator' : 'Make operator'),
        h('button', { id: 'kick', onclick: () => list('kick') }, 'Kick'),
        !helper() && h('button.danger', { id: 'ban', onclick: () => list('ban', { title: `Ban ${name}?`, text: 'They can not join again until you unban them.', yes: 'Ban', danger: true }) }, 'Ban'))]);
}

const MORE = [
  ['settings', 'settings', 'Server settings', 'Name, players, memory, passwords, updates'],
  ['features', 'puzzle', 'Features', 'Homes, kits, shops and all the rest'],
  ['worlds', 'map', 'Worlds', 'Add, start over, rules of each world'],
  ['kit', 'backpack', 'Starter kit', 'What new players get'],
  ['discord', 'bot', 'Discord', 'Channels, roles, welcome, log'],
  ['plugins', 'plug', 'Plugins', 'Find, add, switch off'],
  ['backups', 'archive', 'Backups', 'Make one, go back to one'],
  ['console', 'terminal', 'Console', 'What the server says, and commands'],
];

function moreTab() {
  const { version, computer, servers } = app.state;
  const open = (id) => {
    // The bot's settings are a part of the Features page.
    if (id === 'discord') app.values.category = 'your-discord';
    else if (id === 'features' && app.values.category === 'your-discord') app.values.category = undefined;
    go(id === 'discord' ? 'features' : id);
  };
  return h('section', h('h1', 'More'),
    helper() ? h('p.hint', `You help with this server. Whoever runs it on ${computer} can give you more rights.`)
      : h('div.group', MORE.filter(([id]) => !(app.state.loader && ['features', 'worlds', 'kit', 'discord'].includes(id))).map(([id, picture, name, note]) => row({ id: `more-${id}`, picture: icon(picture), name: app.state.loader && id === 'plugins' ? 'Mods' : name, note, onclick: () => open(id) }))),
    h('div.group',
      servers.length > 1 && row({ id: 'more-servers', picture: icon('server'), name: 'Another server', onclick: () => go('servers') }),
      phoneLink.leave && row({ id: 'leave', picture: icon('laptop'), name: 'My computers', note: 'Other launchers you can control', onclick: () => phoneLink.leave() }),
      row({ id: 'forget-phone', picture: icon('log-out'), name: 'Forget this launcher', note: 'This phone can not control it any more', onclick: async () => {
        if (!(await confirmFirst({ title: 'Forget the launcher?', text: 'To use this phone again, scan a new code on the computer.', yes: 'Forget', danger: true }))) return;
        phoneLink.forget();
        app.trouble = 'gone';
        render(true);
      } })),
    'vibrate' in navigator && h('label.panel.line', h('span', 'Vibrate', h('span.help.block', 'When you press a button, somebody joins, or the server goes on or off.')),
      toggle({ id: 'vibrate', checked: !phoneLink.quiet(), label: 'Vibrate', onchange: (e) => phoneLink.quiet(!e.target.checked) })),
    !phoneLink.far && h('p.small', 'To have this like an app, choose Add to Home Screen in the menu of your browser.'),
    h('p.small', raw(`Cubora ${version} · ${computer}`)));
}

function serversTab() {
  return h('section', h('h1', 'Which server?'),
    h('div.group', app.state.servers.map((one) => row({ id: `server-${one.id}`, className: stateClass(one), picture: h('i.dot'), name: raw(one.name), note: h('span', stateName(one), raw(` · Minecraft ${one.minecraft}`)), onclick: async () => {
      Object.assign(app, { server: one.id, tag: null, values: {}, heads: {}, lines: [], page: 'deck' });
      await lookAgain();
      render(true);
      readStats();
    } }))),
    phoneLink.leave && row({ id: 'leave', picture: icon('laptop'), name: 'My computers', onclick: () => phoneLink.leave() }),
    !app.state.servers.length && h('p.hint', 'There is no server yet. Set one up in the launcher on the computer.'));
}
