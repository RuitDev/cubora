'use strict';

/*
 * The helper for a first server: the Cubora icon in the corner says what to do on the page that is open. The first time
 * on a step the rest of the window is dimmed until "OK"; afterwards the icon stays, and a press on it says it again.
 */

const GUIDE = {
  add: ['Hi! I will help you set up your server.', 'You want to play with friends on a server that runs on your own computer? Press “Run on my PC”.'],
  kind: ['What kind of server?', 'Normal Minecraft? Press “Vanilla”. Game modes, menus and money? Press “Cubora”. You have your own mods? Press “Mods”.'],
  small: ['Small extras', 'These make playing together easier. Switch off what you do not want, then press “Next”.'],
  loader: ['Your mods', 'Not sure? Look for a modpack and press “Take it”. It brings all its mods. Then press “Next”.'],
  amount: ['One world or several?', 'Not sure? Take “One world”. More can be added later.'],
  shape: ['What do you want to play?', 'Press the picture you like. You can change it later. Then press “Next”.'],
  players: ['The basics of your server', 'Not sure? Leave it as it is. You can change all of this later. Then press “Next”.'],
  customize: ['Extra things', 'Pick what you want to have in the game. “Popular” is a good choice. Then press “Next”.'],
  ask: ['Discord is optional', 'A Discord bot joins your chat with Discord. No Discord? Press “Skip”.'],
  bot: ['Your Discord bot', 'Do the numbered steps on this page, one at a time. “Back” is always there.'],
  finish: ['Almost done!', 'Write your Minecraft name, pick the memory, tick that you agree, then press “Install”.'],
  installing: ['Now it installs', 'This takes a few minutes. You do not have to do anything.'],
  stopped: ['Your server is ready to start', 'Press the big start button and wait until it says it is ready.'],
  join: ['Friends and phones', 'For friends on a computer, press “Get an address” and send them what appears. Do they play on a phone? Press “Get a Bedrock address” too, and follow the numbered steps.'],
  running: ['Your server is on!', 'You join in Minecraft with “localhost”. For friends at their own home, press “Get an address”.'],
};

/** { off: true } once somebody wants no help; `seen` are the steps already said, `open` the one being said. */
function guideState() {
  try {
    return JSON.parse(localStorage.getItem('guide')) || {};
  } catch {
    return {};
  }
}

const saveGuide = (changes) => localStorage.setItem('guide', JSON.stringify({ ...guideState(), ...changes }));

/** Which text fits what is on the screen, or null where there is nothing to help with. */
function guideStep() {
  const { installing, server, open } = app.state;
  if (app.page === 'add') return 'add';
  if (app.page === 'setup') {
    if (installing) return 'installing';
    const step = steps()[draft.step];
    if (step === 'bot') return draft.botView === 'ask' ? 'ask' : 'bot';
    return GUIDE[step] ? step : null;
  }
  if (app.page === 'join' && open) return 'join';
  if (app.page === 'home' && open) return server.state === 'running' ? 'running' : server.state === 'stopped' ? 'stopped' : null;
  return null;
}

function drawGuide() {
  if (!app.state) return;
  let saved = guideState();
  // Whoever had a server before the helper came needs none.
  if (saved.off === undefined) {
    saveGuide({ off: app.state.servers.length > 0 });
    saved = guideState();
  }
  let box = document.getElementById('guide');
  const step = saved.off ? null : guideStep();
  if (!step) {
    box?.remove();
    return;
  }
  if (!box) {
    box = h('div', { id: 'guide' });
    document.body.append(box);
  }
  const seen = saved.seen || [];
  const talking = !seen.includes(step) || saved.open === step;
  // Drawn again only when something changed, so that a button does not vanish under the pointer.
  const now = `${step} ${talking}`;
  if (box.dataset.now === now) return;
  box.dataset.now = now;
  const [title, text] = GUIDE[step];
  const done = () => {
    saveGuide({ seen: [...new Set([...seen, step])], open: null });
    drawGuide();
  };
  box.className = talking && !seen.includes(step) ? 'dim' : '';
  box.replaceChildren(
    ...(talking ? [h('div.guide-bubble', { role: 'dialog', 'aria-label': title },
      h('strong', title), h('p', text),
      h('div.row.end',
        h('button.small', { id: 'guide-off', onclick: () => { saveGuide({ off: true }); drawGuide(); } }, 'No help, thanks'),
        h('button.primary.small', { id: 'guide-ok', onclick: done }, 'OK')))] : []),
    h('button.guide-face', {
      id: 'guide-face', title: 'Help', 'aria-label': 'Help',
      onclick: () => { if (talking) done(); else { saveGuide({ open: step }); drawGuide(); } },
    }, h('img', { src: 'icon.png', alt: '' })));
}
