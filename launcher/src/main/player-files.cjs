'use strict';

// Sapphire's game folders share the player's own Minecraft files: resource packs come from
// .minecraft/resourcepacks, and a new game folder starts from the player's vanilla settings and
// server list. Both launch routes (Sapphire and the Minecraft launcher) use these game folders.

const fs = require('node:fs/promises');
const path = require('node:path');
const { createHash: create_hash } = require('node:crypto');

// Copied once into a game folder that has no settings yet; never over a file already there.
const imported_files = Object.freeze(['options.txt', 'servers.dat']);
const import_marker = 'sapphire-imported.json';
const shared_config = Object.freeze([
  'sui.json', 'sui/selected-profile.json', 'sui/hold-keys.json', 'sui/glint-key.txt',
  'sui/instant-replay-key.txt', 'sapphire-soundtweaks.txt'
]);
const shared_options = new Set([
  'invertYMouse', 'mouseSensitivity', 'fov', 'gamma', 'saturation', 'renderDistance', 'guiScale',
  'particles', 'bobView', 'anaglyph3d', 'maxFps', 'fancyGraphics', 'ao', 'resourcePacks',
  'lastServer', 'lang', 'chatVisibility', 'chatColors', 'chatLinks', 'chatLinksPrompt',
  'chatOpacity', 'chatHeightFocused', 'chatHeightUnfocused', 'chatScale', 'chatWidth',
  'useVbo', 'enableVsync', 'touchscreen', 'overrideWidth', 'overrideHeight', 'heldItemTooltips',
  'mipmapLevels', 'forceUnicodeFont', 'pauseOnLostFocus'
]);

function settings_hash(value) {
  return create_hash('sha256').update(value).digest('hex');
}

// from and files stay as they were when they are null.
async function mark_import(game, from, files, options) {
  const file = path.join(game, import_marker);
  let saved = {};
  if (!from) {
    try {
      saved = JSON.parse(await fs.readFile(file, 'utf8'));
    } catch {}
  }
  await fs.writeFile(file, JSON.stringify({
    schema: 1, from: from || saved.from || '', files: files || saved.files || ['options.txt'],
    optionsHash: settings_hash(options)
  }, null, 2) + '\n');
}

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

async function same_folder(link, target) {
  try {
    const [a, b] = await Promise.all([fs.realpath(link), fs.realpath(target)]);
    return a.toLowerCase() === b.toLowerCase();
  } catch {
    return false;
  }
}

async function move(from, to) {
  try {
    await fs.rename(from, to);
  } catch (error) {
    if (error.code !== 'EXDEV') throw error;
    await fs.cp(from, to, { recursive: true, errorOnExist: true, force: false });
    await fs.rm(from, { recursive: true, force: true });
  }
}

async function copy_missing(source, target) {
  if ((await kind(source)) !== 'file' || (await kind(target))) return false;
  await fs.mkdir(path.dirname(target), { recursive: true });
  try {
    await fs.copyFile(source, target, fs.constants.COPYFILE_EXCL);
    return true;
  } catch (error) {
    if (error.code === 'EEXIST') return false;
    throw error;
  }
}

async function copy_sapphire_config(game, peer) {
  const here = path.join(game, 'config');
  const other = path.join(peer, 'config');
  const destination = await kind(here);
  if ((destination && destination !== 'directory') || (await kind(other)) !== 'directory') return;
  for (const name of ['sui.json', 'sui/selected-profile.json'])
    if ((await kind(path.join(here, name))) || (await kind(path.join(here, legacy_name(name))))) return;
  // A folder the newer game has not opened yet still has the settings under their old names.
  const source = async name => (await kind(path.join(other, name))) ? path.join(other, name) : path.join(other, legacy_name(name));
  for (const folder of ['sui/profiles', 'sui/style-presets']) {
    const from = await source(folder);
    if ((await kind(from)) !== 'directory') continue;
    for (const name of await fs.readdir(from)) {
      if (name.toLowerCase().endsWith('.json'))
        await copy_missing(path.join(from, name), path.join(here, folder, name));
    }
  }
  for (const file of shared_config) await copy_missing(await source(file), path.join(here, file));
}

// The game's settings used to be saved under an older name; the game renames them on start.
const legacy_prefix = String.fromCharCode(99, 98, 117, 105);
function legacy_name(name) {
  return name.replace(/^sui(?=[./])/, legacy_prefix);
}

async function import_from_sapphire(game, peer, { warmup = false } = {}) {
  if (await game_has_run(game)) return;
  // Mods save independently of options.txt. Seed the profile on first play so an earlier
  // optimization cannot leave a stale copy that looks like the player's own settings.
  if (!warmup) await copy_sapphire_config(game, peer);
  if (!(await game_has_run(peer))) return;
  await copy_missing(path.join(peer, 'servers.dat'), path.join(game, 'servers.dat'));
  const source = await fs.readFile(path.join(peer, 'options.txt'), 'utf8');
  const options = source.split(/\r?\n/).filter((line) => {
    const key = line.slice(0, line.indexOf(':'));
    return shared_options.has(key) || /^(?:key_|soundCategory_)/.test(key);
  });
  if (options.length === 0) return;
  const target = path.join(game, 'options.txt');
  const existing = await kind(target);
  if (existing && (existing !== 'file' || !(await kind(path.join(game, import_marker))))) return;
  await fs.mkdir(game, { recursive: true });
  const text = options.join('\n') + '\n';
  await fs.writeFile(target, text, { flag: existing ? 'w' : 'wx' });
  await mark_import(game, peer, ['options.txt'], text);
}

/**
 * Points game_directory/resourcepacks at minecraft_directory/resourcepacks. Packs already in the
 * game folder move there first; one whose name is taken stays in resourcepacks.sapphire-old.
 * Without a .minecraft folder the game keeps its own. Returns what it did.
 */
async function link_resource_packs(game_directory, minecraft_directory) {
  if (!minecraft_directory || (await kind(minecraft_directory)) !== 'directory') return 'own';
  const target = path.join(minecraft_directory, 'resourcepacks');
  const link = path.join(game_directory, 'resourcepacks');
  await fs.mkdir(target, { recursive: true });
  await fs.mkdir(game_directory, { recursive: true });
  const found = await kind(link);
  if (found === 'link') {
    if (await same_folder(link, target)) return 'linked';
    await fs.rm(link, { force: true });
  } else if (found === 'directory') {
    for (const name of await fs.readdir(link))
      if (!(await kind(path.join(target, name)))) await move(path.join(link, name), path.join(target, name));
    if ((await fs.readdir(link)).length) {
      let aside = `${link}.sapphire-old`;
      for (let index = 2; await kind(aside); index += 1) aside = `${link}.sapphire-old-${index}`;
      await fs.rename(link, aside);
    } else await fs.rmdir(link);
  } else if (found) return 'own';
  await fs.symlink(target, link, 'junction');
  return 'linked';
}

/**
 * A game folder without settings gets the player's vanilla settings and server list. Returns the
 * names copied.
 */
async function import_settings(game_directory, minecraft_directory) {
  if (!minecraft_directory || (await kind(path.join(game_directory, 'options.txt')))) return [];
  const copied = [];
  await fs.mkdir(game_directory, { recursive: true });
  for (const name of imported_files) {
    const source = path.join(minecraft_directory, name);
    if (await copy_missing(source, path.join(game_directory, name))) copied.push(name);
  }
  if (copied.includes('options.txt'))
    await mark_import(game_directory, minecraft_directory, copied, await fs.readFile(path.join(game_directory, 'options.txt')));
  return copied;
}

/** True when the game itself has written settings here, rather than Sapphire copying them in. */
async function game_has_run(game_directory) {
  const options = path.join(game_directory, 'options.txt');
  if ((await kind(options)) !== 'file') return false;
  try {
    const file = path.join(game_directory, import_marker);
    const saved = JSON.parse(await fs.readFile(file, 'utf8'));
    if (saved.optionsHash && settings_hash(await fs.readFile(options)) !== saved.optionsHash) return true;
    return (await fs.stat(options)).mtimeMs > (await fs.stat(file)).mtimeMs + 1000;
  } catch {
    return true;
  }
}

async function delete_game_files(user_data) {
  const root = await fs.realpath(user_data);
  if (root === path.parse(root).root) throw new Error('Sapphire data cannot use the root of a drive.');
  const runtime = path.join(root, 'runtime');
  const managed_runtime = await kind(runtime);
  if (managed_runtime && managed_runtime !== 'directory')
    throw new Error('The downloaded game folder must be inside the launcher folder.');
  const folders = [path.join(root, 'game'), path.join(root, 'warmup'),
    ...['builds', 'objects', 'manifests'].map((name) => path.join(runtime, name))];
  const deleted = await Promise.allSettled([
    ...folders.map((folder) => fs.rm(folder, { recursive: true, force: true, maxRetries: 3 })),
    ...['verified.json', 'verified.json.tmp'].map((name) => fs.rm(path.join(runtime, name), { force: true }))
  ]);
  const failure = deleted.find((result) => result.status === 'rejected');
  if (failure) throw failure.reason;
}

module.exports = { link_resource_packs, import_settings, import_from_sapphire, game_has_run, delete_game_files, mark_import,
  imported_files, import_marker };
