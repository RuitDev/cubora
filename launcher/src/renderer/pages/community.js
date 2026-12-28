'use strict';

/* Worlds that players made for everyone: choosing one, and sending one in. */

async function readCommunity() {
  try {
    app.values.community = await call('communityWorlds');
  } catch (error) {
    app.values.community = { problem: error.message };
  }
  if (app.page === 'worlds') render();
}

const typeName = (id) => app.state.worldTypes.find((one) => one.id === id)?.name || id;

/** Below the modes of "Add a world". `onpick` gets the world, ready like one of the user's own. */
function communityPanel(chosen, onpick) {
  const { community } = app.values;
  if (community === undefined) { app.values.community = null; readCommunity(); }
  const get = (one) => (event) => act(event, async () => {
    const world = await call('getCommunityWorld', one.id);
    onpick({ ...world, community: one.id });
  });
  return h('div.panel.lines', { id: 'community' },
    h('div.line', h('div', h('h2', 'Made by players'), h('p.help', 'Worlds that others built and sent in for everyone.')),
      h('button.small', { type: 'button', id: 'send-world', onclick: () => { app.values.addWorld = null; app.values.sendWorld = {}; render(true); } }, 'Send in yours')),
    !community ? h('p.help', { role: 'status' }, 'Looking for them…')
      : community.problem ? h('p.help', community.problem)
        : !community.length ? h('p.help', 'There are none yet. Yours can be the first.')
          : community.map((one) => h('div.line', h('div', h('strong', raw(one.name)), h('p', raw(one.text)),
            h('p.help', h('span', typeName(one.type)), raw(' · '), h('span', `by ${one.by}`), raw(` · Minecraft ${one.minecraft} · ${size(one.size)}`))),
          h('button', { type: 'button', id: `community-${one.id}`, disabled: Boolean(one.off) || app.state.receiving, title: one.off || '', onclick: get(one) }, chosen?.community === one.id ? 'Chosen' : one.off || 'Choose'))));
}

/** Three steps: which world, what it is, and where to send it. */
function sendWorldPage() {
  const sending = app.values.sendWorld;
  const { sendable, server, busy } = app.state;
  const back = () => { app.values.sendWorld = null; render(true); };
  if (sending.done) return sentPage(sending.done, back);
  const told = (sending.told ||= { name: '', by: '', text: '', type: 'parkour' });
  const put = (key) => (event) => { told[key] = event.target.value; };
  const other = sending.from === 'other';
  const from = other ? null : sendable.find((one) => one.id === sending.from) || sendable[0];
  const off = server.state === 'stopped' && !server.asleep;
  const pack = async (event) => {
    event.preventDefault();
    if (other && !sending.world) { notice('warn', 'Choose the world first.'); return; }
    const done = await act({ currentTarget: $('pack-world') }, () => (other ? call('packWorldFrom', sending.world.folder, told) : call('packWorld', from.id, told)));
    if (done) { sending.done = done; render(true); }
  };
  return h('form.form', { onsubmit: pack },
    h('div.panel.form', h('h2', 'Which world?'),
      select({ id: 'send-from', value: other ? 'other' : from?.id, options: [...sendable.map((one) => [one.id, one.name]), ['other', 'Another one on this computer']], onchange: (e) => { sending.from = e.target.value; render(); } }),
      other ? worldPicker(sending.world, (world) => { sending.world = world; render(); })
        : !off && h('div.hint.line', h('span', 'Stop the server first, so that the whole world is saved.'), h('div.row', powerButtons().slice(-1)))),
    h('div.panel.form', h('h2', 'What is it?'),
      field('Name of the world', h('input', { id: 'send-name', type: 'text', required: true, maxLength: 32, value: told.name, oninput: put('name') })),
      h('div.field', h('span.label', 'Kind'), segment('send-type', 'Kind', told.type, app.state.worldTypes.map((one) => [one.id, one.name]), (type) => { told.type = type; render(); })),
      field('In one sentence', h('input', { id: 'send-text', type: 'text', required: true, maxLength: 120, placeholder: 'For example: 30 jumps through a jungle temple', value: told.text, oninput: put('text') })),
      field('Your name', h('input', { id: 'send-by', type: 'text', required: true, maxLength: 32, value: told.by, oninput: put('by') }), 'It is shown beside the world, as a thank you.')),
    h('p.help', 'Only the map goes in: no players, no plugins, no data packs. Only send in what you built yourself or may share. Everyone may then play and change it.'),
    h('div.row.end', h('button', { type: 'button', id: 'send-cancel', onclick: back }, 'Cancel'),
      h('button.primary', { id: 'pack-world', disabled: Boolean(busy) || (!other && !off) }, 'Make the file')));
}

function sentPage(done, back) {
  const theirs = (text) => h('span.theirs.menu', text);
  return [
    h('div.panel', h('h2', 'Your file is ready'), h('p', raw(`${done.name} · ${size(done.size)}`)),
      h('p.help', 'It is in your Downloads, in the folder Cubora. '), h('div.row', h('button', { type: 'button', id: 'show-packed', onclick: (event) => act(event, () => call('showPacked')) }, 'Show it'))),
    h('div.choices',
      h('div.panel', h('h2', 'On our Discord'), h('p.help', 'The easy way.'),
        h('ol.steps', h('li', 'Join the server and open a ticket.'), h('li', done.size <= 10 * 1024 * 1024 ? 'Drag the file into the ticket.' : 'The file is too large for Discord. Put it on Google Drive or MediaFire and paste the link into the ticket.'), h('li', 'We look at it, add it and thank you there.')),
        h('div.row', h('button.primary', { type: 'button', id: 'send-discord', onclick: (event) => act(event, () => call('openLink', 'community')) }, 'Open Discord'))),
      h('div.panel', h('h2', 'On GitHub'), h('p.help', done.small ? 'With a free GitHub account. Your name then stands in the project.' : 'This file is larger than the 25 MB that GitHub takes, so use Discord.'),
        done.small && [h('ol.steps', h('li', 'Open the page and drag the file onto it. If GitHub offers to make a fork, agree.'), h('li', 'Press ', theirs('Propose changes'), ', then ', theirs('Create pull request'), '.')),
          h('div.row', h('button', { type: 'button', id: 'send-github', onclick: (event) => act(event, () => call('openLink', 'sendWorld')) }, 'Open the page'))])),
    h('div.row.end', h('button', { type: 'button', id: 'send-done', onclick: back }, 'Done')),
  ];
}
