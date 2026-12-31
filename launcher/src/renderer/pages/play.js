'use strict';

/* For whoever only plays: the servers of friends and who is on them, and the user's own singleplayer worlds. */

function openPlay() {
  lookAtPlays();
  readOwnGame();
}

async function lookAtPlays() {
  if (!app.state.plays.length || app.lookingAtPlays) return;
  app.lookingAtPlays = true;
  await call('lookAtPlays').catch(() => {}); // the state that follows shows it
  app.lookingAtPlays = false;
}

async function readOwnGame() {
  app.values.ownGame = await act(null, () => call('ownGame'));
  if (['play', 'bring'].includes(app.page)) render();
}

function playPage() {
  const { plays, open } = app.state;
  const add = (event) => {
    event.preventDefault();
    act({ currentTarget: $('play-add') }, async () => {
      await call('addPlay', app.values.playAddress || '');
      app.values.playAddress = '';
      app.values.playCode = null;
      app.state = await call('state');
      render();
    });
  };
  return h('section', head('Play', !open && h('button', { id: 'back', onclick: () => go(app.state.servers.length ? 'servers' : 'add') }, 'Back')),
    h('form.panel.form', { onsubmit: add }, h('h2', 'Servers I play on'),
      !plays.length && h('p.help', 'Add the servers you join. You see who is on before you start Minecraft, and you can hear when somebody comes on.'),
      h('div.row', h('input', { id: 'play-address', type: 'text', placeholder: 'play.example.com', 'aria-label': 'Address of the server', autocomplete: 'off', spellcheck: false, maxLength: 200, value: app.values.playAddress || '', oninput: (e) => { app.values.playAddress = e.target.value; } }),
        h('button.primary', { id: 'play-add' }, 'Add'))),
    // Where somebody is on comes first.
    [...plays].sort((a, b) => (b.now?.players || 0) - (a.now?.players || 0)).map(playCard),
    modFilePanel(),
    plays.length > 0 && onPhonePanel(),
    ownWorldsPanel());
}

function playCard(one) {
  const { now } = one;
  const on = now && !now.off;
  const said = !now ? h('span.help', 'Looking…') : now.off ? h('span.help', 'Off, or it does not answer')
    : h('span', { className: now.players ? 'now' : 'help' }, now.players === null ? 'On' : now.players ? `${now.players} of ${now.most ?? '?'} playing` : 'On, nobody is playing');
  return h('div.play-card', { id: `play-${one.id}`, className: on ? 'play-card on' : 'play-card' },
    now?.picture ? h('img', { src: now.picture, alt: '' }) : h('span.no-picture', glyph('worlds')),
    h('div.about', h('strong', raw(one.name)), said,
      on && now.who.length > 0 && h('span', raw(now.who.join(', '))),
      h('span.help', raw([one.address, on && now.version, on && `${now.ms} ms`].filter(Boolean).join(' · ')))),
    modsOf(one),
    h('label.tell', toggle({ id: `tell-${one.id}`, checked: one.tell, label: 'Tell me when somebody comes on', onchange: (e) => act(null, () => call('tellPlay', one.id, e.target.checked)) }),
      'Tell me when somebody comes on'),
    h('div.row',
      h('button.primary.small', { id: `to-game-${one.id}`, title: 'It is then in the list under Multiplayer, so you do not have to type the address.', onclick: (event) => act(event, async () => {
        notice('ok', await call('playToGame', one.id) ? 'It is in Minecraft now, under Multiplayer. If that page is open, leave it and open it again.' : 'It is already in Minecraft, under Multiplayer.');
      }) }, 'Put it into Minecraft'),
      h('button.small', { id: `address-${one.id}`, onclick: (event) => act(event, async () => { await call('copy', one.address); notice('ok', 'The address is copied.'); }) }, 'Copy the address'),
      h('button.small', { id: `ask-${one.id}`, title: 'The link opens on any phone or computer and shows who is on and how to join.', onclick: (event) => act(event, async () => { await call('copyPlay', one.id); notice('ok', 'The link is copied. Send it to a friend.'); }) }, 'Invite a friend'),
      h('button.small', { id: `drop-${one.id}`, onclick: (event) => act(event, () => call('removePlay', one.id)) }, 'Remove')));
}

const MODS_TRUST = {
  title: 'Get the mods of this server?',
  text: 'They come from modrinth.com and run on your computer. Only do this for servers of people you trust. When the owner changes the mods, you get the change by yourself. Close Minecraft and its launcher first.',
  yes: 'Get the mods',
};

/** What to say after the mods came. */
function modsCame(done) {
  if (!done) return;
  if (done.missing.length || done.left) {
    notice('warn', `Some mods are not on Modrinth${done.missing.length ? `: ${done.missing.join(', ')}` : ''}. Ask the owner to send you the mods as a file, and open it on this page.`);
  } else notice('ok', 'Done. Open the Minecraft launcher and choose the entry that ends in (Cubora), next to the Play button.');
}

const getMods = (one, ask) => async (event) => {
  const button = { currentTarget: event.currentTarget };
  if (!ask || await confirmFirst(MODS_TRUST)) modsCame(await act(button, () => call('getMods', one.id)));
};

/** For a server with mods: the same ones in the user's own Minecraft. */
function modsOf(one) {
  const { games, gettingMods } = app.state;
  const game = games.find((each) => each.id === one.id);
  const mods = one.now?.mods;
  if (!mods && !game) return null;
  const old = game && mods && mods.stamp !== game.stamp;
  return h('div.line.wide', { id: `mods-${one.id}` },
    game ? h('p', h('span', old ? 'The owner changed the mods.' : 'You have the mods. In the Minecraft launcher choose '), !old && h('b', raw(`${game.name} (Cubora)`)))
      : h('p', `This server has mods: ${LOADER_NAMES[mods.loader]} for Minecraft ${mods.minecraft}. You need the same ones to join.`),
    h('div.row',
      mods && (!game || old) && h('button.primary', { id: `get-mods-${one.id}`, disabled: gettingMods, onclick: getMods(one, !game) }, game ? 'Update the mods' : 'Get the mods'),
      game && dropGameButton(game)));
}

const LOADER_NAMES = { fabric: 'Fabric', neoforge: 'NeoForge', forge: 'Forge' };

function dropGameButton(game) {
  return h('button.small', { id: `drop-game-${game.id}`, disabled: app.state.gettingMods, onclick: async (event) => {
    const button = { currentTarget: event.currentTarget };
    if (await confirmFirst({ title: `Remove the mods of ${game.name}?`, text: 'Its game folder is deleted, with singleplayer worlds and screenshots made in it. The Minecraft you had before stays as it is.', yes: 'Remove', danger: true })) act(button, () => call('removeGame', game.id));
  } }, 'Remove the mods');
}

/** Mods that came as a file, for when a server can not tell them by itself. */
function modFilePanel() {
  const { games, plays, gettingMods } = app.state;
  const loose = games.filter((game) => !plays.some((one) => one.id === game.id));
  return h('div.panel.lines', { id: 'mod-files' },
    h('div.line', h('div', h('strong', 'A friend sent you mods as a file?'), h('p.help', 'A file that ends in .mrpack. The mods get a place of their own in your Minecraft launcher.')),
      h('button', { id: 'open-mods', disabled: gettingMods, onclick: async (event) => {
        const button = { currentTarget: event.currentTarget };
        if (await confirmFirst({ ...MODS_TRUST, title: 'Open a file with mods?', text: 'The mods in it run on your computer. Only open files from people you trust. Close Minecraft and its launcher first.', yes: 'Choose the file' })) modsCame(await act(button, () => call('getModsFrom')));
      } }, 'Open the file')),
    gettingMods && h('div.row', h('button', { id: 'stop-mods', onclick: () => call('cancel') }, 'Cancel')),
    loose.map((game) => h('div.line', h('div', h('strong', raw(`${game.name} (Cubora)`)), h('p.help', `${game.loader} for Minecraft ${game.minecraft}, ${game.mods} mods`)), dropGameButton(game))));
}

/** The same list on the phone. */
function onPhonePanel() {
  const { playCode } = app.values;
  return h('div.panel', { id: 'plays-phone' },
    h('div.line', h('div', h('strong', 'The same list on your phone'), h('p.help', 'See who is on from anywhere. This computer does not have to be on.')),
      h('button', { id: 'plays-code', onclick: (event) => act(event, async () => { app.values.playCode = playCode ? null : await call('playsForPhone'); render(); }) }, playCode ? 'Hide the code' : 'Show the code')),
    playCode && h('div.phone-list', h('img', { src: playCode, alt: 'Code for your phone' }), h('p.help', 'Scan it with the camera of your phone. In the Cubora app you can also add servers by their address.')));
}

/** On the Play page, and where a server is brought in (`only` that way of using a world). */
function ownWorldsPanel(only = false) {
  const { ownGame } = app.values;
  if (!ownGame) return null;
  const other = h('button.link', { id: 'game-folder', onclick: (event) => act(event, async () => { if (await call('chooseGameFolder')) readOwnGame(); }) }, 'My Minecraft is in another folder');
  if (!ownGame.worlds) {
    return h('div.panel', { id: 'own-worlds' }, h('h2', 'My singleplayer worlds'), h('p.help', 'There is no Minecraft: Java Edition in the usual place on this computer.'), other);
  }
  const all = app.values.allWorlds ? ownGame.worlds : ownGame.worlds.slice(0, 6);
  const save = (one) => (event) => act(event, async () => {
    const { name, size: bytes } = await call('backUpOwn', one.id);
    notice('ok', `Saved as ${name} (${size(bytes)}).`);
  });
  return h('div.panel.lines', { id: 'own-worlds' }, h('h2', 'My singleplayer worlds'),
    h('p.help', only ? 'It is copied to the server, and the one in singleplayer stays. Leave the world in Minecraft first.' : 'Save a copy before you try something risky, or go on in a world together with friends. Leave the world in Minecraft first.'),
    !all.length && h('p', 'There are no worlds yet.'),
    all.map((one, i) => h('div.line', h('div', h('strong', raw(one.name)), h('p.help', raw([one.played && when(one.played), one.version].filter(Boolean).join(' · ')))),
      h('div.row', !only && h('button.small', { id: `own-save-${i}`, onclick: save(one) }, 'Save a copy'),
        h(only ? 'button.primary.small' : 'button.small', { id: `own-friends-${i}`, onclick: (event) => act(event, async () => startWithWorld(await call('ownWorldForServer', one.id))) }, 'Play it with friends')))),
    h('div.row', ownGame.worlds.length > all.length && h('button.link', { id: 'own-all', onclick: () => { app.values.allWorlds = true; render(); } }, `Show all ${ownGame.worlds.length}`),
      !only && h('button.link', { id: 'own-copies', onclick: (event) => act(event, () => call('openOwnBackups')) }, 'Open my copies'),
      !only && h('button.link', { id: 'own-back', disabled: app.state.receiving, onclick: (event) => act(event, async () => {
        const name = await call('bringBackOwn');
        if (!name) return;
        notice('ok', `The copy is in Minecraft now, in the folder ${name}. The world you had is still there too.`);
        readOwnGame();
      }) }, 'Bring a copy back'),
      other));
}

/** For the owner of a server: one link instead of an address, a version and instructions. */
function copyLinkButton() {
  return h('button.small', { id: 'friends-link', title: 'The link opens on any phone or computer and shows who is on and how to join.', onclick: (event) => act(event, async () => { await call('copyFriendsLink'); notice('ok', 'The link is copied. Send it to your friends.'); }) }, 'Copy a link for friends');
}
