'use strict';

/* What goes wrong: the lag finder, frequent problems, searching the logs, and the report for someone who helps. */

const readProblems = () => act(null, async () => {
  const id = app.state.open;
  const [problems, list] = await Promise.all([call('logProblems'), call('listLogs')]);
  if (app.state.open !== id) return;
  Object.assign(app.values, { problems, logList: list });
  if (app.page === 'logs') render();
});

/** Copies the report and says where to go with it. */
async function helpMe(event) {
  const text = await act(event, () => call('copyReport'));
  if (text === undefined) return;
  const dialog = $('dialog');
  dialog.replaceChildren(h('h2', 'The report is copied'),
    h('p', 'Paste it on our Discord or on GitHub, or into an AI and ask what is wrong. Passwords, addresses and chat are left out. Player names are not, so read it first.'),
    h('div.log.preview', { tabIndex: 0 }, raw(text)),
    h('div.row.end', h('button', { onclick: () => act(null, () => call('saveReport')) }, 'Save as a file'), link('problems', 'Open GitHub'), link('community', 'Open Discord'),
      h('button.primary', { onclick: () => dialog.close() }, 'Done')));
  dialog.classList.add('wide');
  dialog.onclose = () => dialog.classList.remove('wide');
  dialog.showModal();
}

const LAG_STATES = { good: 'The server keeps up', hiccups: 'The server has hiccups', slow: 'The server is too slow' };
const LAG_PARTS = {
  players: 'Players', creatures: 'Creatures and items', machines: 'Hoppers, furnaces and other working blocks', blocks: 'Redstone, water and growing plants',
  chunks: 'Loading and making land', spawning: 'Creatures appearing', commands: 'Commands', other: 'The rest of Minecraft',
};

function lagPanel() {
  const { lag, measuring } = app.values;
  const on = app.state.server.state === 'running';
  const measure = async () => {
    app.values.measuring = true;
    render();
    const id = app.state.open;
    const found = await act(null, () => call('findLag'));
    if (app.state.open !== id) return;
    app.values.measuring = false;
    if (found) app.values.lag = found;
    render();
  };
  const bars = lag && [...lag.plugins.map((one) => [raw(one.name), 'plugin', one]), ...lag.parts.map((one) => [LAG_PARTS[one.name] || one.name, '', one])].sort((a, b) => b[2].ms - a[2].ms).slice(0, 8);
  return h('div.panel', { id: 'lag' }, h('div.line', h('div', h('h2', 'Why does it lag?', tip('Watches the server for ten seconds and shows what its time goes to. Press it while it lags.')),
    !on && h('p.help', 'Start the server first.')),
  h('button.primary', { id: 'find-lag', disabled: !on || Boolean(measuring), onclick: measure }, measuring ? 'Measuring for 10 seconds…' : 'Find the lag')),
  lag && [
    h('p', h(`strong.lag-${lag.state}`, LAG_STATES[lag.state]), h('span.help', ` · ${lag.tps} of 20 ticks a second · ${lag.average} of 50 ms per tick, ${lag.worst} at worst · ${when(lag.at)}`)),
    lag.tips.map((one) => h('div.line.tip-line', h('div', h('strong', one.title), h('p.help', one.text)), one.page && h('button.small', { onclick: () => go(one.page) }, one.action))),
    h('div.bars', bars.map(([name, kind, one]) => [h('span', name, kind && h('span.help', ' plugin')), h('span.bar', h('i', { style: `width:${Math.min(100, Math.max(1, one.share))}%` })), h('span.help', `${one.ms} ms`)])),
    lag.places.length > 0 && h('details.fold', { open: Boolean(app.values.lagPlaces), ontoggle: (event) => { app.values.lagPlaces = event.currentTarget.open; } }, h('summary', 'Crowded places'),
      h('ul.people', lag.places.map((one) => h('li', h('div', h('strong', raw(`${one.world} · x ${one.x}, z ${one.z}`)),
        h('p.help', one.most ? `${one.things} creatures and items, mostly ${one.most.replace(/_/g, ' ')} · ${one.hoppers} hoppers · ${one.machines} other working blocks` : `${one.hoppers} hoppers · ${one.machines} other working blocks`)))))),
  ]);
}

const logDay = (one) => (one.latest ? 'The newest log' : one.name.replace(/\.log(?:\.gz)?$/, ''));

function searchPanel() {
  const { values } = app;
  const wanted = (values.logWanted ||= { text: '', only: 'all', log: '' });
  const search = async (event) => {
    event?.preventDefault?.();
    const id = app.state.open;
    const asked = { ...wanted, log: wanted.log || null };
    const found = await act(null, () => call('searchLogs', asked));
    if (!found || app.state.open !== id) return;
    values.logFound = found;
    values.logPlace = null;
    render();
  };
  const show = (one) => act(null, async () => {
    values.logPlace = { key: `${one.log}:${one.line}`, lines: await call('logAround', one.log, one.line) };
    render();
  });
  const found = values.logFound;
  return h('div.panel', h('h2', 'Search the logs', tip('Everything the server said, also on earlier days. All the words have to be in the line.')),
    h('form.row', { onsubmit: search },
      h('input.grow', { id: 'log-text', type: 'search', placeholder: 'A name, a plugin or a word', value: wanted.text, oninput: (event) => { wanted.text = event.target.value; } }),
      select({ id: 'log-only', value: wanted.only, options: [['all', 'Everything'], ['warn', 'Warnings and errors'], ['error', 'Only errors']], onchange: (event) => { wanted.only = event.target.value; } }),
      select({ id: 'log-file', value: wanted.log, options: [['', 'All days'], ...(values.logList || []).map((one) => [one.name, logDay(one)])], onchange: (event) => { wanted.log = event.target.value; } }),
      h('button', { id: 'log-search', type: 'submit' }, 'Search')),
    found && (found.found.length ? h('div.log', { id: 'log-found', tabIndex: 0 }, found.found.map((one) => {
      const line = logLine(one.text);
      const key = `${one.log}:${one.line}`;
      line.classList.add('found');
      line.title = one.day || '';
      line.onclick = () => show(one);
      return [line, values.logPlace?.key === key && h('div.around', values.logPlace.lines.map(logLine))];
    })) : h('p.help', 'Nothing was found.')),
    found?.found.length > 0 && h('p.help', found.more ? 'Only the newest are shown. Add a word to find less. Click a line to see what was around it.' : 'Click a line to see what was around it.'));
}

function logsPage() {
  const { problems } = app.values;
  return h('section.settings', head('Problems and lag', h('button', { id: 'open-logs', onclick: (event) => act(event, () => call('openFolder', 'logs')) }, 'Open folder'),
    h('button.primary', { id: 'help-me', onclick: helpMe }, 'Report a problem')),
  !app.state.loader && lagPanel(),
  h('div.panel', h('h2', 'What went wrong lately', tip('Warnings and errors of the last five logs. The same ones are counted together.')),
    !problems ? h('p.help', 'Reading…') : problems.length ? h('ul.people', problems.slice(0, app.values.allProblems ? 40 : 5).map((one) => h('li',
      h('div', h(`strong.${one.level}`, one.level === 'error' ? 'Error' : 'Warning'), h('span.help', ` · ${one.count}×`), h('p.log-text', raw(one.text)))))) : h('p.help', 'Nothing. Everything is fine.'),
    problems?.length > 5 && h('button.link', { onclick: () => { app.values.allProblems = !app.values.allProblems; render(); } }, app.values.allProblems ? 'Show less' : 'Show all')),
  searchPanel());
}
