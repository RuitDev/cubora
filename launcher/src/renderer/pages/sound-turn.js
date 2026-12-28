'use strict';

/* The challenge "Be the sounds": the player at this computer was drawn, and everyone waits for their recording. */

let turnShown = null; // { number, box, clock, done }

function endTurn() {
  if (!turnShown) return;
  clearInterval(turnShown.clock);
  turnShown.box.close();
  turnShown = null;
  $('turn').close();
}

/** With null the turn is over: time is up, or it was skipped in the game. */
function showTurn(turn) {
  if (turnShown?.number === turn?.number) return;
  const late = turnShown && !turnShown.done && !turn;
  endTurn();
  if (late) notice('warn', 'That turn is over. The game goes on.');
  if (!turn) return;
  studio.box?.hush();
  const left = () => t(`${Math.max(0, Math.ceil((turn.until - Date.now()) / 1000))} seconds left`);
  const answer = async (samples) => {
    turnShown.done = true;
    try {
      await call('answerTurn', turn.number, samples);
      endTurn();
      if (samples) notice('ok', 'That is it now, for everyone. Back to the game!');
    } catch (error) {
      if (turnShown) turnShown.done = false;
      throw error;
    }
  };
  const box = recording.create({
    h, mic: microphone, open: true, original: async () => (await call('originalSound', turn.sound.id)).slice().buffer, use: answer, skip: () => answer(null),
  });
  const clock = h('span.chip', { id: 'turn-left' }, raw(left()));
  const dialog = $('turn');
  dialog.replaceChildren(h('div.line', h('h2', 'Your turn: ', turn.sound.name), clock), h('p', turn.sound.hint), box);
  dialog.oncancel = (event) => event.preventDefault(); // everybody waits, so only Skip ends it
  turnShown = { number: turn.number, box, done: false, clock: setInterval(() => { clock.textContent = left(); }, 500) };
  dialog.showModal();
  $('record-start')?.focus();
}
