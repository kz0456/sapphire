'use strict';

const { randomUUID: random_uuid } = require('node:crypto');
const { createInterface: read_lines } = require('node:readline');
const { launch_identity } = require('./account-profile.cjs');
const { auth_failure } = require('./auth-error.cjs');

// Only the spawned game's stdin receives identities. Its stdout also carries ordinary
// game logs, so accept commands only with the random prefix sent over the private pipe.
// 'add-link' adds an account by device code: the game shows the code it receives and asks for
// 'link-open', which copies the code and opens Microsoft's page through open_link.
function create_account_bridge(game, accounts, version, mode, cached_head, open_link) {
  const channel = random_uuid();
  const prefix = `sapphire-accounts:${channel} `;
  const lines = read_lines({ input: game.stdout, crlfDelay: Infinity });
  let busy = false;
  let closed = false;
  let link = null;

  function list() {
    const { selected, profiles } = accounts.summary();
    const available = profiles.filter(({ kind }) => mode === 'profile' || kind === mode);
    return {
      selected,
      canAdd: mode === 'profile' || mode === 'microsoft',
      accounts: available.map(({ id, name, uuid, kind }) => {
        const head = kind === 'microsoft' && cached_head?.(uuid);
        return head ? { id, name, head } : { id, name };
      })
    };
  }

  function send(value) {
    if (!closed && game.stdin.writable) game.stdin.write(JSON.stringify(value) + '\n');
  }

  function close() {
    if (closed) return;
    closed = true;
    if (busy) accounts.cancel();
    lines.close();
    game.stdout.resume();
    game.stdin.end();
    game.stdout.unref?.();
    game.stdin.unref?.();
  }

  async function request(id) {
    if (closed) return;
    if (id === 'cancel') {
      if (busy) accounts.cancel();
      return;
    }
    if (id === 'link-open') {
      if (busy && link) open_link?.(link);
      return;
    }
    if (busy) return;
    const offered = list();
    const adding = id === 'add' || id === 'add-link';
    if (adding ? !offered.canAdd : id === offered.selected || !offered.accounts.some(a => a.id === id)) {
      send({ error: 'profile-missing' });
      return;
    }
    busy = true;
    try {
      const session = await accounts.launch_session(
        adding ? 'add' : id,
        id === 'add-link'
          ? {
              on_code(value) {
                link = value;
                send({ link: { code: value.code, uri: value.uri, expiresIn: value.expires_at - Date.now(), qr: value.qr } });
              }
            }
          : null
      );
      if (closed) return;
      const identity = launch_identity(session, version, mode);
      send({ ...list(), identity });
    } catch (error) {
      send({ error: auth_failure(error).code });
    } finally {
      busy = false;
      link = null;
    }
  }

  game.stdin.on('error', close);
  game.stdout.on('error', close);
  lines.on('error', close);
  lines.on('close', close);
  lines.on('line', line => {
    if (line.startsWith(prefix)) void request(line.slice(prefix.length)).catch(close);
  });
  send({ ...list(), channel });
  return { close };
}

module.exports = { create_account_bridge };
