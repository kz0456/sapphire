'use strict';

// Microsoft sign-in in a small window owned by the launcher, instead of the system browser. The page
// runs sandboxed in its own in-memory session, which is wiped when the window closes, and can only
// navigate to Microsoft's sign-in hosts and the launcher's loopback redirect. Links that leave
// Microsoft's sign-in (terms, help) open in the system browser.

const { randomUUID: random_uuid } = require('node:crypto');

const WIDTH = 480;
const HEIGHT = 640;
// Hosts the sign-in pages navigate between: the authority, personal-account sign-in, sign-up and
// account recovery.
const SIGN_IN_DOMAINS = ['login.microsoftonline.com', 'login.live.com', 'login.microsoft.com', 'account.live.com',
  'signup.live.com', 'account.microsoft.com', 'microsoftonline.com', 'live.com'];

function sign_in_host(url) {
  if (url.protocol !== 'https:' || url.port || url.username || url.password) return false;
  return SIGN_IN_DOMAINS.some((domain) => url.hostname === domain || url.hostname.endsWith(`.${domain}`));
}

function loopback(url) {
  return url.protocol === 'http:' && url.hostname === 'localhost' && /^\d+$/.test(url.port);
}

/** True when the sign-in window may show this address. */
function allowed_navigation(value) {
  let url;
  try {
    url = new URL(value);
  } catch {
    return false;
  }
  return sign_in_host(url) || loopback(url);
}

/**
 * Opens url in a modal window over parent. Resolves once the page starts loading; the window closes
 * when signal aborts (sign-in finished, failed or was canceled). on_closed runs when the player
 * closes it first.
 */
function open_sign_in_window({ BrowserWindow, session, shell, parent, url, signal, icon, title = 'Sign in', on_closed }) {
  const partition = `sign-in-${random_uuid()}`; // no persist: prefix, so nothing reaches the disk
  const browsing = session.fromPartition(partition, { cache: false });
  browsing.setPermissionRequestHandler((_, __, callback) => callback(false));
  browsing.setPermissionCheckHandler(() => false);
  browsing.setUserAgent(browsing.getUserAgent().replace(/\s(?:Electron|Sapphire|sapphire-launcher)\/\S+/gi, ''));
  const bounds = parent && !parent.isDestroyed() && parent.isVisible() ? parent.getBounds() : null;
  const sign_in = new BrowserWindow({
    parent: bounds ? parent : undefined,
    modal: !!bounds,
    width: WIDTH,
    height: HEIGHT,
    ...(bounds
      ? {
          x: Math.round(bounds.x + (bounds.width - WIDTH) / 2),
          y: Math.round(bounds.y + Math.max(0, (bounds.height - HEIGHT) / 2))
        }
      : { center: true }),
    title,
    icon,
    resizable: false,
    minimizable: false,
    maximizable: false,
    fullscreenable: false,
    autoHideMenuBar: true,
    backgroundColor: '#ffffff',
    webPreferences: {
      partition,
      sandbox: true,
      nodeIntegration: false,
      contextIsolation: true,
      webSecurity: true,
      devTools: false,
      spellcheck: false,
      javascript: true
    }
  });
  sign_in.setMenu(null);
  sign_in.on('page-title-updated', (event) => event.preventDefault());
  const contents = sign_in.webContents;
  contents.setWindowOpenHandler(({ url: target }) => {
    try {
      if (new URL(target).protocol === 'https:') void shell.openExternal(target);
    } catch {}
    return { action: 'deny' };
  });
  const guard = (event, target) => {
    if (!allowed_navigation(target)) event.preventDefault();
  };
  contents.on('will-navigate', guard);
  contents.on('will-redirect', guard);
  contents.on('will-frame-navigate', (event) => {
    if (event.isMainFrame && !allowed_navigation(event.url)) event.preventDefault();
  });
  let finished = false;
  const close = () => {
    finished = true;
    if (!sign_in.isDestroyed()) sign_in.destroy();
  };
  if (signal.aborted) close();
  else signal.addEventListener('abort', close, { once: true });
  sign_in.on('closed', () => {
    signal.removeEventListener('abort', close);
    void browsing.clearStorageData().catch(() => {});
    void browsing.clearCache().catch(() => {});
    if (!finished) on_closed?.();
  });
  if (!finished) void sign_in.loadURL(url).catch(() => {});
  return sign_in;
}

module.exports = { open_sign_in_window, allowed_navigation };
