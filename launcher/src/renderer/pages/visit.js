'use strict';

/* Servers of other people: what anybody may see of one, asking its owner for access, and the owner's side of that. */

const visitNow = () => (app.values.visit ||= { address: '', name: '' });

/** Looks at a server the way Minecraft's own list does. */
async function lookAtServer(event, address) {
  const visit = visitNow();
  visit.address = address.trim();
  const seen = await act(event, () => call('lookAtServer', visit.address));
  visit.seen = seen || null;
  render();
}

function visitPage() {
  const visit = visitNow();
  return h('section', head('Look at a server', h('button', { id: 'back', onclick: () => go(startPage()) }, 'Back')),
    h('form.panel.form', { onsubmit: (event) => { event.preventDefault(); lookAtServer({ currentTarget: $('visit-look') }, $('visit-address').value); } },
      h('label.field', h('span.label', 'Address of the server'),
        h('div.row', h('input', { id: 'visit-address', type: 'text', placeholder: 'play.example.com', autocomplete: 'off', spellcheck: false, maxLength: 200, value: visit.address, oninput: (e) => { visit.address = e.target.value; } }),
          h('button.primary', { id: 'visit-look' }, 'Look')),
        h('span.help', 'The same address you type in Minecraft to join.'))),
    visit.seen && seenPanel(visit.seen),
    visit.seen && askPanel(visit),
    visitsPanel());
}

function seenPanel(seen) {
  return h('div.panel', { id: 'seen' },
    h('div.line', h('div.seen-name', seen.picture && h('img', { src: seen.picture, alt: '' }), h('div', h('h2', raw(seen.name)), h('p.help', raw(seen.address)))), h('div.row', !app.state.plays.some((one) => one.address === seen.address) && h('button', { id: 'seen-keep', onclick: (event) => act(event, async () => { await call('addPlay', seen.address); notice('ok', 'It is on your Play page now.'); }) }, 'Keep it on my Play page'), copyable(seen.address))),
    h('div.facts',
      h('span.help', 'Players'), h('span', seen.players === null ? 'Not shown' : `${seen.players} of ${seen.most ?? '?'}`),
      seen.who.length > 0 && [h('span.help', 'Playing now'), h('span', raw(seen.who.join(', ')))],
      seen.version && [h('span.help', 'Version'), h('span', raw(seen.version))],
      h('span.help', 'Ping from here'), h('span', `${seen.ms} ms`)),
    h('p.help', 'This is what every player can see. The rest is for whoever runs the server.'));
}

/** Asking gives nothing by itself: the owner decides. */
function askPanel(visit) {
  const known = app.state.visits.find((one) => one.address === visit.seen.address);
  if (known && ['waiting', 'yes'].includes(known.state)) return null; // it stands in the list below
  const ask = (event) => {
    event.preventDefault();
    act({ currentTarget: $('visit-ask') }, () => call('requestAccess', visit.seen.address, $('visit-name').value));
  };
  return h('form.panel.form', { onsubmit: ask },
    h('h2', 'Do you help to run it?'),
    h('p.help', 'The owner sees your request in their launcher and decides what you may do.'),
    h('label.field', h('span.label', 'Your name'),
      h('div.row', h('input', { id: 'visit-name', type: 'text', maxLength: 24, autocomplete: 'off', placeholder: 'So that the owner knows who asks', value: visit.name, oninput: (e) => { visit.name = e.target.value; } }),
        h('button.primary', { id: 'visit-ask' }, 'Request access'))));
}

/** Servers of others this launcher has asked. */
function visitsPanel() {
  const { visits } = app.state;
  if (!visits.length) return null;
  const said = {
    waiting: (one) => ['Waiting for the owner. Tell them these digits, so that they know it is you: ', h('strong', { className: 'digits' }, raw(one.digits))],
    yes: () => ['You have access.'],
    no: () => ['The owner said no.'],
    none: () => ['Nobody answered for a day. You can ask again.'],
  };
  const forget = async (one, event) => {
    const button = { currentTarget: event.currentTarget };
    if (one.state === 'yes' && !(await confirmFirst({ title: `Take ${one.name} off the list?`, text: 'To open it again you have to ask its owner once more.', yes: 'Take it off' }))) return;
    act(button, () => call('forgetVisit', one.id));
  };
  return h('div.panel.lines', { id: 'visits' }, h('h2', 'Servers of others'),
    visits.map((one) => h('div.line', h('div', h('strong', raw(one.name)), h('p.help', raw(one.address)), h('p', said[one.state](one))),
      h('div.row', one.state === 'yes' && h('button.primary', { id: `visit-open-${one.id}`, onclick: (event) => act(event, () => call('openVisit', one.id)) }, 'Open'),
        h('button', { id: `visit-drop-${one.id}`, onclick: (event) => forget(one, event) }, 'Remove')))));
}

/** The owner's side, on the Players page. */
function requestsPanel() {
  const { requests, takesRequests } = app.state;
  const answer = async (event, one, role) => {
    const button = { currentTarget: event.currentTarget };
    if (role === 'all' && !(await confirmFirst({ title: `Let ${one.name} do everything?`, text: 'They can also type commands, delete backups and add plugins, and a plugin can do anything on this computer. Only for someone you trust fully.', yes: 'Allow everything', danger: true }))) return;
    const done = await act(button, async () => { await call('answerRequest', one.key, role); return true; });
    if (done && role) notice('ok', `${one.name} has access now. You can change it on the Invite friends page.`);
  };
  return h('div.panel.lines', { id: 'requests', className: `panel lines ${requests.length ? 'warn' : ''}` },
    requests.length > 0 && [h('h2', 'They ask to help run this server'),
      h('p.help', 'Compare the digits with them first, for example in a call. Different digits mean that it is somebody else.'),
      requests.map((one) => h('div.line', h('div', h('strong', raw(one.name)), h('p.digits', raw(one.digits))),
        one.giving ? h('p.help', { role: 'status' }, 'Opening the way to this computer. The first time this takes a minute or two.')
          : h('div.row', h('button', { id: `no-${one.key}`, onclick: (event) => answer(event, one, null) }, 'Refuse'),
            h('button', { id: `host-${one.key}`, title: RIGHTS.host[1], onclick: (event) => answer(event, one, 'host') }, 'Start and stop'),
            h('button', { id: `all-${one.key}`, onclick: (event) => answer(event, one, 'all') }, 'Everything'),
            h('button.primary', { id: `help-${one.key}`, title: 'Start, stop, players, world and backup. No commands, operators, bans, plugins or settings.', onclick: (event) => answer(event, one, 'helper') }, 'Let them help')))),
      h('p.help', '“Let them help” is start, stop, players, world and backup. To let someone run the server on their own computer, see ', h('button.link', { onclick: () => go('share') }, 'Share'), '.')],
    h('label.line', h('span', 'Others can ask to help run this server', tip('In their launcher they type the address of your server and ask. They get nothing before you say yes.')),
      toggle({ id: 'takes-requests', checked: takesRequests, label: 'Others can ask to help run this server', onchange: (event) => act(null, () => call('setTakesRequests', event.target.checked)) })));
}
