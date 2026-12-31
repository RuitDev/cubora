'use strict';

/* Inviting friends: to play, to help from their phone, and to run the server when this computer is off. */

const PROJECT_PAGE = 'https://github.com/RuitDev/cubora';

/** What a friend may do. "play" is no right at all: whoever has the link can join, and that is it. */
const RIGHTS = {
  play: ['Only play', 'They join and play. They can not switch or change anything.'],
  host: ['Start and stop', 'They can switch the server on and off, and see how it runs. Nothing else.'],
  helper: ['Help', 'Start, stop, kick, change the world and make a backup. No commands, operators, bans, plugins or settings.'],
  all: ['Everything', 'They can also type commands, delete backups and add plugins, and a plugin can do anything on this computer. Only for someone you trust fully.'],
};
const rightsName = (role) => RIGHTS[role]?.[0] || RIGHTS.all[0];

const friendsAddress = () => (['on', 'waiting'].includes(app.state.friends.phase) && app.state.friends.address) || null;

function invitePage() {
  return h('section', head('Invite friends'), playInvitation(), rightsPanel(), awayPanel());
}

/** One link for everybody who only wants to play. */
function playInvitation() {
  const { name, settings, server } = app.state;
  const address = friendsAddress();
  const text = (part) => h('p', part);
  return h('div.panel', { id: 'invite-play' }, h('h2', 'Come and play'),
    !address ? [h('p', 'First your server needs an address. After that you only send a link.'), friendsStatus()] : [
      h('p', 'Send this to your friends, for example on Discord. The link opens on any phone or computer and shows them how to join.'),
      h('div.message', { id: 'invite-text' }, text(raw(`${name}: ${address}`)), h('p.help', 'With the link, how to join, and a request to get Cubora and give it a star.')),
      h('div.row', h('button.primary.big', { id: 'invite-copy', onclick: (event) => act(event, async () => { await call('copyInvitation'); notice('ok', 'The invitation is copied. Paste it to your friends.'); }) }, 'Copy the invitation'),
        copyLinkButton(), copyable(address)),
      server.state === 'stopped' && !server.asleep && h('p.hint', 'The server is off. Start it, or nobody can join.')],
    settings['white-list'] === 'true' ? h('p.hint', 'Only people you allow can join. ', h('button.link', { id: 'invite-allow', onclick: () => go('players') }, 'Allow a friend')) : null);
}

/** Rights that this launcher checks itself. The server stays on this computer. */
function rightsPanel() {
  const info = app.values.phone;
  const role = app.values.inviteRole || 'play';
  const { open } = app.state;
  const friends = (info?.phones || []).filter((one) => one.server === open);
  const invites = (info?.invites || []).filter((one) => one.server === open);
  const change = async (event, ...request) => {
    const now = await act(event, () => call(...request));
    if (now) app.values.phone = now;
    render();
    return now;
  };
  const make = async (event) => {
    const button = { currentTarget: event.currentTarget };
    if (role === 'all' && !(await confirmFirst({ title: 'Let them do everything?', text: RIGHTS.all[1], yes: 'Make the invitation', danger: true }))) return;
    const before = new Set(invites.map((one) => one.id));
    const now = await change(button, 'inviteFriend', open, role);
    const made = now?.invites.find((one) => one.server === open && !before.has(one.id));
    if (made && await act(null, async () => { await call('copy', made.link); return true; })) notice('ok', 'The invitation is copied. Send it only to that friend.');
  };
  const opening = info?.far.on && info.far.state === 'starting';
  return h('div.panel', { id: 'rights' }, h('h2', 'What may a friend do?'),
    h('p.help', 'The server stays on your computer, and the launcher checks every press. So nobody can do more than you allow, and you can change it at any time.'),
    h('div.types', { role: 'radiogroup', 'aria-label': 'What may a friend do?' }, Object.entries(RIGHTS).map(([id, [title, text]]) => h('button.card', {
      type: 'button', id: `right-${id}`, role: 'radio', 'aria-checked': String(id === role), onclick: () => { app.values.inviteRole = id; render(); },
    }, h('strong', title), h('span.help', text)))),
    role === 'play' ? h('p.help', 'For this, the invitation above is all they need.') : [
      h('div.row', h('button.primary', { id: 'right-make', onclick: make }, 'Copy an invitation with this right')),
      opening ? h('p.help', { role: 'status' }, 'Opening the way to this computer. The first time this takes a minute or two.')
        : h('p.help', 'It works for one friend and for a day. They open it on their phone. This computer has to be on, with the launcher open.')],
    invites.length > 0 && [h('h3', 'Not used yet'), invites.map((one) => h('div.line', { className: 'line invitation' },
      h('div', h('strong', rightsName(one.role)), h('p.help', `Until ${when(one.until)}`)),
      h('div.row', h('button.small', { id: `right-copy-${one.id}`, onclick: (event) => act(event, async () => { await call('copy', one.link); notice('ok', 'Copied. Send it to your friend.'); }) }, 'Copy link'),
        h('button.small', { id: `right-show-${one.id}`, onclick: () => showInvitation(one) }, 'Show code'),
        h('button.small', { id: `right-drop-${one.id}`, onclick: (event) => change(event, 'dropPhoneInvite', one.id) }, 'Take back'))))],
    friends.length > 0 && [h('h3', 'Friends with a right'), friends.map((one) => h('div.line', h('div', h('strong', raw(one.name)), h('p.help', `Last used around ${when(one.seen)}.`)), rightsPicker(one, change)))]);
}

/** For somebody who has a right already. Nothing means that they are taken off the list. */
function rightsPicker(one, change) {
  return select({ id: `right-of-${one.id}`, value: one.role, options: [['none', 'Nothing'], ...['host', 'helper', 'all'].map((id) => [id, RIGHTS[id][0]])], onchange: async (event) => {
    const role = event.target.value;
    const ask = role === 'none' ? { title: `Take every right from ${one.name}?`, text: 'They can still play. To help again they need a new invitation.', yes: 'Take it away', danger: true }
      : role === 'all' && { title: `Let ${one.name} do everything?`, text: RIGHTS.all[1], yes: 'Allow everything', danger: true };
    if (ask && !(await confirmFirst(ask))) { render(); return; }
    if (role === 'none') change(null, 'removePhone', one.id);
    else change(null, 'setPhoneRole', one.id, role);
  } });
}

/** People ask whether friends can play while the owner's computer is off. */
function awayPanel() {
  const { shared, loader } = app.state;
  if (loader) return null;
  return h('div.panel.line', { id: 'away' }, h('div.grow', h('h2', 'When your computer is off'),
    shared ? h('p', 'Your friends can run this server on their own computers. The newest world goes along by itself.')
      : h('p', 'Then the server is off too. But friends can take turns: whoever is there runs the same server on their own computer.'),
    h('p.help', 'Whoever runs it has all of its files, so do this only with people you trust completely.')),
  h('button', { id: 'away-share', onclick: () => go('share') }, shared ? 'See who can run it' : 'Let friends run it too'));
}
