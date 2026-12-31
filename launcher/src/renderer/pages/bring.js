'use strict';

/* Getting a server from somewhere else: the user's own, or something a friend shares. */

const backToAdd = () => h('div.row', h('button', { id: 'back', onclick: () => go('add') }, 'Back'));

/** Where servers come from: what to do there first, and what to choose here then. */
const FROM = {
  aternos: { name: 'Aternos', picture: 'worlds', text: 'You get the world, on a new server.', pick: 'file', steps: [
    'Stop your server on aternos.org.',
    'Open Worlds there, choose your world and press Download. You get a .zip file.',
    'Choose that file here. Plugins are not in it: add them later on the Plugins page.',
  ], note: 'If your Aternos server runs Paper or Spigot, the Nether and the End can be worlds of their own there. Download them too, unpack all of them into one folder, and choose that folder.' },
  host: { name: 'Another hosting provider', picture: 'server', text: 'Worlds, plugins, players and settings.', pick: 'file', steps: [
    'Stop the server in the panel of your provider.',
    'Make a backup there and download it. Without backups, open the file manager, mark everything, choose Archive or Compress, and download that file.',
    'Choose the file here.',
  ] },
  computer: { name: 'This computer', picture: 'folder', text: 'A server you started yourself.', pick: 'folder', steps: [
    'Turn the old server off.',
    'Choose its folder, the one with the file server.properties in it. It is copied, and the old one stays as it is.',
  ] },
  single: { name: 'A singleplayer world', picture: 'survival', text: 'Go on in it with friends.' },
};

function bringPage() {
  const { receiving } = app.state;
  const from = FROM[app.values.bringFrom];
  const bring = (action) => async (event) => {
    const found = await act(event, () => call(action));
    if (found?.world) startWithWorld(found.world);
    else if (found) startSetup(found);
  };
  const button = (kind) => h(from.pick === kind ? 'button.primary.big' : 'button.big', { id: `bring-${kind}`, disabled: receiving, onclick: bring(kind === 'file' ? 'chooseServerFile' : 'chooseServer') }, kind === 'file' ? 'Choose the file' : 'Choose the folder');
  return h('section.welcome.bring',
    h('h1', 'Where is your server now?'),
    h('div.choices', { role: 'radiogroup', 'aria-label': 'Where is your server now?' }, Object.entries(FROM).map(([id, one]) => h('button.choice', {
      id: `from-${id}`, role: 'radio', 'aria-checked': String(one === from), disabled: receiving,
      onclick: () => { app.values.bringFrom = id; render(); if (id === 'single') readOwnGame(); },
    }, h('span.big-glyph', glyph(one.picture)), h('strong', one.name), h('span', one.text)))),
    receiving && h('div.row', h('span', 'Unpacking and looking at it…'), h('button', { id: 'cancel', onclick: () => call('cancel') }, 'Cancel')),
    from?.steps && h('div.panel', { id: 'bring-steps' }, h('ol.steps', from.steps.map((one) => h('li', one))),
      from.note && h('p.help', from.note),
      h('div.row', from.pick === 'file' ? [button('file'), button('folder')] : [button('folder'), button('file')]),
      h('p.help', 'A file can be a .zip or .tar.gz. Your friends get a new address afterwards, under How friends join.')),
    from === FROM.single && ownWorldsPanel(true),
    backToAdd());
}

function friendPage() {
  const { google } = app.state;
  const values = app.values;
  const use = (event, work) => act(event, async () => { const setup = await work(); if (setup) startFromSetup(setup); });
  const join = (event, work) => act(event, async () => { const shared = await work(); if (shared) startJoining(shared); });
  const folder = () => h('div.form',
    h('p', 'Your friend shares a folder with you on Google Drive, OneDrive, Dropbox or Syncthing. When the app of that service has it on this computer, choose it here. On Google Drive, first add the folder to My Drive as a shortcut.'),
    h('div.row', h('button', { id: 'join-folder', onclick: (event) => join(event, async () => { const chosen = await call('chooseSharedFolder'); return chosen && call('inspectShared', chosen); }) }, 'Choose the shared folder')));
  const code = () => h('div.row',
    h('input', { id: 'invite-code', type: 'text', placeholder: 'CUBORA-DRIVE-…', value: values.inviteCode || '', oninput: (e) => { values.inviteCode = e.target.value; } }),
    h('button', { id: 'join-code', onclick: (event) => join(event, () => call('joinOnGoogle', values.inviteCode || ' ')) }, 'Join with this code'));
  return h('section', head('Something from a friend', h('button', { id: 'back', onclick: () => go('add') }, 'Back')),
    h('div.panel', h('h2', 'Run a friend’s server on this computer', tip('The same server and the same world, whoever is at the computer. Only one of you runs it at a time.')),
      google.offered ? [
        google.waiting ? googleWaiting() : h('div.row', h('button.primary.big', { id: 'join-google', onclick: (event) => join(event, () => call('joinOnGoogle')) }, 'Join with Google')),
        h('p.help', 'Sign in with the email address your friend invited, and choose the server on the page of Google.'),
        fold('join-code', 'The server is not shown there', h('p.help', 'Enter the code from the invitation email:'), code()),
        fold('join-folder', 'Without Google sign-in', folder()),
      ] : folder()),
    h('div.panel', h('h2', 'Make a server like theirs', tip('The same features, worlds and settings, but new and empty.')),
      h('textarea', { id: 'setup-code', placeholder: 'Paste the code, it starts with CUBORA1-', spellcheck: false, value: values.setupCode || '', oninput: (e) => { values.setupCode = e.target.value; $('use-code').disabled = !e.target.value.trim(); } }),
      h('div.row',
        h('button', { id: 'use-code', disabled: !values.setupCode?.trim(), onclick: (event) => use(event, () => call('readSetup', values.setupCode)) }, 'Use this code'),
        h('button', { id: 'use-file', onclick: (event) => use(event, () => call('chooseSetup')) }, 'Open a setup file'))));
}

/** Choosing a world of one's own, for the setup and for "Add a world". `chosen` is what is chosen now, or null. */
function worldPicker(chosen, onchange) {
  const pick = (id, text, kind) => h('button', {
    type: 'button', id, disabled: app.state.receiving, onclick: (event) => act(event, async () => {
      const world = await call('chooseWorld', kind);
      if (world) onchange(world);
    }),
  }, text);
  if (app.state.receiving) return h('div.row', h('span', 'Unpacking and looking at it…'), h('button', { type: 'button', onclick: () => call('cancel') }, 'Cancel'));
  return h('div.row',
    chosen && h('span.chosen', raw(chosen.name), ' ', `(${[chosen.version && `Minecraft ${chosen.version}`, size(chosen.size)].filter(Boolean).join(', ')})`),
    pick('world-folder', 'Choose a folder', 'folder'), pick('world-zip', 'Choose a zip', 'file'),
    chosen && h('button.link', { type: 'button', id: 'world-none', onclick: () => onchange(null) }, 'Use a new world instead'));
}
