'use strict';

/* Who may join, who is an operator, who is banned. */

/** The face from a skin: the head, with the hat layer on top. A letter until, or unless, there is one. */
function playerHead(name) {
  const heads = (app.heads ||= {});
  if (!(name in heads)) {
    heads[name] = null;
    call('head', name).then((url) => {
      if (!url) return;
      const image = new Image();
      image.onload = () => { heads[name] = image; render(); };
      image.src = url;
    }).catch(() => {});
  }
  if (!heads[name]) return h('span.head-icon', { 'aria-hidden': 'true' }, name.replace(/^\./, '')[0].toUpperCase());
  const canvas = h('canvas.head-icon', { width: 8, height: 8, 'aria-hidden': 'true' });
  const paint = canvas.getContext('2d');
  paint.drawImage(heads[name], 8, 8, 8, 8, 0, 0, 8, 8);
  paint.drawImage(heads[name], 40, 8, 8, 8, 0, 0, 8, 8);
  return canvas;
}

/** The face of the name being typed, once the typing pauses, so that a wrong spelling shows. */
function typedHead() {
  const seen = app.values.friendSeen;
  return seen && seen === app.values.friend?.trim() && playerHead(seen);
}

function friendTyped(value) {
  app.values.friend = value;
  clearTimeout(app.typingTimer);
  app.typingTimer = setTimeout(() => {
    const name = value.trim();
    app.values.friendSeen = /^\w{3,16}$/.test(name) ? name : '';
    if (app.page === 'players') render();
  }, 700);
}

/** The code stays here until it is closed: it is shown only once. */
function showCode(name, code) {
  const dialog = $('dialog');
  return new Promise((resolve) => {
    dialog.replaceChildren(h('h2', `Code for ${name}`),
      h('p', copyable(code)),
      h('p', `Send it only to ${name}. When they join, they type it in the chat instead of a password and choose a new one. It works once, for an hour.`),
      h('div.row.end', h('button.primary', { onclick: () => dialog.close() }, 'Done')));
    dialog.onclose = () => resolve();
    dialog.showModal();
  });
}

/** Harmless pranks on whoever is playing, sent as console commands. */
function trollPanel() {
  const { server, features } = app.state;
  const module = features?.find((one) => one.id === 'troll');
  if (!module) return null;
  if (module.status !== 'on') {
    return h('div.panel', h('div.line', h('h2', 'Troll your friends', tip('30 harmless pranks: a creeper full of confetti, anvils, a rainbow sheep and more.')),
      h('button', { id: 'troll-on', onclick: () => changeFeature('troll.enabled', true) }, 'Switch on')));
  }
  const names = server.players.map((player) => player.name);
  const { trollWho } = app.values;
  const target = names.includes(trollWho) || (trollWho === 'everyone' && names.length > 1) ? trollWho : names[0];
  const who = (name) => h(`button.small${name === target ? '.primary' : ''}`, { 'aria-pressed': String(name === target), onclick: () => { app.values.trollWho = name; render(); } }, name === 'everyone' ? 'Everyone' : raw(name));
  const prank = (word, label) => h('button.small', { id: `troll-${word}`, onclick: (event) => act(event, () => call('command', `troll ${target} ${word}`)) }, label);
  return h('div.panel', h('h2', 'Troll your friends', tip('Only you can, and whoever you allow: /troll allow and their name in the game. Nothing gets hurt, broken or lost.')),
    !target ? h('p.help', 'Nobody is playing right now.') : [
      h('div.row', names.map(who), names.length > 1 && who('everyone')),
      PRANKS.map(([mood, pranks]) => h('div.pranks', h('strong', mood), h('div.row', pranks.map(([word, label]) => prank(word, label))))),
      h('div.row', h('button.small.primary', { id: 'troll-random', onclick: (event) => act(event, () => call('command', `troll ${target} random`)) }, 'Surprise me'),
        h('button.small', { id: 'troll-stop', onclick: (event) => act(event, () => call('command', 'troll stop')) }, 'Stop all'))]);
}

/** Kits and hotbars that players made in the game, to take along to another server. */
function savedKitsPanel(names) {
  if (!names.length) return null;
  const name = names.includes(app.values.kitsOf) ? app.values.kitsOf : names[0];
  const off = app.state.server.state !== 'running';
  return h('div.panel', { id: 'saved-kits' }, h('div.line',
    h('h2', 'Kits a player made', tip('Their own kits, hotbars and settings from the game (/kiteditor). Save them here and bring them in on another server.')),
    h('div.row',
      select({ id: 'kits-of', value: name, options: names.map((one) => [one, one]), onchange: (e) => { app.values.kitsOf = e.target.value; render(); } }),
      h('button.small', { id: 'kits-save', disabled: off, onclick: (event) => act(event, async () => { const file = await call('savePlayerData', name); if (file) notice('ok', `Saved to ${file}`); }) }, 'Save as a file'),
      h('button.small', { id: 'kits-bring', disabled: off, onclick: (event) => act(event, async () => { if (await call('bringPlayerData', name)) notice('ok', 'They are in. The player sees them in /kiteditor.'); }) }, 'Bring in a file'))),
    off && h('p.help', 'Start the server first.'));
}

function playersPage() {
  const { server, whitelist, operators, banned, everyone, settings } = app.state;
  const { loader } = app.state;
  const closed = settings['white-list'] === 'true';
  const has = (list, name) => list.some((one) => one.toLowerCase() === name.toLowerCase());
  const run = async (event, action, name) => {
    const answer = await act(event, () => call('player', action, name));
    if (answer && server.state !== 'running') notice('ok', answer);
    if (!answer) render(); // puts a switch back that could not be changed
    return answer;
  };
  const button = (action, name, text, question) => h('button.small', {
    onclick: async (event) => {
      const target = event.currentTarget;
      if (question && !(await confirmFirst({ title: question, text: action === 'ban' ? 'They can not join again until you unban them.' : 'Operators can use every command, also those that stop the server.', yes: text, danger: action === 'ban' }))) return;
      run({ currentTarget: target }, action, name);
    },
  }, text);
  const passwords = settings['online-mode'] === 'false' && passwordLoginOn();
  const giveCode = async (event, name) => {
    const code = await act(event, () => call('passwordCode', name));
    if (code) await showCode(name, code);
  };
  const online = new Set(server.players.map((player) => player.name.toLowerCase()));
  const row = (name) => {
    const operator = has(operators, name);
    const out = has(banned, name);
    const on = online.has(name.toLowerCase());
    // Operators get in without being on the list, and banned players never do.
    const may = !out && (operator || has(whitelist, name));
    return h('li',
      h('div.who', playerHead(name), h('div', h('strong', name),
        h('p.help', [on && 'playing now', operator && 'operator', out && 'banned'].filter(Boolean).join(' · ') || 'not playing'))),
      h('div.row',
        h('label.may', h('span.help', 'May join'), toggle({
          id: `may-${name}`, checked: may, disabled: operator || out, label: `${name} may join`,
          onchange: (event) => run(null, event.target.checked ? 'allow' : 'disallow', name),
        })),
        operator ? button('deop', name, 'Remove operator') : !out && button('op', name, 'Make operator', `Make ${name} an operator?`),
        passwords && !out && h('button.small', { disabled: server.state !== 'running', onclick: (event) => giveCode(event, name) }, 'Password code'),
        on && button('kick', name, 'Kick'),
        out ? button('pardon', name, 'Unban') : button('ban', name, 'Ban', `Ban ${name}?`)));
  };
  const add = (event) => {
    event.preventDefault();
    const input = $('friend');
    act(null, async () => {
      const answer = await call('player', 'allow', input.value.trim());
      app.values.friend = app.values.friendSeen = '';
      $('friend').value = '';
      notice('ok', server.state === 'running' ? 'Added.' : answer);
    });
  };
  const ordered = [...everyone].sort((a, b) => online.has(b.toLowerCase()) - online.has(a.toLowerCase()));
  return h('section', head('Players', !app.phone && !loader && server.state === 'running' && server.players.length > 0 && h('button', { id: 'open-shout', onclick: () => { go('sounds'); $('live')?.scrollIntoView({ block: 'center' }); } }, 'Say something to them')),
    !app.phone && app.state.requests.length > 0 && requestsPanel(),
    h('div.panel', h('div.line', h('div', h('h2', 'Only people I allow can join', tip('Operators can always join.')), !closed && h('p.help.bad', 'Anyone who knows the address can join now.')),
      toggle({ id: 'whitelist-on', checked: closed, label: 'Only allowed people can join',
        onchange: (event) => act(null, () => call('saveSettings', { 'white-list': event.target.checked })) })),
    h('form.row', { onsubmit: add }, typedHead(), h('input', { id: 'friend', placeholder: "A friend's Minecraft name", maxLength: 17, value: app.values.friend || '', oninput: (e) => friendTyped(e.target.value) }), h('button', 'Add'))),
    passwords && h('p.hint', 'Operators need a password code for their first login. So does anyone who forgot their password.', server.state !== 'running' && ' Start the server to make one.'),
    h('div.panel', ordered.length ? h('ul.people', ordered.map(row)) : h('p.help', 'Nobody yet.')),
    trollPanel(),
    !app.phone && !loader && savedKitsPanel(ordered),
    !app.phone && !loader && !app.state.requests.length && requestsPanel());
}
