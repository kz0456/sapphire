'use strict';

const fs = require('node:fs/promises');
const path = require('node:path');
const { languages } = require('./words.cjs');
const versions = Object.freeze(['1.7.10', '1.8.9']);
const defaults = Object.freeze({
  version: '1.7.10',
  ram: 4096,
  preallocate: false,
  width: 960,
  height: 540,
  fullscreen: false,
  header: 'center',
  theme: 'dark',
  // The launcher's and the game's language: system follows Windows.
  language: 'system',
  launchAction: 'hide',
  closeAction: 'hide',
  advanced: false,
  // The first-run checklist on Home is finished. The main process sets it, once.
  setupDone: false,
  runtimeRoots: Object.freeze({ '1.7.10': '', '1.8.9': '' }),
  // Marks which one-time migrations a saved file has been through.
  settingsVersion: 3
});

function migrate_saved(value) {
  if (!value || typeof value !== 'object' || Array.isArray(value))
    return { value, migrated: false };
  const unmarked = !Object.hasOwn(value, 'settingsVersion');
  if (!unmarked && ![1, 2].includes(value.settingsVersion)) return { value, migrated: false };
  const next = { ...value, settingsVersion: defaults.settingsVersion };
  // Only unmarked files predate the window size change.
  if (unmarked && next.width === 1280 && next.height === 720) {
    next.width = defaults.width;
    next.height = defaults.height;
  }
  // Drop the old selector only on disk. New settings cannot specify a renderer.
  if (['opengl', 'vulkan'].includes(next.renderer)) delete next.renderer;
  return { value: next, migrated: true };
}

function validate_runtime_folder(folder) {
  if (typeof folder !== 'string') throw new Error('invalid runtime folder setting.');
  if (folder && (!path.isAbsolute(folder) || folder.includes('\0')))
    throw new Error('the runtime folder must be an absolute path.');
}

function validate_preferences(value, base = defaults) {
  if (!value || typeof value !== 'object' || Array.isArray(value))
    throw new Error('settings must be an object.');
  const result = {
    ...base,
    runtimeRoots: { ...base.runtimeRoots }
  };
  for (const [key, item] of Object.entries(value)) {
    if (!Object.hasOwn(defaults, key)) throw new Error(`unknown setting: ${key}.`);
    if (key === 'runtimeRoots') {
      if (!item || typeof item !== 'object' || Array.isArray(item))
        throw new Error('invalid runtime folders.');
      for (const [version, folder] of Object.entries(item)) {
        if (!versions.includes(version)) throw new Error('invalid runtime folder setting.');
        validate_runtime_folder(folder);
        result.runtimeRoots[version] = folder;
      }
      continue;
    }
    if (typeof item !== typeof defaults[key]) throw new Error(`invalid setting: ${key}.`);
    result[key] = item;
  }
  for (const [key, options] of Object.entries({
    version: versions,
    header: ['left', 'center'],
    theme: ['dark', 'light', 'system'],
    language: ['system', ...languages],
    launchAction: ['keep', 'minimize', 'hide'],
    closeAction: ['close', 'hide']
  })) {
    if (!options.includes(result[key])) throw new Error(`invalid setting: ${key}.`);
  }
  for (const [key, min, max] of [
    ['settingsVersion', 1, defaults.settingsVersion],
    ['ram', 2048, 32768],
    ['width', 640, 7680],
    ['height', 480, 4320]
  ]) {
    if (!Number.isInteger(result[key]) || result[key] < min || result[key] > max)
      throw new Error(`${key} must be between ${min} and ${max}.`);
  }
  return result;
}

async function read_preferences(user_data, read_runtime_version, downloads = false) {
  try {
    const { value, migrated } = migrate_saved(
      JSON.parse(await fs.readFile(path.join(user_data, 'launcher/settings.json'), 'utf8'))
    );
    let settings;
    if (!value || !Object.hasOwn(value, 'runtimeRoot')) settings = validate_preferences(value);
    else {
      const { runtimeRoot, ...remaining } = value;
      validate_runtime_folder(runtimeRoot);
      settings = validate_preferences(remaining);
      const version = runtimeRoot && read_runtime_version
        ? await read_runtime_version(runtimeRoot).catch(() => settings.version)
        : settings.version;
      if (!settings.runtimeRoots[version]) settings.runtimeRoots[version] = runtimeRoot;
    }
    let changed = migrated;
    if (downloads && read_runtime_version) {
      for (const version of versions) {
        const folder = settings.runtimeRoots[version];
        if (!folder) continue;
        const obsolete = await read_runtime_version(folder).then(() => false, error => error.code === 'legacy-forge');
        if (obsolete) {
          settings.runtimeRoots[version] = '';
          changed = true;
        }
      }
    }
    return changed ? await write_preferences(user_data, settings) : settings;
  } catch (error) {
    if (error.code === 'ENOENT') return validate_preferences({});
    throw new Error(`cannot read Sapphire settings: ${error.message}`);
  }
}

async function write_preferences(user_data, value) {
  const settings = validate_preferences(value);
  const dir = path.join(user_data, 'launcher');
  await fs.mkdir(dir, {
    recursive: true
  });
  const target = path.join(dir, 'settings.json');
  const temporary = path.join(dir, 'settings.next.json');
  await fs.writeFile(temporary, JSON.stringify(settings, null, 2) + '\n', {
    mode: 0o600
  });
  await fs.rename(temporary, target);
  return settings;
}

module.exports = {
  defaults,
  versions,
  validatePreferences: validate_preferences,
  readPreferences: read_preferences,
  writePreferences: write_preferences
};
