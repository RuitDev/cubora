'use strict';

/* What counts for the launcher itself: how it looks, and its updates. */

/** Whether it opens with the computer is known by the system, not by the launcher. */
async function readAutostart() {
  try {
    app.values.autostart = await call('autostart');
    if (app.page === 'launcher') render();
  } catch { /* the switch is then not offered */ }
}

function discordPanel(on, set) {
  return h('div.panel.lines', { id: 'discord-status' },
    h('label.line', h('span', h('strong', 'Show Cubora on Discord'), tip('Your Discord profile says you are playing Cubora, only while this window is in front. In the background it shows nothing, so your other games and screen shares keep their own names.')),
      toggle({ id: 'discord-status-on', checked: on, label: 'Show Cubora on Discord', onchange: (e) => set({ discordStatus: e.target.checked }) })));
}

function trayPanel(tray, set) {
  const { autostart } = app.values;
  return h('div.panel.lines', { id: 'tray' },
    h('label.line', h('span', h('strong', 'Keep running in the tray'), tip('When you close the window, the launcher and your servers go on. Its icon next to the clock opens the window again, and its menu closes everything.')),
      toggle({ id: 'tray-on', checked: tray, label: 'Keep running in the tray', onchange: (e) => set({ tray: e.target.checked }) })),
    autostart?.possible && h('label.line', h('span', h('strong', 'Open with Windows'), tip(tray ? 'It opens in the tray, without its window. Servers are not started by themselves.' : 'Servers are not started by themselves.')),
      toggle({ id: 'autostart-on', checked: autostart.on, label: 'Open with Windows', onchange: (e) => act(null, async () => { app.values.autostart = await call('setAutostart', e.target.checked); render(); }) })));
}

/** Ways to help that cost nothing, and where to find us. */
function supportPanel() {
  return h('div.panel', { id: 'support' }, h('h2', 'Support Cubora'), supportButtons());
}

function supportButtons() {
  return [h('div.row', h('button.primary', { type: 'button', id: 'star', onclick: (event) => act(event, () => call('openLink', 'project')) }, 'Star it on GitHub'),
      h('button', { type: 'button', id: 'tell-a-friend', onclick: (event) => act(event, async () => { await call('copy', 'https://github.com/RuitDev/cubora'); notice('ok', 'The address is copied. Send it to a friend.'); }) }, 'Tell a friend')),
    h('div.row', link('community', 'Discord'), link('youtube', 'YouTube'), link('tiktok', 'TikTok'), link('instagram', 'Instagram')),
    h('div.row', link('contributing', 'Help build it'), link('translating', 'Translate it'))];
}

const ACCENTS = [['', 'Green'], ['#5cb8f0', 'Blue'], ['#b794ff', 'Purple'], ['#ff8ac4', 'Pink'], ['#ff7b6b', 'Red'], ['#ffa94d', 'Orange']];

function accentPicker(accent, set) {
  const swatch = ([colour, name]) => {
    const dot = h('i');
    dot.style.background = colour || '#7ccb57';
    return h('button.swatch', { type: 'button', id: `accent-${name.toLowerCase()}`, role: 'radio', 'aria-checked': String(accent === colour), onclick: () => set({ accent: colour }) }, dot, name);
  };
  return h('div.field', h('span.label', 'Colour of buttons and icons'),
    h('div.row.swatches', { role: 'radiogroup', 'aria-label': 'Colour of buttons and icons' }, ACCENTS.map(swatch),
      h('label.swatch', 'Your own', h('input', { id: 'accent-own', type: 'color', value: accent || '#7ccb57', onchange: (e) => set({ accent: e.target.value }) }))));
}

function themeChoices(set) {
  const { app: preferences, themes } = app.state;
  return h('div.row.swatches', { role: 'radiogroup', 'aria-label': 'Theme' }, themes.map((one) => h('button.swatch', {
    id: `theme-${one.id}`, type: 'button', role: 'radio', 'aria-checked': String(one.id === preferences.theme), onclick: () => set({ theme: one.id }),
  }, one.name)));
}

function fontChoices(set) {
  return h('div.row.swatches', { role: 'radiogroup', 'aria-label': 'Font' }, [['', 'Normal big titles'], ['pixel', 'Blocky big titles']].map(([id, name]) => h('button.swatch', {
    id: `font-${id || 'normal'}`, type: 'button', role: 'radio', 'aria-checked': String(app.state.app.font === id), onclick: () => set({ font: id }),
  }, name)));
}

function launcherPage() {
  const { app: preferences, version, canUpdate } = app.state;
  const set = (changes) => act(null, () => call('setPreferences', changes));
  return h('section', head('Launcher', !app.state.open && h('button', { id: 'back', onclick: () => go(startPage()) }, 'Back')),
    h('div.panel', h('h2', 'Language'), languageChoices(), translateNote()),
    h('div.panel', h('h2', 'Theme'),
      themeChoices(set), fontChoices(set),
      accentPicker(preferences.accent, set)),
    h('div.panel.line', h('strong', 'Helper for a first server'),
      h('button', { id: 'guide-again', onclick: () => { saveGuide({ off: false, seen: [], open: null }); go(app.state.open ? 'home' : startPage()); } }, 'Show it again')),
    widgetPanel(),
    trayPanel(preferences.tray, set),
    discordPanel(preferences.discordStatus, set),
    app.state.open && h('div.panel.line', h('strong', 'Tour of every page'),
      h('button', { id: 'tour-again', onclick: () => startTour() }, 'Show it again')),
    canUpdate && h('div.panel.line', h('div', h('strong', 'Update the launcher'), tip('It closes and opens again. Your servers stay as they are.')),
      updateLauncherButton('Look for an update')),
    h('div.panel.line', h('strong', 'Can this computer run a server?'), h('button', { id: 'open-computer', onclick: () => go('computer') }, 'Check it')),
    supportPanel(),
    h('div.panel', h('h2', 'Licence'),
      h('p', 'Cubora by Ruit and contributors.'),
      h('p.help', 'Free software under the AGPL, version 3 or later, without any warranty.'),
      h('p.help', 'Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.'),
      h('div.row', link('source', 'Source code'), link('licence', 'Licence and terms'))),
    h('p.small', `Cubora Launcher ${version}`));
}
