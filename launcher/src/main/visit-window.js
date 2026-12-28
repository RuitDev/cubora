'use strict';

/*
 * The window for a server of somebody else, once its owner has said yes. It shows the page of phone control, exactly as
 * a phone would: what comes from the other launcher runs in that page's sandbox and never reaches this launcher. Each
 * server has a storage of its own, where the page keeps its key.
 */

const { BrowserWindow, session, shell } = require('electron');
const path = require('node:path');
const sources = require('./core/sources');

const KEPT = 'localStorage.getItem("cubora-computers")';
const LOOK_MS = 1000;

const partition = (id) => `persist:visit-${id}`;
const isOurs = (url) => {
  const { origin, pathname } = new URL(sources.phoneApp);
  try {
    const asked = new URL(url);
    return asked.origin === origin && asked.pathname.startsWith(pathname);
  } catch {
    return false;
  }
};

class VisitWindows {
  /** @param {{ visits: object, version: string, links: string[] }} options `links`: the pages it may open in the browser */
  constructor({ visits, version, links }) {
    Object.assign(this, { visits, version, links });
    this.windows = new Map();
  }

  async open(id) {
    const { name } = this.visits.find(id);
    const there = this.windows.get(id);
    if (there) {
      if (there.isMinimized()) there.restore();
      there.focus();
      return;
    }
    const own = session.fromPartition(partition(id));
    own.setUserAgent(`${own.getUserAgent()} CuboraLauncher/${this.version}`);
    own.setSpellCheckerEnabled(false);
    own.setPermissionRequestHandler((_, permission, answer) => answer(permission === 'clipboard-sanitized-write'));
    own.setPermissionCheckHandler((_, permission) => permission === 'clipboard-sanitized-write');
    own.on('will-download', (event) => event.preventDefault());
    const window = new BrowserWindow({
      width: 480, height: 860, minWidth: 360, minHeight: 560, backgroundColor: '#14181a', title: name, icon: path.join(__dirname, '..', 'renderer', 'icon.png'),
      webPreferences: { session: own, contextIsolation: true, sandbox: true, nodeIntegration: false, spellcheck: false },
    });
    this.windows.set(id, window);
    window.on('page-title-updated', (event) => event.preventDefault());
    window.webContents.setWindowOpenHandler(({ url }) => {
      if (this.links.includes(url)) shell.openExternal(url);
      return { action: 'deny' };
    });
    window.webContents.on('will-navigate', (event, url) => { if (!isOurs(url)) event.preventDefault(); });
    window.on('closed', () => {
      this.windows.delete(id);
      clearInterval(window.looking);
    });
    await window.loadURL(sources.phoneApp).catch(() => {}); // it then shows Chromium's own page about the connection
    if (window.isDestroyed()) return;
    const paired = async () => (window.isDestroyed() ? false : JSON.parse(await window.webContents.executeJavaScript(KEPT).catch(() => null) || '[]').length > 0);
    const link = this.visits.link(id);
    if (!link) return;
    if (await paired()) { this.visits.used(id); return; }
    if (window.isDestroyed()) return;
    window.loadURL(link).catch(() => {});
    // The invitation works once, so it is kept until the page has its key.
    window.looking = setInterval(async () => {
      if (!(await paired())) return;
      clearInterval(window.looking);
      this.visits.used(id);
    }, LOOK_MS);
  }

  /** Takes a server off the list, with the key to it. */
  async forget(id) {
    this.windows.get(id)?.destroy();
    await session.fromPartition(partition(id)).clearStorageData();
    this.visits.forget(id);
  }

  close() {
    for (const window of this.windows.values()) window.destroy();
  }
}

module.exports = { VisitWindows };
