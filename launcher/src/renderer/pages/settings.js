'use strict';

/* Settings of the whole server that Minecraft or the launcher keeps. */

/** Title, then each setting with its label and, where it helps, a sentence behind a question mark. */
const GROUPS = [
  ['General', {
    motd: ['Name of the server', 'Shown in the server list.'],
    'max-players': ['Most players at once'],
    'server-port': ['Port', 'Leave it at 25565 unless another server uses it.'],
  }],
  ['The game', {
    gamemode: ['Game mode for new players'],
    'force-gamemode': ['Put everyone in that mode at each join'],
    difficulty: ['Difficulty'],
    hardcore: ['Hardcore', 'Who dies can only watch from then on. Always the hardest difficulty.'],
    pvp: ['Players can hurt each other'],
    'allow-flight': ['Allow flying', 'Switch on when a plugin or mod lets players fly, so they are not kicked for it.'],
    'spawn-protection': ['Protected blocks around the spawn (0 is off)', 'Only operators can build there.'],
    'generate-structures': ['Villages, temples and other structures', 'Only in land that is made from now on.'],
  }],
  ['Players', {
    'player-idle-timeout': ['Minutes of doing nothing before a kick (0 is never)'],
    'hide-online-players': ['Hide who is on from the server list'],
  }],
  ['Speed', {
    'view-distance': ['View distance in chunks', 'How far players see. Lower it when the server is slow.'],
    'simulation-distance': ['Simulation distance in chunks', 'How far around players animals move and plants grow. Lower it when the server is slow.'],
  }],
];

function resourcePackPanel() {
  const { resourcePack, server, busy } = app.state;
  const url = app.values.pack ?? resourcePack?.url ?? '';
  const restart = () => server.state !== 'stopped' && notice('ok', 'Restart the server to use it.');
  const changed = async (event, ...args) => {
    if (!(await act(event, async () => { await call(...args); return true; }))) return false;
    restart();
    return true;
  };
  return h('div.panel', h('h2', 'Resource pack', tip('Your own look or sounds. Each player’s game downloads it when joining, so paste the direct download link of a zip file on the web, for example from Dropbox.')),
    h('div.row', h('input', { id: 'pack', type: 'text', placeholder: 'https://…/pack.zip', value: url, oninput: (e) => { app.values.pack = e.target.value; } }),
      h('button', { id: 'pack-save', disabled: Boolean(busy), onclick: async (event) => {
        const ok = await changed(event, 'setResourcePack', app.values.pack ?? url, app.values.packRequired ?? resourcePack?.required ?? false);
        if (ok) { delete app.values.pack; render(); }
      } }, resourcePack ? 'Check again' : 'Use this pack'),
      resourcePack && h('button', { id: 'pack-remove', onclick: async (event) => { if (await changed(event, 'removeResourcePack')) { delete app.values.pack; render(); } } }, 'Remove')),
    h('label.line', h('span', 'Required', tip('Who says no to the pack can not join.')),
      toggle({ id: 'pack-required', checked: app.values.packRequired ?? resourcePack?.required ?? false, label: 'Require the resource pack', onchange: async (e) => {
        app.values.packRequired = e.target.checked;
        if (resourcePack && await changed(null, 'requireResourcePack', e.target.checked)) delete app.values.packRequired;
      } })));
}

/** Whether password login is on, or will be at the next start. */
function passwordLoginOn() {
  const waiting = app.state.waitingSettings['login.enabled'];
  const module = app.state.features?.find((one) => one.id === 'login');
  return waiting ? waiting === 'on' : Boolean(module) && isOn(module);
}

/** Minecraft's online mode, and the passwords that take its place when it is off. */
function accountsPanel() {
  const { settings, server } = app.state;
  const checked = settings['online-mode'] !== 'false';
  const passwords = passwordLoginOn();
  const running = server.state !== 'stopped';
  const setPasswords = async (on) => {
    const answer = await act(null, () => call('setPasswordLogin', on));
    if (answer && !answer.ok) notice('warn', answer.text);
    render();
    return Boolean(answer?.ok);
  };
  const setChecked = async (on) => {
    let choice = null;
    if (!on && !withMods()) {
      choice = await askWhich({
        title: 'Switch online mode off?',
        text: 'Minecraft then no longer checks who somebody is. Anyone can join under anyone’s name, also under yours. We recommend password login: everyone chooses a password when they first join, and types it each time after that.',
        choices: [['open', 'Without passwords'], ['passwords', 'Use password login']],
      });
      // Passwords first: if they can't be switched on, the server stays as safe as it was.
      if (!choice || (choice === 'passwords' && !passwords && !(await setPasswords(true)))) { render(); return; }
    }
    if (await act(null, async () => { await call('saveSettings', { 'online-mode': on }); return true; })) {
      notice('ok', running ? 'Saved. Restart the server to use it.' : 'Saved.');
    }
    render();
  };
  return h('div.panel.form', { id: 'accounts' }, h('h2', withMods() ? 'Accounts' : 'Accounts and passwords'),
    h('label.line', h('span', 'Only Microsoft accounts can join (online mode)', tip(MICROSOFT_HELP)),
      toggle({ id: 'online-mode', checked, label: 'Only Microsoft accounts', onchange: (e) => setChecked(e.target.checked) })),
    withMods() && !checked && h('p.hint.warn', 'Anyone can join under your name, and password login does not work with mods. Let in only people you allow.'),
    !withMods() && !checked && !passwords && h('p.hint.warn', 'Anyone can join under anyone’s name, also under an operator’s, and use their things. ',
      h('button.link', { id: 'use-passwords', onclick: () => setPasswords(true) }, 'Switch on password login')),
    !withMods() && h('label.line', h('span', 'Password login', tip('Everyone types their own password when they join. Until then they can do nothing.')),
    toggle({ id: 'password-login', checked: passwords, label: 'Password login', onchange: async (e) => {
      const on = e.target.checked;
      if (!on && !checked && !(await confirmFirst({ title: 'Switch password login off?', text: 'Anyone can then join under anyone’s name. The passwords are kept for when you switch it on again.', yes: 'Switch off', danger: true }))) { render(); return; }
      setPasswords(on);
    } })),
    passwords && [
      h('p', checked ? 'Who forgot theirs needs a code. ' : 'Operators, and who forgot theirs, need a code first. ', h('button.link', { onclick: () => go('players') }, 'Make a code'),
        !checked && tip('Without it, somebody else could take the name of an operator before they choose a password.')),
      h('p.help', 'Use a password that you use nowhere else.', tip('Only a scrambled form is saved, so nobody can simply read them. But whoever else runs this server has that file and could guess short ones, so let only people you trust run it.')),
    ]);
}

function antiCheatPanel() {
  const { antiCheat, server, busy } = app.state;
  const change = async (on) => {
    const done = await act(null, async () => { await call('setAntiCheat', on); return true; });
    if (done) notice('ok', server.state === 'stopped' ? 'Saved.' : 'Saved. Restart the server to use it.');
    render();
  };
  return h('div.panel', h('label.line', h('span.titled', glyph('shield'), h('strong', 'Anti-cheat'), tip(ANTI_CHEAT_HELP), antiCheat.waiting !== null && h('span.tag', 'at the next start')),
    toggle({ id: 'anti-cheat', checked: antiCheat.waiting ?? antiCheat.on, disabled: Boolean(busy), label: 'Anti-cheat', onchange: (e) => change(e.target.checked) })));
}

const SLEEP_WORDS = (minutes) => (minutes === 0 ? 'Never' : minutes === 60 ? 'After an hour' : `After ${minutes} minutes`);
const NO_SLEEP = {
  mods: 'Not on a server with mods.',
  shared: 'Not while friends run this server in turns.',
};

/** Sleeping while nobody plays, and the daily restart. Both are off until somebody wants them. */
function restPanel() {
  const { sleepAfter, sleepChoices, noSleep, restartAt, bedrock, wakeCommand } = app.state;
  const save = (changes) => act(null, () => call('saveSettings', changes)).then(() => render());
  return h('div.panel.lines', { id: 'rest' }, h('h2', 'Rest'),
    h('div.line', h('div', h('span', 'Sleep when nobody plays', tip('The server stops and frees the memory. Friends still see it in their list. Whoever joins wakes it up and waits at “Logging in” until it is on. The Discord bot sleeps too. The launcher has to stay open.')),
      noSleep && h('p.help', NO_SLEEP[noSleep])),
    select({ id: 'sleep-after', value: sleepAfter, options: sleepChoices.map((one) => [one, SLEEP_WORDS(one), Boolean(noSleep) && one > 0]), onchange: (e) => save({ sleepAfter: Number(e.target.value) }) })),
    bedrock.on && !noSleep && h('p', { id: 'sleep-phones', className: sleepAfter ? 'hint warn' : 'hint' },
      h('strong', 'Phone and console players cannot wake a sleeping server by joining.'),
      wakeCommand ? ' They type /wake in your Discord, a Java player joins, or you press Wake it up.'
        : ' To them it looks off until a Java player joins, or you press Wake it up. Connect your Discord bot, and they can type /wake there.'),
    h('div.line', h('span', 'Restart every day', tip('A fresh start keeps a server quick that is on for days. Players are told 5 minutes and 1 minute before, and can join again right after.')),
      h('div.row', restartAt && h('input', { id: 'restart-at', type: 'time', value: restartAt, 'aria-label': 'Time of the restart', onchange: (e) => e.target.value && save({ restartAt: e.target.value }) }),
        toggle({ id: 'restart-daily', checked: Boolean(restartAt), label: 'Restart every day', onchange: (e) => save({ restartAt: e.target.checked ? '05:00' : '' }) }))));
}

function settingsPage() {
  const { id, name, settings, limits, memoryMb, restartAfterCrash, server, root, worlds, busy } = app.state;
  const edits = (app.values.edits ||= {});
  const inARow = (rule) => rule.type === 'choice' && rule.options.length <= 4;
  const control = (key) => {
    const rule = limits[key];
    const value = edits[key] ?? settings[key];
    const change = (e) => { edits[key] = e.target.value; $('save').disabled = false; };
    if (rule.type === 'switch') return toggle({ id: key, checked: value === 'true', label: key, onchange: (e) => { edits[key] = String(e.target.checked); $('save').disabled = false; } });
    if (inARow(rule)) return Object.assign(segment(key, key, value, rule.options.map((one) => [one, one[0].toUpperCase() + one.slice(1)]), (one) => { edits[key] = one; render(); }), { id: key });
    return rule.type === 'choice' ? select({ id: key, value, options: rule.options, onchange: change })
      : h('input', { id: key, type: rule.type === 'number' ? 'number' : 'text', value, min: rule.min, max: rule.type === 'number' ? rule.max : undefined, maxLength: rule.type === 'text' ? rule.max : undefined, oninput: change });
  };
  return h('section', head('Server settings', h('button.primary', {
    id: 'save', disabled: !Object.keys(edits).length,
    onclick: async (event) => {
      const saved = await act(event, async () => { await call('saveSettings', edits); return true; });
      if (!saved) return;
      app.values.edits = {};
      notice('ok', server.state === 'stopped' ? 'Saved.' : 'Saved. Restart the server to use it.');
      render();
    },
  }, 'Save')),
  GROUPS.map(([title, labels]) => h('div.panel.form', h('h2', title),
    Object.entries(labels).filter(([key]) => key in settings && !(worlds && key === 'difficulty'))
      .map(([key, [label, help]]) => (limits[key].type === 'switch' ? h('label.line', h('span', label, help && tip(help)), control(key))
        // A label around several buttons would press the first one.
        : inARow(limits[key]) ? h('div.line', h('span', label, help && tip(help)), control(key))
          : field([label, help && tip(help)], control(key)))),
    title === 'The game' && worlds && h('div.line', h('span', 'Difficulty and rules of each world'), h('button', { onclick: () => go('worlds') }, 'Worlds')),
    title === 'Speed' && memoryField(edits.memoryMb ?? memoryMb, (value) => { edits.memoryMb = value; $('save').disabled = false; }, edits['max-players'] ?? settings['max-players']))),
  accountsPanel(),
  !withMods() && antiCheatPanel(),
  resourcePackPanel(),
  restPanel(),
  h('div.panel.line', h('div', h('strong', 'Start again after a crash'), tip('At most twice in 15 minutes.')),
    toggle({ id: 'crash', checked: restartAfterCrash, label: 'Start again after a crash', onchange: (e) => act(null, () => call('saveSettings', { restartAfterCrash: e.target.checked })) })),
  updatesPanels(),
  !app.phone && h('header.head', h('h2', 'This server on your computer')),
  !app.phone && h('div.panel', h('strong', 'Files'), h('p.path', raw(root)),
    h('div.row', h('button', { onclick: (event) => act(event, () => call('openFolder', 'server')) }, 'Open server folder'),
      h('button', { onclick: (event) => act(event, () => call('openFolder', 'plugins')) }, withMods() ? 'Open mods folder' : 'Open plugins folder'))),
  !app.phone && h('div.panel.line', h('strong', 'Remove this server'),
    h('button', { id: 'forget', disabled: server.state !== 'stopped' || Boolean(busy), title: server.state === 'stopped' ? '' : 'Stop the server first', onclick: (event) => removeServer({ id, name }, event) }, 'Remove…')));
}
