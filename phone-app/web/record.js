'use strict';

/*
 * The page for a friend who was drawn in the challenge "Be the sounds". The link holds the address of the tunnel and a
 * key that fits this one turn; everything both ways is locked with it. See core/sound-turns.js in the launcher.
 */
(() => {
  const ASK = { look: 0, original: 1, sound: 2, pass: 3 };
  const { secretbox, randomBytes } = window.nacl;
  const page = document.getElementById('page');

  function h(tag, props = {}, ...children) {
    const [name, ...classes] = tag.split('.');
    const element = document.createElement(name);
    element.className = classes.join(' ');
    for (const [key, value] of Object.entries(props)) {
      if (key in element) element[key] = value;
      else element.setAttribute(key, value);
    }
    element.append(...children);
    return element;
  }

  const screen = (title, text, ...more) => page.replaceChildren(h('header', {}, h('img.logo', { src: 'logo.svg', alt: 'Cubora' }), h('h1', {}, title), ...text ? [h('p', {}, text)] : []), ...more);

  const found = /^#([a-z0-9-]+)\.([A-Za-z0-9_-]{43})$/.exec(location.hash);
  const url = found && `https://${found[1]}.trycloudflare.com/record`;
  const key = found && Uint8Array.from(atob(found[2].replace(/-/g, '+').replace(/_/g, '/')), (letter) => letter.charCodeAt(0));

  class Over extends Error {}

  async function ask(what, bytes = new Uint8Array(0)) {
    const plain = new Uint8Array(bytes.length + 1);
    plain[0] = what;
    plain.set(bytes, 1);
    const nonce = randomBytes(secretbox.nonceLength);
    let answer = null;
    // A new address takes a moment to be known everywhere.
    for (let tries = 1; !answer; tries++) {
      try {
        const response = await fetch(url, { method: 'POST', body: new Blob([nonce, secretbox(plain, nonce, key)]), signal: AbortSignal.timeout(30_000) });
        if (response.status === 403) throw new Over();
        if (response.ok) answer = new Uint8Array(await response.arrayBuffer());
      } catch (error) {
        if (error instanceof Over) throw error;
      }
      if (!answer && tries >= 4) throw new Error('The game does not answer. Check your internet and try again.');
      if (!answer) await new Promise((resolve) => { setTimeout(resolve, 1500); });
    }
    const opened = secretbox.open(answer.subarray(secretbox.nonceLength), answer.subarray(0, secretbox.nonceLength), key);
    if (!opened) throw new Error('The answer could not be read. Try again.');
    return opened;
  }

  async function tell(what, bytes) {
    const answer = JSON.parse(new TextDecoder().decode(await ask(what, bytes)));
    if (answer.error) throw new Error(answer.error);
    return answer;
  }

  const over = () => screen('This turn is over', 'Go back to the game. There you get a new link.');

  /** Sixteen bits a sample, the lower byte first. */
  function toBytes(samples) {
    const view = new DataView(new ArrayBuffer(samples.length * 2));
    samples.forEach((value, at) => view.setInt16(at * 2, Math.max(-1, Math.min(1, value)) * 32767, true));
    return new Uint8Array(view.buffer);
  }

  async function start() {
    if (!found) {
      over();
      return;
    }
    screen('One moment', 'Looking for the game.');
    let turn;
    try {
      turn = await tell(ASK.look);
    } catch (error) {
      if (error instanceof Over) over();
      else screen('No connection', error.message, h('button.primary', { onclick: start }, 'Try again'));
      return;
    }
    const until = Date.now() + turn.left;
    const clock = h('p.clock', {}, '');
    let box = null;
    const watch = setInterval(() => {
      const left = Math.ceil((until - Date.now()) / 1000);
      clock.textContent = `${Math.max(0, left)} seconds left.${turn.alone ? '' : ' Everyone is waiting for you.'}`;
      if (left < -3 && !box.busy()) end(over);
    }, 250);
    const end = (then) => {
      clearInterval(watch);
      box.close();
      then();
    };
    const send = async (what, bytes) => {
      try {
        await tell(what, bytes);
      } catch (error) {
        if (!(error instanceof Over)) throw error;
        end(over);
        return;
      }
      end(() => (what === ASK.sound
        ? screen('Sent!', `${turn.sound.name} is you now, for everyone on the server. Go back to the game, you can close this page.`)
        : screen('Skipped', 'Go back to the game, you can close this page.')));
    };
    const memory = 'cubora-microphone';
    box = recording.create({
      h, open: true,
      original: async () => {
        const bytes = await ask(ASK.original);
        return bytes.slice().buffer;
      },
      mic: { get: () => localStorage.getItem(memory) || '', set: (id) => localStorage.setItem(memory, id) },
      use: (samples) => send(ASK.sound, toBytes(samples)),
      skip: () => send(ASK.pass),
    });
    page.replaceChildren(h('header', {}, h('h1', {}, `Your turn, ${turn.player}: ${turn.sound.name}`), h('p', {}, turn.sound.hint), clock), box);
  }

  window.addEventListener('hashchange', () => location.reload()); // the link of the next turn in the same tab
  start();
})();
