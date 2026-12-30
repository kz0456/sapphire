'use strict';

// Sets the game's own language from the launcher's. The launcher only steps in when the player has
// not chosen in the game: once a choice is written, a language picked in the game stays.

const fs = require('node:fs/promises');
const path = require('node:path');
const { supported } = require('./words.cjs');
const { game_has_run, mark_import } = require('./player-files.cjs');

const marker = 'sapphire-language.json';
const own_spanish = ['AR', 'UY', 'VE'];
const latin_spanish = ['419', 'BO', 'CL', 'CO', 'CR', 'CU', 'DO', 'EC', 'GT', 'HN', 'MX', 'NI', 'PA', 'PE', 'PR', 'PY',
  'SV', 'US'];

/** Minecraft's code for a language, with the player's region where Minecraft has it. */
function game_code(language, system = '') {
  const same = supported(system) === language;
  const region = same ? system.toUpperCase().split(/[-_]/).slice(1).find((part) => /^([A-Z]{2}|\d{3})$/.test(part)) : '';
  if (language === 'es') {
    if (own_spanish.includes(region)) return `es_${region}`;
    return latin_spanish.includes(region) ? 'es_MX' : 'es_ES';
  }
  if (language === 'fr') return region === 'CA' ? 'fr_CA' : 'fr_FR';
  return { pl: 'pl_PL', ja: 'ja_JP', ko: 'ko_KR', zh: 'zh_CN' }[language] || 'en_US';
}

// Newer Minecraft versions write es_es; these versions only know es_ES.
function normal_code(value = '') {
  return value.trim().replace(/^([a-z]{2,3})_([a-z]{2})$/i, (_, name, region) => `${name.toLowerCase()}_${region.toUpperCase()}`);
}

async function read_or(filename, fallback) {
  try {
    return await fs.readFile(filename, 'utf8');
  } catch (error) {
    if (error.code === 'ENOENT') return fallback;
    throw error;
  }
}

/**
 * choice: the launcher's setting, 'system' or a language. system: the Windows language tag.
 * A choice made in the launcher since the last start is always written. Otherwise the game is only
 * moved off its English default, once.
 */
async function set_game_language(game, choice, system = '') {
  const file = path.join(game, 'options.txt');
  const before = await read_or(file, null);
  let saved = null;
  try {
    saved = JSON.parse(await read_or(path.join(game, marker), 'null'));
  } catch {}
  const wanted = game_code(choice === 'system' ? supported(system) : choice, system);
  const row = /^lang:(.*)$/m.exec(before || '');
  const current = normal_code(row?.[1]);
  const chosen = saved ? saved.choice !== choice : choice !== 'system';
  const moved = !saved || saved.lang !== wanted;
  let next = current;
  if (chosen) {
    // Keep a regional variant of the language the player already has.
    if (!current || current.slice(0, 2) !== wanted.slice(0, 2)) next = wanted;
  } else if (moved && wanted !== 'en_US' && (!current || current === 'en_US')) next = wanted;
  if (next && next !== (row?.[1] || '').trim() && !(before === null && next === 'en_US')) {
    const played = await game_has_run(game);
    const line = `lang:${next}`;
    const text = row ? before.replace(/^lang:.*$/m, line)
      : (before && !before.endsWith('\n') ? before + '\n' : before || '') + line + '\n';
    await fs.mkdir(game, { recursive: true });
    await fs.writeFile(file, text);
    // Settings Sapphire copied in still count as copied, not as the game's own.
    if (!played) await mark_import(game, null, null, text);
  }
  await fs.mkdir(game, { recursive: true });
  if (saved?.choice !== choice || saved?.lang !== wanted)
    await fs.writeFile(path.join(game, marker), JSON.stringify({ schema: 1, choice, lang: wanted }) + '\n');
}

module.exports = { set_game_language, game_code };
