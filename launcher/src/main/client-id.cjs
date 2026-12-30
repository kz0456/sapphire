'use strict';

const fs = require('node:fs/promises');
const path = require('node:path');
const { randomUUID: random_uuid } = require('node:crypto');

const ID = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;

// This launcher's ID, made the first time the player copies it from About and kept from then on.
// The game gets it too, for features approved per launcher.
function create_client_id({ root }) {
  const filename = path.join(root, 'client-id');
  let making = null;

  async function read() {
    try {
      const id = (await fs.readFile(filename, 'utf8')).trim();
      return ID.test(id) ? id : '';
    } catch (error) {
      if (error.code === 'ENOENT') return '';
      throw error;
    }
  }

  async function make() {
    const saved = await read();
    if (saved) return saved;
    const id = random_uuid();
    await fs.writeFile(filename, id + '\n', { mode: 0o600 });
    return id;
  }

  return {
    // The ID if there is one, else ''.
    saved: () => read().catch(() => ''),
    get() {
      making ||= make().finally(() => { making = null; });
      return making;
    }
  };
}

module.exports = { create_client_id };
