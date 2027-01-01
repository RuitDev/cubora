'use strict';

/* Who came, left and did what. */

const readEvents = () => act(null, async () => {
  const id = app.state.open;
  const wanted = (app.values.historyWanted ||= { kind: 'all', text: '' });
  const asked = `${wanted.kind} ${wanted.text}`;
  const found = await call('readHistory', { ...wanted });
  if (app.state.open !== id || asked !== `${wanted.kind} ${wanted.text}`) return; // something else is wanted by now
  app.values.events = found;
  if (app.page === 'history') render();
});

const EVENT_WORDS = { join: 'joined', leave: 'left', refused: 'could not join', staff: 'used', command: 'used' };

function historyPage() {
  const { events, historyWanted: wanted = { kind: 'all', text: '' } } = app.values;
  const typed = (value) => {
    wanted.text = value;
    clearTimeout(app.historyTimer);
    app.historyTimer = setTimeout(readEvents, 400);
  };
  let day = null;
  const clock = (at) => new Date(at).toLocaleTimeString(dateLocale(), { hour: '2-digit', minute: '2-digit' });
  const row = (one) => {
    const date = new Date(one.at).toLocaleDateString(dateLocale(), { weekday: 'long', day: 'numeric', month: 'long' });
    const title = date !== day && h('h2.group-name', raw(date));
    day = date;
    const who = one.kind === 'launcher' ? h('strong', one.who ? raw(one.who) : 'This computer') : h('strong', raw(one.who));
    const code = one.kind === 'staff' || one.kind === 'command';
    return [title, h('div.event', h('span.help', raw(clock(one.at))), one.kind === 'launcher' ? h('span.head-icon', { 'aria-hidden': 'true' }, '⚙') : playerHead(one.who),
      h('div', who, ' ', h('span', one.kind === 'launcher' ? one.what : EVENT_WORDS[one.kind]), one.times > 1 && h('span.help', ` · ${one.times}×`), one.stayed > 0 && h('span.help', ` · was here for ${duration(one.stayed)}`),
        one.detail && (code ? h('code', raw(one.detail)) : h('p.help', raw(one.detail)))))];
  };
  return h('section', head('History', h('button', { id: 'history-refresh', onclick: readEvents }, 'Refresh')),
    h('div.row', segment('history', 'What to show', wanted.kind, [['all', 'All'], ['joins', 'Joining'], ['staff', 'Staff and launcher'], ['command', 'Commands']], (kind) => { wanted.kind = kind; render(); readEvents(); }),
      h('input.grow', { id: 'history-text', type: 'search', placeholder: 'A player or a command', value: wanted.text, oninput: (event) => typed(event.target.value) })),
    h('div.panel', !events ? h('p.help', 'Reading…') : events.events.length ? h('div.events', events.events.map(row)) : h('p.help', 'Nothing yet. It fills by itself as people play.'),
      events?.more && h('p.help', 'Only the newest 500 are shown.')),
    h('p.help', 'It goes back as far as the logs of the server do. Passwords and private messages are left out.'));
}
