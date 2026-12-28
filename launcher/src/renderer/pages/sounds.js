'use strict';

/* Recording your own sounds for the game: be a pig, and every pig on the server sounds like you. */

const RECORD_SECONDS = 10;
const MAX_SOUND_FILE = 30 * 1024 * 1024;
/* The shortcuts main.js takes. */
const SHORTCUTS = [['', 'Off'], ['F8', 'F8'], ['F9', 'F9'], ['CommandOrControl+Alt+L', 'Ctrl + Alt + L']];

/* id: the sound to record. box: its recorder. phase and stop belong to what is said live: idle, asking (for the
   microphone), recording, working. */
const studio = { phase: 'idle', id: null, box: null, made: '', stop: null, anywhere: false };
/* Which microphone was picked last. */
const microphone = { get: () => app.values.mic || '', set: (id) => { app.values.mic = id; } };

const allSounds = () => app.state.sounds.list.flatMap((group) => group.sounds);
/* Whose recordings the page shows: '' for what the game itself plays, or a friend's name in small letters. */
const voice = () => app.values.voice || '';
const takesOf = (id) => app.state.sounds.takes.filter((take) => take.sound === id && take.voice === voice());
const offeredSounds = () => allSounds().filter((sound) => !voice() || app.state.sounds.voiced.includes(sound.id));

/** One that nobody has recorded yet, by chance. */
function nextSound() {
  const all = offeredSounds();
  const free = all.filter((sound) => !takesOf(sound.id).length && sound.id !== studio.id);
  return free.length ? free[Math.floor(Math.random() * free.length)].id : all[0].id;
}

function setStudio(changes) {
  Object.assign(studio, changes);
  if (app.page === 'sounds') render();
}

/** Lets a recording of the list be heard. */
async function playTake(file) {
  const samples = await recording.read((await call('readTake', file)).slice().buffer);
  studio.playing?.close();
  const context = new AudioContext();
  const buffer = context.createBuffer(1, samples.length, 44100);
  buffer.copyToChannel(samples, 0);
  const source = context.createBufferSource();
  source.buffer = buffer;
  source.connect(context.destination);
  source.onended = () => { if (studio.playing === context) studio.playing = null; context.close(); };
  studio.playing = context;
  source.start();
}

const MICROPHONE_PROBLEMS = {
  NotAllowedError: 'The launcher may not use the microphone. Allow it for desktop apps in the privacy settings of your computer, then try again.',
  NotFoundError: 'No microphone was found. Plug one in, or use a file instead.',
  NotReadableError: 'The microphone can not be opened. Another program may be using it.',
};

/** A beep, for whoever looks at the game and not at this window. */
function beep(frequency) {
  const context = new AudioContext();
  const tone = context.createOscillator();
  const volume = context.createGain();
  volume.gain.value = 0.15;
  tone.frequency.value = frequency;
  tone.connect(volume).connect(context.destination);
  tone.onended = () => context.close();
  tone.start();
  tone.stop(context.currentTime + 0.15);
}

/**
 * Records and sends it to the players at once. `anywhere` is the shortcut pressed while playing: then the recording
 * goes on although this page does not show.
 */
function shout(anywhere = false) {
  studio.anywhere = anywhere;
  return recordLive();
}

/** The shortcut: once to start, once more to send. */
function liveKeyPressed() {
  if (studio.phase === 'recording') {
    studio.stop();
    return;
  }
  if (studio.phase !== 'idle' || studio.box?.busy() || $('turn').open) return;
  const { server } = app.state;
  if (server.state === 'running' && server.players.length) shout(true);
  else {
    beep(220);
    notice('warn', server.state === 'running' ? 'Nobody is on the server to hear it.' : 'Start the server first.');
  }
}

async function sendLive(bytes) {
  setStudio({ phase: 'working' });
  const text = await act(null, async () => call('sayLive', await recording.read(bytes)));
  setStudio({ phase: 'idle' });
  if (text) notice('ok', text);
  else beep(220);
}

async function recordLive() {
  setStudio({ phase: 'asking' });
  let stream;
  try {
    const audio = { echoCancellation: false, noiseSuppression: true, autoGainControl: true };
    if (app.values.mic) audio.deviceId = { ideal: app.values.mic }; // gone since then: the usual one
    stream = await navigator.mediaDevices.getUserMedia({ audio });
  } catch (error) {
    notice('error', MICROPHONE_PROBLEMS[error.name] || `The microphone does not work: ${error.message}`);
    setStudio({ phase: 'idle' });
    return;
  }
  const recorder = new MediaRecorder(stream);
  const parts = [];
  const meter = new AudioContext();
  const analyser = meter.createAnalyser();
  meter.createMediaStreamSource(stream).connect(analyser);
  const wave = new Float32Array(analyser.fftSize);
  const started = Date.now();
  let wanted = true;
  // Leaving the page ends the recording: the microphone must never stay on unnoticed.
  const watch = setInterval(() => {
    if (app.page !== 'sounds' && !studio.anywhere) wanted = false;
    if (!wanted || Date.now() - started > RECORD_SECONDS * 1000) { recorder.stop(); return; }
    analyser.getFloatTimeDomainData(wave);
    if ($('sound-level')) $('sound-level').value = Math.max(...wave.map(Math.abs));
    if ($('sound-time')) $('sound-time').textContent = t(`${Math.floor((Date.now() - started) / 1000)} of ${RECORD_SECONDS} seconds`);
  }, 80);
  recorder.ondataavailable = (event) => parts.push(event.data);
  recorder.onstop = async () => {
    clearInterval(watch);
    meter.close();
    for (const track of stream.getTracks()) track.stop();
    beep(440);
    if (wanted) sendLive(await new Blob(parts).arrayBuffer());
    else setStudio({ phase: 'idle' });
  };
  recorder.start();
  beep(880);
  setStudio({ phase: 'recording', stop: () => { if (recorder.state === 'recording') recorder.stop(); } });
}

/** Somebody typed /sounds record in the game on this computer's server. */
function recordAsked(id) {
  if (studio.phase !== 'idle') return; // something is being said to the players
  app.values.voice = '';
  if (!studio.box?.busy()) studio.id = allSounds().some((sound) => sound.id === id) ? id : nextSound();
  go('sounds');
  // The game's own sound first, so that whoever records knows what to copy.
  const { server } = app.state;
  if (!studio.box?.busy() && server.state === 'running' && server.players.length > 0) call('playForAll', studio.id).catch(() => {});
}

function useSoundFile(event) {
  const [file] = event.target.files;
  event.target.value = '';
  if (!file) return;
  if (file.size > MAX_SOUND_FILE) notice('error', 'This file is too large. Cut out the part you want first.');
  else file.arrayBuffer().then((bytes) => studio.box.load(bytes));
}

function chooseSound(id) {
  studio.box?.close();
  setStudio({ id, box: null });
}

/** The recorder stays the same one while the page is drawn anew, as long as it is for the same sound. */
function recorderFor(sound) {
  const made = `${sound.id} ${voice()} ${app.language}`;
  if (studio.box && studio.made === made) return studio.box;
  studio.box?.close();
  let busy = false;
  const box = recording.create({
    h, mic: microphone, useText: 'Keep it',
    original: async () => (await call('originalSound', sound.id)).slice().buffer,
    use: async (samples) => {
      notice('ok', await call('keepSound', sound.id, samples, voice()));
      chooseSound(nextSound());
    },
    extra: [
      h('button.big', { id: 'sound-file', onclick: () => $('sound-pick').click() }, 'Use a file'),
      h('button.big', { id: 'sound-next', onclick: () => chooseSound(nextSound()) }, 'Another one'),
    ],
    changed: () => {
      if (!studio.box || studio.box !== box || box.busy() === busy) return;
      busy = box.busy();
      if (app.page === 'sounds') render();
    },
  });
  Object.assign(studio, { box, made });
  return box;
}

function studioPanel(sound) {
  const number = takesOf(sound.id).length;
  return h('div.panel', { id: 'sound-studio' },
    h('h2', sound.name),
    h('p.lead', sound.hint),
    recorderFor(sound),
    h('input', { id: 'sound-pick', type: 'file', accept: 'audio/*,.ogg,.mp3,.wav,.m4a', hidden: true, onchange: useSoundFile }),
    h('p.help', number ? `There ${number === 1 ? 'is one recording' : `are ${number} recordings`} already. The game picks one by chance each time.` : 'Up to 10 seconds. Short sounds work best.'));
}

/** The challenge: at every new sound the game stops, and somebody has to make it. */
function challengePanel() {
  const friends = app.values.soundFriends;
  const word = { on: 'Ready', starting: 'Connecting', off: null }[friends?.state];
  const own = app.state.sounds.takes.filter((take) => !take.voice).length;
  return h('div.panel', { id: 'challenge' },
    h('h2', 'Challenge: Be the sounds', friends?.playing && h('span.chip', 'Playing now')),
    h('p.lead', 'You play with the usual sounds. When a new one comes up, everyone stops, and one of you has to make it. In the game, press Start in the chat.'),
    h('div.line', h('div', h('strong', 'Friends record in their browser'), tip('Whoever is drawn gets a link in the game. The page opens through a tunnel of Cloudflare, only while you play this, and each link works for one recording.'),
      friends?.playing && friends.friends && h('p.help', friends.problem || word)),
    toggle({ id: 'sound-friends', checked: friends?.friends !== false, label: 'Friends record in their browser', onchange: (e) => act(null, () => call('setSoundFriends', e.target.checked)).then((info) => { if (info) app.values.soundFriends = info; render(); }) })),
    h('div.row',
      h('button.primary', { id: 'challenge-world', onclick: () => go('worlds') }, 'Choose a world for it'),
      h('button', { id: 'sounds-clear', disabled: !own, onclick: async (event) => {
        const button = { currentTarget: event.currentTarget };
        if (await confirmFirst({ title: 'Delete all recordings?', text: 'The game then plays its own sounds again, and the challenge starts from the beginning. The voices of friends stay.', yes: 'Delete', danger: true })) act(button, () => call('removeAllTakes'));
      } }, 'Start over')));
}

/** Say something to the players right now. */
function livePanel() {
  const { server } = app.state;
  const heard = server.state === 'running' && server.players.length > 0;
  const { phase } = studio;
  let button;
  if (phase === 'recording') button = h('button.danger.big', { id: 'shout-stop', onclick: () => studio.stop() }, 'Stop and play it');
  else {
    button = h('button.primary.big', { id: 'shout', disabled: !heard || phase !== 'idle' || studio.box?.busy(), onclick: () => shout() },
      phase === 'idle' ? 'Record and play' : phase === 'asking' ? 'Waiting for the microphone' : 'Sending');
  }
  return h('div.panel', { id: 'live' }, h('h2', 'Say something to everyone, now', tip('Up to 10 seconds. The players see a loading screen for a few seconds first. For a sound without waiting, record it above, send it, and use Play in game.')),
    h('div.row', button, phase === 'recording' && h('meter', { id: 'sound-level', min: 0, max: 1, value: 0, 'aria-label': 'Loudness' }),
      phase === 'recording' && h('span.help', { id: 'sound-time' }, `0 of ${RECORD_SECONDS} seconds`)),
    !heard && h('p.help', 'Nobody is on the server right now.'),
    h('div.row', h('label.help', { for: 'live-key' }, 'Shortcut while you play'),
      select({ id: 'live-key', value: app.state.app.liveKey, options: SHORTCUTS, onchange: (e) => act(null, () => call('setPreferences', { liveKey: e.target.value })).then(() => render()) }),
      tip('Press it once to record and again to send; a beep tells you. It works while Minecraft is in front, as long as this app is open.')));
}

function soundsPage() {
  const { sounds, server, features } = app.state;
  const all = offeredSounds();
  if (!app.values.soundFriends) { app.values.soundFriends = {}; call('soundFriends').then((info) => { app.values.soundFriends = info; render(); }); }
  if (!all.some((sound) => sound.id === studio.id)) studio.id = nextSound();
  const chosen = all.find((sound) => sound.id === studio.id);
  const done = all.filter((sound) => takesOf(sound.id).length).length;
  const running = server.state === 'running';
  const off = features?.find((module) => module.id === 'sounds')?.status === 'off' && app.state.waitingSettings['sounds.enabled'] !== 'on';
  const still = studio.phase === 'idle' && !studio.box?.busy();
  const row = (sound) => {
    const own = takesOf(sound.id);
    return h('div.line',
      h('div', h('strong', sound.name), h('span.help', ` ${sound.hint}`),
        own.map((take, i) => h('div.row.take',
          h('span.help', own.length > 1 ? `Recording ${i + 1}` : 'Your recording'),
          h('button.small', { id: `take-play-${take.file}`, onclick: (event) => act(event, () => playTake(take.file)) }, 'Listen'),
          h('button.small', { id: `take-remove-${take.file}`, onclick: async (event) => {
            const button = { currentTarget: event.currentTarget };
            if (await confirmFirst({ title: 'Delete this recording?', text: own.length > 1 ? 'The other recordings of this sound stay.' : 'The game then plays its own sound again.', yes: 'Delete', danger: true })) act(button, () => call('removeTake', take.file));
          } }, 'Delete')))),
      h('div.row',
        running && !voice() && server.players.length > 0 && own.length > 0 && h('button.small', { id: `sound-all-${sound.id}`, title: 'Everyone on the server hears it once', onclick: (event) => act(event, () => call('playForAll', sound.id)) }, 'Play in game'),
        h('button.small', { id: `sound-choose-${sound.id}`, disabled: !still, onclick: () => { chooseSound(sound.id); $('page').scrollTop = 0; } }, own.length ? 'Add another' : 'Record')));
  };
  // Friends who are on now, and those who have recordings already.
  const friends = [...new Set([...app.state.sounds.takes.map((take) => take.voice), ...server.players.map((player) => player.name.toLowerCase())])].filter(Boolean).sort();
  if (voice() && !friends.includes(voice())) friends.push(voice());
  const whose = (name) => { app.values.voice = name; chooseSound(null); render(); };
  return h('section', head('Own sounds', PAGES.sounds.under && h('button', { id: 'sounds-back', onclick: () => go('worlds') }, 'Back to Worlds')),
    h('p.lead', 'Be the pig: what you record here is heard in the game.', tip('In the worlds with the twist “Our own sounds”, or everywhere when no world has it.')),
    h('div.panel', h('h2', 'Whose sounds?', tip('Each friend can have their own ouch, death cry, munching and new-level cheer. These play in worlds with the twist “Our own sounds”.')),
      h('div.row',
        select({ id: 'sound-voice', value: voice(), options: [['', 'The game’s: pigs, doors, creepers…'], ...friends.map((name) => [name, `${name}’s own voice`])], onchange: (e) => whose(e.target.value) }),
        h('input', { id: 'sound-friend', maxLength: 16, placeholder: 'A friend’s Minecraft name', 'aria-label': 'Minecraft name of a friend', onkeydown: (e) => { if (e.key === 'Enter') $('sound-friend-add').click(); } }),
        h('button', { id: 'sound-friend-add', onclick: () => { const name = $('sound-friend').value.trim().toLowerCase(); if (/^[a-z0-9_]{1,16}$/.test(name)) whose(name); else notice('error', 'That is not a Minecraft name.'); } }, 'Add'))),
    off && done > 0 && h('div.panel.warn', h('p', 'Own sounds are switched off, so players hear the usual ones.'),
      h('div.row', h('button.primary', { id: 'sounds-on', onclick: (event) => act(event, () => call('setFeature', 'sounds.enabled', true)) }, 'Switch them on'))),
    !off && sounds.waiting && h('div.panel.line', h('div', h('strong', 'Players do not have your last changes yet'), h('p.help', 'Their game stands still for a few seconds, so send them once you are done.')),
      h('div.row', h('button.primary', { id: 'sounds-give', onclick: async (event) => { const text = await act(event, () => call('giveSounds')); if (text) notice('ok', text); } }, 'Send now'))),
    !voice() && challengePanel(),
    studioPanel(chosen),
    h('div.panel', h('h2', voice() ? `${done} of ${all.length} sounds in ${voice()}’s voice` : `${done} of ${all.length} sounds are yours`, tip('When a player joins, Minecraft asks whether to download the sounds of this server. They have to press Yes.')),
      h('progress', { value: done, max: all.length, 'aria-label': 'Sounds recorded' }),
      h('p.help', 'Your recordings go to everyone who joins, so ask your friends before you use their voice.')),
    livePanel(),
    sounds.list.map((group) => ({ ...group, sounds: group.sounds.filter((sound) => all.some((one) => one.id === sound.id)) })).filter((group) => group.sounds.length).map((group) => h('div.panel.lines', h('h2', group.group), group.sounds.map(row))));
}
