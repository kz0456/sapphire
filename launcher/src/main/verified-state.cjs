'use strict';

// Remembers each client folder whose files were hashed against its runtime contract: every file's
// size, modification time and file id. A later check of an unchanged folder compares those instead
// of hashing hundreds of megabytes again, so starting the launcher or switching versions is instant.
// Check files always hashes.

const fs = require('node:fs/promises');
const path = require('node:path');

const LIMIT = 8; // folders remembered
const PARALLEL = 64;

async function identity(filename) {
  try {
    const stat = await fs.lstat(filename, { bigint: true });
    return stat.isFile() ? `${stat.size}:${stat.mtimeNs}:${stat.ino}` : '';
  } catch {
    return '';
  }
}

async function identities(root, names) {
  const result = new Array(names.length);
  let next = 0;
  const worker = async () => {
    while (next < names.length) {
      const index = next++;
      result[index] = await identity(path.join(root, ...names[index].split('/')));
    }
  };
  await Promise.all(Array.from({ length: Math.min(PARALLEL, names.length) }, worker));
  return result;
}

function create_verified_state(filename) {
  let entries = null;
  let writing = Promise.resolve();

  async function load() {
    if (entries) return entries;
    try {
      const value = JSON.parse(await fs.readFile(filename, 'utf8'));
      entries = value && value.schema === 1 && Array.isArray(value.folders) ? value.folders : [];
    } catch {
      entries = [];
    }
    return entries;
  }

  function save() {
    const data = JSON.stringify({ schema: 1, folders: entries });
    writing = writing
      .catch(() => {})
      .then(async () => {
        await fs.mkdir(path.dirname(filename), { recursive: true });
        await fs.writeFile(`${filename}.tmp`, data);
        await fs.rename(`${filename}.tmp`, filename);
      })
      .catch(() => {});
    return writing;
  }

  /** Identities of the folder's files, taken before they are hashed. */
  function snapshot(root, names) {
    return identities(root, names);
  }

  /** The files hashed correctly; snapshot is what they were before hashing started. */
  async function remember(root, contract_hash, names, before) {
    if (before.some((value) => !value)) return;
    const list = await load();
    const files = Object.fromEntries(names.map((name, index) => [name, before[index]]));
    entries = [{ root, contract_hash, files }, ...list.filter((entry) => entry.root !== root)].slice(0, LIMIT);
    await save();
  }

  /** True when every named file is exactly as it was when this contract last verified. */
  async function unchanged(root, contract_hash, names) {
    const entry = (await load()).find((item) => item.root === root);
    if (!entry || entry.contract_hash !== contract_hash || !entry.files) return false;
    const now = await identities(root, names);
    return names.every((name, index) => now[index] && entry.files[name] === now[index]);
  }

  async function forget(root) {
    const list = await load();
    if (!list.some((entry) => entry.root === root)) return;
    entries = list.filter((entry) => entry.root !== root);
    await save();
  }

  async function clear() {
    await writing;
    entries = [];
  }

  return { snapshot, remember, unchanged, forget, clear, flush: () => writing };
}

module.exports = { create_verified_state };
