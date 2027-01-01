'use strict';

/* The files of a server: looking around, and changing settings files as a form or as text. */

const readFolder = (folder = app.values.folder?.folder || '') => act(null, async () => {
  const id = app.state.open;
  const found = await call('listFiles', folder);
  if (app.state.open !== id) return;
  app.values.folder = found;
  if (app.page === 'files') render();
});

const isChanged = () => Boolean(app.values.file && app.values.file.now !== app.values.file.text);
const joined = (folder, name) => (folder ? `${folder}/${name}` : name);

/** True when nothing typed gets lost, or the user does not mind. */
const mayLeaveFile = async () => !isChanged() || confirmFirst({ title: 'Close without saving?', text: `What you changed in ${app.values.file.file} is lost.`, yes: 'Close without saving', danger: true });

async function openFile(file) {
  if (!(await mayLeaveFile())) return;
  await act(null, async () => {
    const id = app.state.open;
    const found = await call('readFile', file);
    if (app.state.open !== id) return;
    app.values.file = { ...found, now: found.text, view: found.fields?.length ? 'form' : 'text', find: '' };
    app.values.editor = null;
    render(true);
  });
}

async function closeFile() {
  if (!(await mayLeaveFile())) return;
  app.values.file = app.values.editor = null;
  render(true);
  readFolder();
}

/** Asks for one short text. Null when it was called off. */
function askText({ title, label, value = '', yes }) {
  const dialog = $('dialog');
  return new Promise((resolve) => {
    dialog.replaceChildren(h('form.form', { onsubmit: (event) => { event.preventDefault(); dialog.close('yes'); } },
      h('h2', title), field(label, h('input', { id: 'asked-text', type: 'text', value, autocomplete: 'off', spellcheck: false })),
      h('div.row.end', h('button', { type: 'button', onclick: () => dialog.close('no') }, 'Cancel'), h('button.primary', { type: 'submit' }, yes))));
    dialog.returnValue = '';
    dialog.onclose = () => resolve(dialog.returnValue === 'yes' ? $('asked-text').value : null);
    dialog.showModal();
    // Only the name, so that the ending stays when somebody types over it.
    $('asked-text').setSelectionRange(0, value.lastIndexOf('.') > 0 ? value.lastIndexOf('.') : value.length);
  });
}

async function saveFile(event) {
  const { file } = app.values;
  const wrong = await call('checkText', file.file, file.now);
  if (wrong && !(await confirmFirst({ title: 'There is a mistake in this file', text: `${wrong}. The server would probably not read it.`, yes: 'Save it anyway', danger: true }))) return;
  const now = file.now;
  const changed = await act(event, () => call('writeFile', file.file, now, file.changed));
  if (changed === undefined) return;
  Object.assign(file, { text: now, changed, versions: [Date.now(), ...file.versions].slice(0, 10) });
  notice('ok', app.state.server.state === 'stopped' ? 'Saved.' : 'Saved. It counts after a restart.');
  // The exact times of the older versions.
  const again = await act(null, () => call('readFile', file.file));
  if (again && app.values.file === file) file.versions = again.versions;
  render();
}

/** The text field lives on between drawings, so that typing and the place in it are not lost. */
function editorOf(file) {
  let editor = app.values.editor;
  if (!editor) {
    editor = app.values.editor = h('textarea.editor', { id: 'editor', spellcheck: false, wrap: 'off', 'aria-label': 'Text of the file', value: file.now });
    editor.oninput = () => {
      const before = isChanged();
      file.now = file.crlf ? editor.value.replace(/\n/g, '\r\n') : editor.value;
      if (before !== isChanged()) render();
    };
    editor.onkeydown = (event) => {
      if (event.key !== 'Tab' || event.shiftKey || event.ctrlKey || event.altKey) return;
      event.preventDefault();
      editor.setRangeText('  ', editor.selectionStart, editor.selectionEnd, 'end'); // settings files take spaces, not tabs
      editor.oninput();
    };
    editor.onscroll = () => { if (editor.isConnected) file.top = editor.scrollTop; };
  }
  const top = file.top || 0;
  requestAnimationFrame(() => { editor.scrollTop = top; });
  return editor;
}

const readable = (key) => { const words = key.replace(/([a-z])([A-Z])/g, '$1 $2').replace(/[-_.]+/g, ' ').trim(); return words[0]?.toUpperCase() + words.slice(1); };

function formOf(file) {
  const words = (file.find || '').toLowerCase().split(/\s+/).filter(Boolean);
  const change = (one, value) => act(null, async () => {
    const next = await call('changeField', file.file, file.now, one.line, value);
    file.now = next.text;
    file.fields = next.fields;
    app.values.editor = null;
    render();
  });
  const rows = file.fields.filter((one) => words.every((word) => `${one.path.join(' ')} ${one.help} ${one.value}`.toLowerCase().includes(word)));
  let group = null;
  return [h('input', { id: 'find-field', type: 'search', placeholder: 'Find a setting', value: file.find || '', oninput: (event) => { file.find = event.target.value; render(); } }),
    rows.length ? h('div.panel.lines', rows.flatMap((one) => {
      const id = `field-${one.line}`;
      const above = one.path.slice(0, -1).join(' › ');
      const title = above !== group && above ? [h('h2.group-name', raw(one.path.slice(0, -1).map(readable).join(' › ')))] : [];
      group = above;
      const name = one.path.at(-1);
      return [...title, h('div.line.setting', h('div', h('strong', { title: raw(name).data }, raw(readable(name))), one.help && h('p.help', raw(one.help))),
        one.type === 'switch' ? toggle({ id, checked: one.value === 'true', label: name, onchange: (event) => change(one, event.target.checked) })
          : h('input', { id, type: 'text', inputMode: one.type === 'number' ? 'decimal' : 'text', value: one.value, 'aria-label': name, spellcheck: false, onchange: (event) => change(one, event.target.value) }))];
    })) : h('p.help', 'No setting fits that.')];
}

function showFileView(view) {
  const { file } = app.values;
  if (view === 'text') { file.view = view; app.values.editor = null; render(); return; }
  act(null, async () => {
    file.fields = await call('fieldsOf', file.file, file.now); // the text may have changed
    if (file.fields?.length) file.view = view;
    render();
  });
}

function filePage() {
  const { file } = app.values;
  file.crlf ??= file.text.includes('\r\n');
  const older = async (at) => {
    if (!at) return;
    const text = await act(null, () => call('readOldFile', file.file, Number(at)));
    if (text === undefined) return;
    file.now = text;
    file.fields = await call('fieldsOf', file.file, text);
    app.values.editor = null;
    notice('ok', 'This is how it was. Press Save to go back to it.');
    render();
  };
  return h(`section.file-page${file.view === 'text' ? '.console' : ''}`,
    h('div.head', h('div', h('button.link', { id: 'close-file', onclick: closeFile }, '← All files'), h('h1.file-name', raw(file.file.split('/').at(-1)))),
      h('div.row',
        isChanged() && h('span.help', 'Not saved yet'),
        file.versions.length > 0 && select({ id: 'older', value: '', options: [['', 'Older versions'], ...file.versions.map((at) => [String(at), when(at)])], onchange: (event) => older(event.target.value) }),
        file.fields?.length > 0 && segment('file-view', 'How the file is shown', file.view, [['form', 'Simple'], ['text', 'Text']], showFileView),
        h('button.primary', { id: 'save-file', disabled: !isChanged(), onclick: saveFile }, 'Save'))),
    file.view === 'form' ? formOf(file) : editorOf(file));
}

const isPicture = /\.(?:png|jpe?g|gif|webp|ico)$/i;
const fileIcon = (one) => (one.folder ? '📁' : isPicture.test(one.name) ? '🖼️' : /\.(?:jar|zip|gz)$/i.test(one.name) ? '📦' : '📄');

function filesPage() {
  if (app.values.file) return filePage();
  const { folder: found } = app.values;
  if (!found) return h('section', head('Files'), h('p.help', 'Reading…'));
  const here = found.folder;
  const parts = here ? here.split('/') : [];
  const again = async (event, work) => { const done = await act(event, async () => { await work(); return true; }); if (done) readFolder(here); };
  const adding = (event, files) => files.length && again(event, async () => { await call('addFiles', here, files); notice('ok', 'Added.'); });
  const shortcuts = [['server.properties', 'server.properties'], ...(app.state.loader ? [['mods', 'Mods'], ['config', 'Mod settings']] : [['plugins', 'Plugins'], ['plugins/Cubora/config.yml', 'Cubora settings']])];
  const row = (one) => {
    const file = joined(here, one.name);
    const open = () => (one.folder ? readFolder(file) : one.text ? openFile(file) : act(null, () => call('showFile', file)));
    return h('li', h('button.file', { id: `file-${one.name}`, onclick: open }, h('span', { 'aria-hidden': 'true' }, raw(fileIcon(one))), h('span.name', raw(one.name)),
      h('span.help', one.folder ? '' : size(one.size)), h('span.help', when(one.changed))),
    h('div.row',
      h('button.small.quiet', { onclick: async (event) => { const target = event.currentTarget; const name = await askText({ title: 'Rename', label: 'New name', value: one.name, yes: 'Rename' }); if (name && name !== one.name) again({ currentTarget: target }, () => call('renameFile', file, name)); } }, 'Rename'),
      h('button.small.quiet', { onclick: async (event) => { const target = event.currentTarget; if (await confirmFirst({ title: `Delete ${one.name}?`, text: 'It goes to the bin of this computer, so you can get it back from there.', yes: 'Delete', danger: true })) again({ currentTarget: target }, () => call('removeFile', file)); } }, 'Delete')));
  };
  return h('section', { ondragover: (event) => event.preventDefault(), ondrop: (event) => { event.preventDefault(); adding(null, [...event.dataTransfer.files].map((one) => window.cubora.pathOf(one)).filter(Boolean)); } },
    head('Files', h('button', { id: 'add-files', onclick: (event) => act(event, async () => adding(null, await call('chooseFiles'))) }, 'Add files'),
      h('button', { id: 'new-folder', onclick: async () => { const name = await askText({ title: 'New folder', label: 'Name', yes: 'Make it' }); if (name) again(null, () => call('makeFolder', here, name)); } }, 'New folder'),
      h('button', { id: 'new-file', onclick: async () => { const name = await askText({ title: 'New text file', label: 'Name', value: 'new.txt', yes: 'Make it' }); if (name && await act(null, async () => { await call('writeFile', joined(here, name.trim()), '', null); return true; })) { await readFolder(here); openFile(joined(here, name.trim())); } } }, 'New file')),
    h('div.row', h('span.help', 'Often needed:'), shortcuts.map(([file, name]) => h('button.small', { onclick: () => (/\.\w+$/.test(file) ? openFile(file) : readFolder(file)) }, name))),
    h('div.panel',
      h('div.line', h('div.row.crumbs', h('button.link', { onclick: () => readFolder('') }, 'Server folder'), parts.map((name, i) => [h('span.help', '/'), h('button.link', { onclick: () => readFolder(parts.slice(0, i + 1).join('/')) }, raw(name))])),
        h('button.link', { id: 'show-folder', onclick: (event) => act(event, () => call('showFile', here ? here : 'server.properties')) }, 'Show in folder')),
      found.entries.length ? h('ul.people.files', found.entries.map(row)) : h('p.help', 'Empty. Drop files here to add them.'),
      found.more > 0 && h('p.help', `${found.more} more are not shown.`)),
    app.state.server.state !== 'stopped' && h('p.help', 'The server is on. Changes to settings files count after a restart.'));
}
