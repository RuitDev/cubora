'use strict';

/* The plugins of this server, or its mods: what is installed, adding your own, and finding more on Modrinth. */

const withMods = () => Boolean(app.state.loader);

async function readPlugins() {
  const id = app.state.open;
  const found = await act(null, () => call('plugins'));
  if (!found || app.state.open !== id) return;
  app.values.plugins = found;
  if (app.page === 'plugins') render();
}

async function addPlugins(files) {
  if (!files.length) return;
  const added = await act(null, () => call('addPlugins', files));
  if (added?.length) notice('ok', `Added ${added.join(', ')}.${app.state.server.state === 'running' ? ' Restart the server to load it.' : ''}`);
  await readPlugins();
}

const trusted = () => (withMods() || app.page === 'setup' ? confirmFirst({
  title: 'Add these mods?',
  text: 'A mod can do anything the server can, also with files on this computer. Only add mods you trust.',
  yes: 'Add them',
}) : confirmFirst({
  title: 'Add this plugin?',
  text: 'A plugin can do anything the server can, also with files on this computer. Only add plugins you trust.',
  yes: 'Add it',
}));

async function searchPlugins(event) {
  const text = (app.values.query || '').trim();
  const found = await act(event, () => call('searchPlugins', text));
  if (!found) return;
  app.values.found = found;
  render();
}

/** Where a plugin file can be dropped or chosen; also on the Developer page. */
function pluginDrop() {
  const add = async (files) => {
    if (files?.length && await trusted()) addPlugins(files);
  };
  return h('div.panel.drop', {
    ondragover: (e) => { e.preventDefault(); e.currentTarget.classList.add('over'); },
    ondragleave: (e) => e.currentTarget.classList.remove('over'),
    ondrop: (e) => {
      e.preventDefault();
      e.currentTarget.classList.remove('over');
      add([...e.dataTransfer.files].map((file) => window.cubora.pathOf(file)).filter(Boolean));
    },
  }, h('h2', withMods() ? 'Add your own mods' : 'Add your own plugin'),
    h('div.row', h('button.primary.big', { id: 'plugin-add', disabled: Boolean(app.state.busy), onclick: async (event) => add(await act(event, () => call('choosePlugins', withMods()))) }, withMods() ? 'Choose mod files' : 'Choose a plugin file'), h('span.help', 'or drop a .jar file here')));
}

/** How friends come to the same mods. */
function friendModsPanel() {
  const { friendMods, loader, paper, pack } = app.state;
  const missing = friendMods?.missing || [];
  return h('div.panel', { id: 'friend-mods' }, h('h2', 'Mods for your friends'),
    h('p', `Everyone who plays needs ${loader.name} for Minecraft ${paper.version} and the same mods. `),
    h('ol.steps', h('li', 'Your friend gets this launcher and adds the address of your server on the Play page.'), h('li', 'There they press “Get the mods”. When you change the mods, they get the change by themselves.')),
    !friendMods ? h('p.help', 'This works once the server was started.')
      : friendMods.silent ? h('p.hint.warn', 'The picture of your server (server-icon.png) can not carry the list of mods. Use a normal PNG of 64 x 64, or send the file below.')
        : missing.length > 0 && h('p.hint.warn', { id: 'not-on-modrinth' }, raw(missing.join(', ')), h('span', ' is not on Modrinth, so it does not come by itself. Send your friends the file below.')),
    h('div.row', !app.phone && h('button', { id: 'save-mods', disabled: Boolean(app.state.busy), onclick: (event) => act(event, async () => { if (await call('saveModsFile')) notice('ok', 'Saved. Send it to your friends: they open it on the Play page, or in Modrinth App or Prism Launcher.'); }) }, 'Save them as one file'),
      h('button.link', { id: 'mods-address', onclick: () => go('join') }, 'The address for friends')),
    pack && h('p.help', h('span', 'Modpack: '), raw(`${pack.name} ${pack.number}`)));
}

/** What of Cubora also works without its plugin. */
function smallExtrasPanel() {
  return h('div.panel.lines', h('label.line', h('div', h('strong', 'Small extras in the chat'), h('p.help', 'Players write !home, !sethome, !spawn, !tpa and a name, !tpaccept or !back. Operators set the spawn with !setspawn.')),
    toggle({ id: 'chat-commands', checked: app.state.chatCommands, label: 'Small extras in the chat', onchange: (e) => act(null, () => call('setChatCommands', e.target.checked)) })));
}

function pluginsPage() {
  const { server, busy, loader } = app.state;
  const off = server.state === 'stopped' && !busy;
  const list = app.values.plugins;
  const voice = list?.some((one) => one.on && /^voicechat$/i.test(one.name));
  const change = async (event, ...args) => {
    await act(event, () => call(...args));
    await readPlugins();
  };
  const row = (one) => h('li',
    h('div', h('strong', one.name), one.version && h('span.help', ` ${one.version}`), !one.on && h('span.tag', 'off'),
      one.problems.map((problem) => h('span.problem.block', problem))),
    one.cubora ? h('span.help', 'Part of Cubora') : h('div.row',
      h('button.small', { id: `remove-${one.file}`, disabled: !off, title: off ? '' : 'Stop the server first', onclick: async (event) => {
        const target = event.currentTarget;
        if (await confirmFirst({ title: `Remove ${one.name}?`, text: loader ? 'Its file is deleted. What it added to the world disappears at the next start, so make a backup first.' : 'Its file is deleted. Its settings and data stay in the plugins folder.', yes: 'Remove', danger: true })) change({ currentTarget: target }, 'removePlugin', one.file);
      } }, 'Remove'),
      toggle({ id: `plugin-${one.file}`, checked: one.on, label: one.name, disabled: !off, onchange: (e) => change(null, 'togglePlugin', one.file, e.target.checked) })));
  return h('section', head(loader ? 'Mods' : 'Plugins', !app.phone && h('button', { id: 'plugins-folder', onclick: (event) => act(event, () => call('openFolder', 'plugins')) }, 'Open folder')),
  loader && friendModsPanel(),
  loader && smallExtrasPanel(),
  server.state !== 'stopped' && h('p.hint', loader ? 'Stop the server to remove or switch off a mod. New ones are loaded after a restart.' : 'Stop the server to remove or switch off a plugin. New ones are loaded after a restart.'),
  h('div.panel', h('h2', 'On your server'), !list ? h('p.help', loader ? 'Reading the mods folder…' : 'Reading the plugins folder…') : list.length ? h('ul.people', list.map(row)) : h('p.help', 'Nothing yet.')),
  voice && h('p.hint', 'Simple Voice Chat: everyone who wants to talk also needs its mod in their own Minecraft, and UDP port 24454 has to reach this computer.'),
  !app.phone && pluginDrop(),
  h('div.panel', h('div.line', h('h2', 'Find more on Modrinth', tip(loader ? 'A free library. Only mods for your server are shown, and what they need comes along. What you type is sent to modrinth.com.' : 'A free library. Only plugins for your Minecraft version are shown. What you type is sent to modrinth.com.')), link(loader ? 'modrinthMods' : 'modrinth', 'Open the website')),
    h('form.row', { onsubmit: (e) => { e.preventDefault(); searchPlugins(null); } },
      h('input', { id: 'query', type: 'search', placeholder: 'For example: voice chat', value: app.values.query || '', oninput: (e) => { app.values.query = e.target.value; } }),
      h('button', { id: 'query-go', type: 'submit' }, 'Search')),
    app.values.found && h('ul.people', app.values.found.map((one) => h('li',
      h('div', h('strong', one.name), h('span.help.block', `${one.text} · ${one.downloads.toLocaleString('en-GB')} downloads`)),
      h('button.small', { id: `get-${one.id}`, disabled: Boolean(busy), onclick: async (event) => {
        const target = event.currentTarget;
        if (!(await trusted())) return;
        const added = await act({ currentTarget: target }, () => call('installPlugin', one.id));
        if (added?.length) notice('ok', `Added ${added.join(', ')}.${app.state.server.state === 'running' ? ' Restart the server to load it.' : ''}`);
        readPlugins();
      } }, 'Add')))),
    !app.values.found && h('div.row', h('button', { id: 'query-popular', onclick: (event) => { app.values.query = ''; searchPlugins(event); } }, loader ? 'Show popular mods' : 'Show popular plugins')),
    app.values.found && !app.values.found.length && h('p.help', 'Nothing found for your Minecraft version.')));
}
