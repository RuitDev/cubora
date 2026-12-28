'use strict';

/*
 * Records a sound: play the original, look at its wave, pick a microphone, make your own, listen, use it. The launcher
 * shows it on the Sounds page and in the window of a turn, and the page for friends (phone-app/web/record.html) uses
 * this same file.
 */
const recording = (() => {
  const RATE = 44100;
  const SECONDS = 10;
  const COLUMNS = 160;
  const WINDOW = RATE / 100;

  const PROBLEMS = {
    NotAllowedError: 'The microphone is not allowed. Allow it in the settings of your browser or computer, then try again.',
    NotFoundError: 'No microphone was found. Plug one in, then try again.',
    NotReadableError: 'The microphone can not be opened. Another program may be using it.',
  };

  /** Cuts the silence at both ends and makes it as loud as Minecraft's own sounds. Null when there was nothing to hear. */
  function tidy(samples) {
    let peak = 0;
    for (const value of samples) if (Math.abs(value) > peak) peak = Math.abs(value);
    if (!(peak > 0.01) || peak === Infinity) return null;
    const loud = (at) => samples.subarray(at * WINDOW, (at + 1) * WINDOW).some((value) => Math.abs(value) > peak * 0.05);
    let first = 0;
    while (!loud(first)) first++;
    let last = Math.ceil(samples.length / WINDOW) - 1;
    while (!loud(last)) last--;
    const start = Math.max(0, first - 2) * WINDOW;
    const end = Math.min(samples.length, (last + 6) * WINDOW, start + SECONDS * RATE);
    const out = samples.slice(start, end).map((value) => (value / peak) * 0.9);
    // Without this a cut in the middle of a wave clicks.
    const fade = Math.min(WINDOW, Math.floor(out.length / 2));
    for (let i = 0; i < fade; i++) {
      out[i] *= i / fade;
      out[out.length - 1 - i] *= i / fade;
    }
    return out;
  }

  /** Any sound the browser can read, as one channel. */
  async function read(bytes) {
    const audio = await new OfflineAudioContext(1, 1, RATE).decodeAudioData(bytes);
    const out = new Float32Array(Math.min(audio.length, 60 * RATE));
    for (let channel = 0; channel < audio.numberOfChannels; channel++) {
      const data = audio.getChannelData(channel);
      for (let i = 0; i < out.length; i++) out[i] += data[i] / audio.numberOfChannels;
    }
    return out;
  }

  /** The loudest value of each column. */
  function peaks(samples) {
    const size = samples.length / COLUMNS;
    const out = Array.from({ length: COLUMNS }, (_, at) => {
      let peak = 0;
      for (let i = Math.floor(at * size); i < (at + 1) * size && i < samples.length; i++) peak = Math.max(peak, Math.abs(samples[i]));
      return peak;
    });
    const top = Math.max(...out, 0.001);
    return out.map((value) => value / top);
  }

  /** Draws columns from 0 to 1. Those before `done` (0 to 1) are bright. */
  function draw(canvas, columns, done = 1) {
    const { clientWidth, clientHeight } = canvas;
    if (!clientWidth) return;
    const sharp = window.devicePixelRatio || 1;
    canvas.width = clientWidth * sharp;
    canvas.height = clientHeight * sharp;
    const pen = canvas.getContext('2d');
    const style = getComputedStyle(canvas);
    const step = canvas.width / COLUMNS;
    for (let at = 0; at < COLUMNS; at++) {
      const tall = Math.max(2 * sharp, (columns[at] || 0) * canvas.height * 0.92);
      pen.fillStyle = at / COLUMNS < done && columns[at] !== undefined ? style.color : style.borderTopColor;
      pen.fillRect(at * step, (canvas.height - tall) / 2, Math.max(1, step * 0.6), tall);
    }
  }

  /**
   * The recorder, as an element with close(), load(bytes) and busy().
   * h(tag, properties, ...children) makes elements.
   * original() gives the bytes of the game's sound. mic is { get(), set(id) }: which microphone was picked last.
   * use(samples) keeps the recording; when it throws, it can be tried again. skip() is optional.
   * open: the microphone is on from the start, so that whoever has little time sees at once whether it hears them.
   */
  function create({ h, original, mic, use, useText = 'Use it', skip, extra = [], open = false, changed = () => {} }) {
    let phase = 'idle'; // asking, recording, working, ready, sending
    let samples = null;
    let theirs = null; // the original
    let stream = null;
    let meter = null;
    let player = null;
    let mics = [];
    let stopRecording = null;
    let closed = false;

    const originalWave = h('canvas.wave', { 'aria-hidden': true });
    const ownWave = h('canvas.wave.own', { 'aria-hidden': true });
    const hear = h('button.round', { id: 'hear-original', title: 'Play the original', disabled: true, onclick: () => (player?.of === originalWave ? hush() : play(theirs, originalWave)) }, '▶');
    const hearOwn = h('button.round', { id: 'hear-own', title: 'Play yours', disabled: true, onclick: () => (player?.of === ownWave ? hush() : play(samples, ownWave)) }, '▶');
    const about = h('p.help', {}, 'Loading the original');
    const time = h('span.time', {});
    const problem = h('p.problem', { role: 'alert', hidden: true });
    const choice = h('select', { id: 'record-mic', 'aria-label': 'Microphone', onchange: () => { mic.set(choice.value); if (stream) listen().catch(fail); } });
    const buttons = h('div.row', {});
    const box = h('div.recorder', {},
      h('div.track', {}, hear, h('div.lane', {}, h('span.label', {}, 'Original'), originalWave)),
      about,
      h('div.track', {}, hearOwn, h('div.lane', {}, h('span.label', {}, 'Yours', time), ownWave)),
      h('label.mic', {}, h('span', {}, 'Microphone'), choice),
      problem,
      buttons);

    function set(next) {
      phase = next;
      hearOwn.disabled = phase !== 'ready';
      choice.disabled = phase !== 'idle' && phase !== 'ready';
      const busy = ['asking', 'working', 'sending'].includes(phase);
      const main = phase === 'recording'
        ? h('button.danger.big', { id: 'record-stop', onclick: () => stopRecording() }, 'Stop')
        : phase === 'ready' || phase === 'sending'
          ? h('button.primary.big', { id: 'record-use', disabled: busy, onclick: keep }, phase === 'sending' ? 'Sending' : useText)
          : h('button.primary.big', { id: 'record-start', disabled: busy, onclick: record }, { asking: 'Waiting for the microphone', working: 'One moment' }[phase] || 'Record');
      const focused = buttons.contains(document.activeElement);
      buttons.replaceChildren(main,
        ...phase === 'ready' ? [h('button.big', { id: 'record-again', onclick: record }, 'Record again')] : [],
        ...phase === 'recording' || !skip ? [] : [h('button.big', { id: 'record-skip', disabled: busy, onclick: () => attempt(skip) }, 'Skip')],
        ...phase === 'recording' ? [] : extra);
      if (focused) main.focus({ preventScroll: true });
      drawAll();
      changed();
    }

    function drawAll() {
      if (theirs) draw(originalWave, theirs.peaks, player?.of === originalWave ? player.done() : 1);
      else draw(originalWave, []);
      if (phase !== 'recording') draw(ownWave, samples ? samples.peaks : [], player?.of === ownWave ? player.done() : 1);
    }

    function fail(error) {
      problem.replaceChildren(h('span', {}, PROBLEMS[error.name] || error.message));
      problem.hidden = false;
    }

    async function attempt(work) {
      const before = phase;
      problem.hidden = true;
      set('sending');
      try {
        await work();
      } catch (error) {
        fail(error);
        if (!closed) set(before);
      }
    }

    const keep = () => { hush(); return attempt(() => use(samples.data)); };

    // ---- playing ----

    function hush() {
      const { context, button } = player || {};
      player = null;
      context?.close();
      button?.replaceChildren('▶');
      drawAll();
    }

    function play(sound, of) {
      if (player) hush();
      if (!sound) return;
      const context = new AudioContext();
      const buffer = context.createBuffer(1, sound.data.length, RATE);
      buffer.copyToChannel(sound.data, 0);
      const source = context.createBufferSource();
      source.buffer = buffer;
      source.connect(context.destination);
      const button = of === ownWave ? hearOwn : hear;
      const mine = { context, of, button, done: () => context.currentTime / buffer.duration };
      player = mine;
      button.replaceChildren('■');
      source.onended = () => { if (player === mine) hush(); };
      source.start();
      const move = () => {
        if (player !== mine) return;
        drawAll();
        requestAnimationFrame(move);
      };
      move();
    }

    // ---- the microphone ----

    async function findMics() {
      const found = await navigator.mediaDevices?.enumerateDevices().catch(() => []) || [];
      mics = found.filter((one) => one.kind === 'audioinput' && one.label && one.deviceId !== 'default');
      const picked = mics.some((one) => one.deviceId === mic.get()) ? mic.get() : '';
      choice.replaceChildren(h('option', { value: '' }, 'The usual one'), ...mics.map((one) => h('option', { value: one.deviceId }, document.createTextNode(one.label))));
      choice.value = picked;
    }

    function deaf() {
      for (const track of stream?.getTracks() || []) track.stop();
      meter?.context.close();
      stream = null;
      meter = null;
    }

    /** Switches the microphone on. */
    async function listen() {
      deaf();
      if (!navigator.mediaDevices) throw new Error('This browser can not record. Try another one.');
      const audio = { echoCancellation: false, noiseSuppression: true, autoGainControl: true };
      if (mic.get()) audio.deviceId = { ideal: mic.get() }; // gone since then: the usual one
      const got = await navigator.mediaDevices.getUserMedia({ audio });
      if (closed) {
        for (const track of got.getTracks()) track.stop();
        return;
      }
      stream = got;
      const context = new AudioContext();
      const analyser = context.createAnalyser();
      context.createMediaStreamSource(stream).connect(analyser);
      const wave = new Float32Array(analyser.fftSize);
      meter = { context, level: () => { analyser.getFloatTimeDomainData(wave); return Math.max(...wave.map(Math.abs)); } };
      await findMics(); // their names are only told once the microphone may be used
      follow(meter);
    }

    /** While nothing is recorded, the lane of one's own shows what the microphone hears. */
    function follow(mine) {
      const seen = [];
      const look = () => {
        if (meter !== mine) return;
        if (!box.isConnected) { close(); return; } // the microphone must never stay on unnoticed
        if (phase === 'idle') {
          seen.push(Math.min(1, mine.level() * 2));
          if (seen.length > COLUMNS) seen.shift();
          draw(ownWave, seen, 0.0001);
        }
        requestAnimationFrame(look);
      };
      look();
    }

    async function record() {
      hush();
      problem.hidden = true;
      samples = null;
      set('asking');
      try {
        if (!stream) await listen();
        if (closed) return;
      } catch (error) {
        fail(error);
        set('idle');
        return;
      }
      const recorder = new MediaRecorder(stream);
      const parts = [];
      const columns = [];
      const started = performance.now();
      const mine = meter;
      let wanted = true;
      const watch = setInterval(() => {
        const at = (performance.now() - started) / 1000;
        if (!box.isConnected || closed) wanted = false;
        if (!wanted || at >= SECONDS) { stopRecording(); return; }
        const column = Math.floor((at / SECONDS) * COLUMNS);
        for (let i = columns.length; i <= column; i++) columns[i] = 0;
        columns[column] = Math.max(columns[column], Math.min(1, mine.level() * 1.6));
        draw(ownWave, columns);
        time.textContent = `${at.toFixed(1)} / ${SECONDS} s`;
      }, 40);
      recorder.ondataavailable = (event) => parts.push(event.data);
      recorder.onstop = async () => {
        clearInterval(watch);
        time.textContent = '';
        if (!open) deaf();
        if (!wanted) return;
        await load(await new Blob(parts).arrayBuffer());
      };
      stopRecording = () => { if (recorder.state === 'recording') recorder.stop(); };
      recorder.start();
      set('recording');
    }

    /** Takes a recording or a file. */
    async function load(bytes) {
      hush();
      problem.hidden = true;
      samples = null;
      set('working');
      try {
        const heard = await read(bytes).catch(() => { throw new Error('This file is not a sound that can be read here. Try an mp3, wav or ogg file.'); });
        const data = tidy(heard);
        if (!data) throw new Error('There was nothing to hear. Is the right microphone picked?');
        samples = { data, peaks: peaks(data) };
        set('ready');
        time.textContent = `${(data.length / RATE).toFixed(1)} s`;
        play(samples, ownWave);
      } catch (error) {
        fail(error);
        set('idle');
      }
    }

    function close() {
      closed = true;
      if (phase === 'recording') stopRecording();
      hush();
      deaf();
    }

    set('idle');
    choice.append(h('option', { value: '' }, 'The usual one'));
    findMics();
    original().then(read).then((data) => {
      theirs = { data, peaks: peaks(data) };
      hear.disabled = false;
      about.hidden = true;
    }).catch(() => { about.replaceChildren(h('span', {}, 'The original can not be played here.')); }).finally(drawAll);
    if (open) listen().catch(fail);
    new ResizeObserver(() => drawAll()).observe(originalWave);
    return Object.assign(box, { close, load, hush, busy: () => ['asking', 'recording', 'working', 'sending'].includes(phase) });
  }

  return { create, tidy, read };
})();

if (typeof module !== 'undefined') module.exports = recording;
