'use strict';

/* Which language the launcher speaks: asked once at the first start, and changeable on the Launcher page. */

function languageChoices() {
  const { languages, app: preferences } = app.state;
  const chosen = preferences.language || 'en';
  return h('div.choices.languages', { role: 'radiogroup', 'aria-label': 'Language' }, languages.map((one) => h('button.choice', {
    id: `language-${one.id}`, type: 'button', role: 'radio', 'aria-checked': String(one.id === chosen),
    onclick: (event) => act(event, () => call('setPreferences', { language: one.id })),
  }, h('strong', raw(one.name)))));
}

function translateNote() {
  return h('div.translate',
    h('h2', 'Your language, your name'),
    h('p', 'Send one file to Claude or another AI, get Cubora in your language, and your name on the project on GitHub. No programming, you only need a web browser.'),
    h('div.row', link('translating', 'Show me the steps'), link('community', 'Ask for a language on our Discord'), link('project', 'The project on GitHub')));
}

function languagePage() {
  return h('section.welcome',
    h('img.start-banner', { src: 'banner.jpg', alt: '' }),
    h('h1', 'Welcome to Cubora'),
    languageChoices(),
    h('h2', 'Choose the look'),
    themeChoices((changes) => act(null, () => call('setPreferences', changes))),
    fontChoices((changes) => act(null, () => call('setPreferences', changes))),
    h('div.row', h('button.primary.big', {
      id: 'language-continue',
      onclick: (event) => act(event, async () => {
        if (!app.state.app.language) await call('setPreferences', { language: 'en' });
        app.state = await call('state');
        go(startPage());
      }),
    }, 'Continue')),
    translateNote());
}
