'use strict';

/*
 * What people can play, in four categories: a tile for each, and the modes of the open one below it. The setup and
 * "Add a world" use the same tiles, so both always offer the same.
 */

const pixelIcon = (name) => h('img.pixel', { src: `/icons/${name}.svg`.slice(app.phone ? 0 : 1), alt: '' });

/** A small button that is on or off. What it does shows when the mouse rests on it. */
const chip = (id, name, text, on, onclick, props = {}) => h('button.chip', { type: 'button', id, title: text, 'aria-pressed': String(on), onclick, ...props }, name);

/**
 * @param list the modes offered: { id, category, name, text, off } where "off" says why one can't be chosen
 * @param chosen whether a mode is chosen, by id
 * @param open the category that shows its modes, or null
 * @param extra what else belongs below the modes of the open category
 */
function modeTiles({ list, chosen, open, onopen, onpick, extra = null }) {
  const groups = app.state.modeCategories.filter((one) => list.some((mode) => mode.category === one.id));
  const current = groups.find((one) => one.id === open);
  return h('div.mode-tiles',
    h('div.mode-groups', groups.map((one) => {
      const on = list.filter((mode) => mode.category === one.id && chosen(mode.id));
      return h('button.mode-group', { type: 'button', id: `group-${one.id}`, className: `mode-group ${on.length ? 'has' : ''}`, 'aria-expanded': String(one === current), onclick: () => onopen(one === current ? null : one.id) },
        pixelIcon(one.id), h('strong', one.name), h('span.chosen-modes', on.length === 1 ? on[0].name : on.length ? `${on.length} chosen` : ''));
    })),
    current && h('div.mode-kinds', { id: 'mode-kinds', role: 'group', 'aria-label': current.name },
      list.filter((mode) => mode.category === current.id).map((mode) => h('button.card', {
        type: 'button', id: `mode-${mode.id}`, disabled: Boolean(mode.off), 'aria-pressed': String(chosen(mode.id)), onclick: () => onpick(mode.id),
      }, h('strong', raw(t(mode.name))), h('span.help', mode.off || mode.text))),
      extra));
}

/** What is different in a world of challenges: any number of them. */
function twistChips(picked, onchange) {
  const tick = (id) => onchange(picked.includes(id) ? picked.filter((one) => one !== id) : [...picked, id]);
  return h('div.chip-set', app.state.twists.map((one) => chip(`new-twist-${one.id}`, one.name, one.text, picked.includes(one.id), () => tick(one.id))));
}

/** What a new world has besides its mode. */
function extraChips(kind, picked, onchange) {
  // Hearts and hardcore lives both count deaths, so a world has one of the two.
  const rival = { hearts: 'hardcore', hardcore: 'hearts' };
  const tick = (id) => onchange(picked.includes(id) ? picked.filter((one) => one !== id) : [...picked.filter((one) => one !== rival[id]), id]);
  return h('div.chip-set', app.state.worldExtras.filter((one) => !one.not.includes(kind)).map((one) => {
    const { name, text } = describe(one.id, { name: one.id, text: '' });
    return chip(`new-extra-${one.id}`, name, text, picked.includes(one.id), () => tick(one.id));
  }));
}

/** Making a mode of one's own: a name, what it is like, and what is in it. Resolves the mode, or null. */
function ownMode(category, known = null) {
  const dialog = $('dialog');
  const bases = app.state.worldKinds.filter((one) => one.many && one.category !== 'games');
  const mode = known ? { ...known } : { kind: (bases.find((one) => one.category === category) || bases[0]).id, name: '', twists: [], features: [] };
  return new Promise((resolve) => {
    const done = h('button.primary', { type: 'button', id: 'own-done', onclick: () => dialog.close('yes') }, known ? 'Save' : 'Add it');
    const ready = () => { done.disabled = !mode.name.trim(); };
    const name = h('input', { id: 'own-name', type: 'text', maxLength: 32, placeholder: 'For example Tiny SMP', value: mode.name, oninput: (e) => { mode.name = e.target.value; ready(); } });
    const draw = () => {
      const focused = document.activeElement?.id;
      dialog.replaceChildren(h('h2', 'Your own mode'),
        h('div.form', field('Name', name),
          h('div.field', h('span.label', 'Starts from'), h('div.chip-set', bases.map((one) => chip(`own-base-${one.id}`, one.name, one.text, mode.kind === one.id, () => { mode.kind = one.id; draw(); })))),
          mode.kind === 'fun' && h('div.field', h('span.label', 'What is different?'), twistChips(mode.twists, (twists) => { mode.twists = twists; draw(); })),
          h('div.field', h('span.label', 'Also in it'), extraChips(mode.kind, mode.features, (features) => { mode.features = features; draw(); }))),
        h('div.row.end', known && h('button', { type: 'button', id: 'own-remove', onclick: () => dialog.close('remove') }, 'Remove'),
          h('button', { type: 'button', onclick: () => dialog.close('no') }, 'Cancel'), done));
      ready();
      if (focused) $(focused)?.focus({ preventScroll: true });
    };
    draw();
    dialog.classList.add('wide');
    dialog.returnValue = '';
    dialog.onclose = () => {
      dialog.classList.remove('wide');
      resolve({ yes: { ...mode, name: mode.name.trim() }, remove: 'remove' }[dialog.returnValue] || null);
    };
    dialog.showModal();
    if (!known) name.focus();
  });
}
