'use strict';

/* Can this computer run a server, or the old one in the cupboard? Our own estimate, and a text for any AI. */

async function readComputer() {
  if (app.values.computer) return;
  try {
    app.values.computer = await call('checkComputer');
    if (app.page === 'computer') render();
  } catch (error) {
    notice('error', error.message);
  }
}

const VERDICTS = { good: ['good', 'Yes'], small: ['slow', 'Yes, for a few'], no: ['bad', 'No'] };

function estimateTile(title, found) {
  const [tone, word] = VERDICTS[found.verdict];
  return h('div.tile', { className: `tile ${tone}` }, h('p.help', title), h('p.figure', word),
    found.verdict !== 'no' && h('p', `Up to about ${found.players} players, with ${gigabytes(found.memoryGb * 1024)} for the server.`),
    found.notes.map((note) => h('p.help', note)));
}

function estimatePanel(found, where) {
  return [
    h('div.tiles.pair', estimateTile('While you play on it too', found.same), estimateTile('Only as a server, you play on another one', found.apart)),
    h('div.panel', h('h2', 'Ask an AI for a second opinion'),
      h('p.help', `Paste this into ChatGPT, Claude or any other AI. It says what is in ${where} and what the server needs. Your name is not in it.`),
      h('div.row', h('button.primary', { id: 'copy-question', onclick: (event) => act(event, async () => { await call('copy', found.question); notice('ok', 'Copied. Paste it into the AI you like.'); }) }, 'Copy the text')),
      fold('question', 'Read it first', h('pre.question', raw(found.question)))),
  ];
}

function computerPage() {
  const other = app.values.computerOther === true;
  const mine = app.values.computer;
  return h('section', head('Can it run a server?', h('button', { id: 'back', onclick: () => go(app.state.open ? 'launcher' : startPage()) }, 'Back')),
    segment('which-computer', 'Which computer?', other ? 'other' : 'this', [['this', 'This computer'], ['other', 'Another one']], (which) => { app.values.computerOther = which === 'other'; render(true); }),
    other ? otherComputer() : !mine ? h('p.help', { role: 'status' }, 'Looking at this computer…') : [
      h('div.panel', h('h2', 'This computer'), h('div.facts', Object.entries(mine.facts).map(([name, value]) => [h('span.help', name), h('span', raw(value))]))),
      estimatePanel(mine, 'this computer')],
    h('p.help', 'A careful estimate from our own measurements. Nothing about the computer is sent anywhere.'));
}

/** For a computer that is not at hand, or too old to put the launcher on first. */
function otherComputer() {
  const known = (app.values.otherKnown ||= { memoryGb: 8, threads: 4, disk: '', text: '' });
  const put = (key) => (event) => { known[key] = event.target.value; app.values.otherFound = null; };
  const look = async (event) => {
    event.preventDefault();
    const found = await act({ currentTarget: $('other-check') }, () => call('checkOtherComputer', known));
    if (!found) return;
    app.values.otherFound = found;
    render();
  };
  return [
    h('form.panel.form', { onsubmit: look }, h('h2', 'What is in it?'),
      field('What you know about it', h('input', { id: 'other-text', type: 'text', maxLength: 600, placeholder: 'For example: Dell OptiPlex 7010, i5-3470, DDR3', value: known.text, oninput: put('text') }), 'The model, the processor, anything. The AI looks up the rest.'),
      h('div.row.wide-fields',
        field('Memory in GB', h('input', { id: 'other-memory', type: 'number', min: 1, max: 1024, value: known.memoryGb, oninput: put('memoryGb') })),
        field(['Processor threads', tip('On Windows: open the Task Manager, then Performance. It says “Logical processors”.')], h('input', { id: 'other-threads', type: 'number', min: 1, max: 256, value: known.threads, oninput: put('threads') })),
        field('Disk', select({ id: 'other-disk', value: known.disk, options: [['', 'I don’t know'], ['SSD', 'SSD'], ['HDD', 'Hard disk']], onchange: put('disk') }))),
      h('div.row', h('button.primary', { id: 'other-check' }, 'Check it'))),
    app.values.otherFound && estimatePanel(app.values.otherFound, 'that computer')];
}
