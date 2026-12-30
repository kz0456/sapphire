'use strict';

// Launchers before 0.1.6 could install Sapphire into the official Minecraft launcher's folder. This
// removes that install once, and only what those launchers wrote there:
//   launcher_profiles.json, launcher_profiles_microsoft_store.json   the entries sapphire-<version>
//     (both files are copied to <user data>/minecraft-launcher-backup first; every other entry and
//     field stays), and the .sapphire-backup / .sapphire-next files written beside them
//   versions/<version>-Sapphire                 when its receipt (sapphire-install.json) or its version
//                                               file shows Sapphire wrote it
//   libraries/sapphire, libraries/sapphireclient, libraries/.sapphire
//   <user data>/game/<version>/sapphire-runtime  the link into Sapphire's client files
// A failed step (a file held open, the Minecraft launcher open) is tried again at the next start.

const fs = require('node:fs/promises');
const path = require('node:path');
const { execFile } = require('node:child_process');
const { versions } = require('./preferences.cjs');
const { knot_client } = require('./runtime.cjs');

const profile_files = Object.freeze(['launcher_profiles.json', 'launcher_profiles_microsoft_store.json']);
const library_folders = Object.freeze(['sapphire', 'sapphireclient', '.sapphire']);
const runtime_link = 'sapphire-runtime';
const receipt_name = 'sapphire-install.json';
const marker_name = 'minecraft-launcher-removed.json';
const backup_folder = 'minecraft-launcher-backup';

const version_id = (version) => `${version}-Sapphire`;
const profile_key = (version) => `sapphire-${version}`;

async function kind(filename) {
  try {
    const stat = await fs.lstat(filename);
    if (stat.isSymbolicLink()) return 'link';
    return stat.isDirectory() ? 'directory' : stat.isFile() ? 'file' : 'other';
  } catch (error) {
    if (error.code === 'ENOENT') return '';
    throw error;
  }
}

async function read_json(filename) {
  try {
    return JSON.parse((await fs.readFile(filename, 'utf8')).replace(/^﻿/, ''));
  } catch {
    return null;
  }
}

// Sapphire's version folders carry its receipt; a folder from before the receipt still has Sapphire's
// own version file, whose libraries all sit in Sapphire's library folders.
async function sapphire_version(folder, id) {
  const receipt = await read_json(path.join(folder, receipt_name));
  if (receipt?.product === 'Sapphire' && receipt.schema === 1) return true;
  const value = await read_json(path.join(folder, `${id}.json`));
  return (
    value?.id === id &&
    value.mainClass === knot_client &&
    Array.isArray(value.libraries) &&
    value.libraries.length > 0 &&
    value.libraries.every((item) => library_folders.includes(String(item?.name).split(/[.:]/)[0]) ||
      String(item?.name).startsWith('.sapphire'))
  );
}

function official_launcher_running() {
  const system_root = process.env.SystemRoot;
  if (process.platform !== 'win32' || !system_root || !path.win32.isAbsolute(system_root))
    return Promise.resolve(false);
  return new Promise((resolve) => {
    execFile(
      path.join(system_root, 'System32', 'tasklist.exe'),
      ['/FO', 'CSV', '/NH'],
      { windowsHide: true, timeout: 10000 },
      (error, stdout) => resolve(!error && /^"(?:MinecraftLauncher|Minecraft)\.exe"/im.test(String(stdout || '')))
    );
  });
}

async function write_file(filename, data) {
  const temporary = `${filename}.sapphire-next`;
  await fs.writeFile(temporary, data);
  await fs.rename(temporary, filename);
}

// Returns what was removed, or { skipped } when nothing was done this time.
async function remove_launcher_install({
  minecraft,
  user_data,
  game_directories = [],
  launcher_running = official_launcher_running,
  now = Date.now()
}) {
  const marker = path.join(user_data, marker_name);
  if (await kind(marker)) return { skipped: 'done' };
  // An isolated run without its own copy of the folder never looks at the player's.
  if (!minecraft || !path.isAbsolute(minecraft)) return { skipped: 'no-folder' };
  const removed = { profiles: [], files: [], versions: [], libraries: [], links: [], backup: '' };
  const failed = [];
  const attempt = async (what, callback) => {
    try {
      await callback();
    } catch (error) {
      failed.push(`${what}: ${error.code || error.message}`);
    }
  };

  for (const game_directory of game_directories) {
    const link = path.join(game_directory, runtime_link);
    if ((await kind(link)) === 'link')
      await attempt(link, async () => {
        await fs.unlink(link);
        removed.links.push(link);
      });
  }

  if ((await kind(minecraft)) === 'directory') {
    const lists = [];
    for (const name of profile_files) if ((await kind(path.join(minecraft, name))) === 'file') lists.push(name);
    // The official launcher rewrites its profile lists when it closes, which would undo the change.
    if (lists.length && (await launcher_running())) return { skipped: 'launcher-open' };
    for (const name of lists) {
      const filename = path.join(minecraft, name);
      await attempt(name, async () => {
        const before = await fs.readFile(filename, 'utf8');
        let value;
        try {
          value = JSON.parse(before.replace(/^﻿/, ''));
        } catch {
          return; // Not a file Sapphire can read: left exactly as it is.
        }
        const profiles = value?.profiles;
        if (!profiles || typeof profiles !== 'object' || Array.isArray(profiles)) return;
        const keys = versions.map(profile_key).filter((key) => Object.hasOwn(profiles, key));
        if (!keys.length) return;
        if (!removed.backup) {
          removed.backup = path.join(user_data, backup_folder, new Date(now).toISOString().replace(/[:.]/g, '-'));
          await fs.mkdir(removed.backup, { recursive: true });
        }
        await fs.writeFile(path.join(removed.backup, name), before);
        for (const key of keys) delete profiles[key];
        await write_file(filename, JSON.stringify(value, null, 2) + '\n');
        removed.profiles.push(...keys.map((key) => `${name}:${key}`));
      });
    }
    for (const name of profile_files)
      for (const suffix of ['.sapphire-backup', '.sapphire-next']) {
        const filename = path.join(minecraft, name + suffix);
        if ((await kind(filename)) === 'file')
          await attempt(filename, async () => {
            await fs.rm(filename);
            removed.files.push(filename);
          });
      }
    for (const version of versions) {
      const id = version_id(version);
      const folder = path.join(minecraft, 'versions', id);
      if ((await kind(folder)) === 'directory' && (await sapphire_version(folder, id)))
        await attempt(folder, async () => {
          await fs.rm(folder, { recursive: true });
          removed.versions.push(id);
        });
    }
    for (const name of library_folders) {
      const folder = path.join(minecraft, 'libraries', name);
      if ((await kind(folder)) === 'directory')
        await attempt(folder, async () => {
          await fs.rm(folder, { recursive: true });
          removed.libraries.push(name);
        });
    }
  }

  if (failed.length) return { ...removed, failed };
  await fs.mkdir(user_data, { recursive: true });
  await fs.writeFile(marker, JSON.stringify({ schema: 1, removedAt: new Date(now).toISOString(), ...removed }, null, 2) + '\n');
  return removed;
}

module.exports = { remove_launcher_install, profile_files, library_folders, marker_name };
