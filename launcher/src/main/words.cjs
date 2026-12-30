'use strict';

// Also used by the renderer, so no Node APIs here.

const languages = Object.freeze(['en', 'es', 'fr', 'pl', 'ja', 'ko', 'zh']);
const names = Object.freeze({
  en: 'English', es: 'Español', fr: 'Français', pl: 'Polski', ja: '日本語', ko: '한국어', zh: '简体中文'
});
const locales = Object.freeze({
  en: 'en-US', es: 'es-ES', fr: 'fr-FR', pl: 'pl-PL', ja: 'ja-JP', ko: 'ko-KR', zh: 'zh-CN'
});

function sentence(value = '') {
  return value.replace(/(^|[.!?]\s+)([a-z])/g, (_, prefix, letter) => prefix + letter.toUpperCase());
}

/** Falls back to English. */
function supported(tag) {
  const parts = String(tag || '').toLowerCase().split(/[-_]/);
  // Traditional Chinese readers get English rather than Simplified.
  if (parts[0] === 'zh' && parts.some((part) => ['hant', 'tw', 'hk', 'mo'].includes(part))) return 'en';
  return languages.includes(parts[0]) ? parts[0] : 'en';
}

function fill(text, args) {
  let index = 0;
  return text.replace(/%s/g, (all) => index < args.length ? String(args[index++]) : all);
}

function parse(source) {
  const rows = new Map();
  const patterns = [];
  for (const line of source.split(/\r?\n/)) {
    if (!line.trim() || line.startsWith('#')) continue;
    const cells = line.split('|').map((cell) => cell.trim().replaceAll('~', '\u00a0'));
    rows.set(cells[0], cells);
    if (cells[0].includes('%s'))
      patterns.push([new RegExp('^' + cells[0].split('%s')
        .map((part) => part.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')).join('(.+?)') + '$', 's'), cells]);
  }
  // longest first, so the closest match wins
  patterns.sort((a, b) => b[1][0].length - a[1][0].length);
  return { rows, patterns };
}

function create_words(source, language) {
  const { rows, patterns } = parse(source);

  function find(text) {
    const cells = rows.get(text);
    if (cells) return { cells, args: [] };
    for (const [pattern, row] of patterns) {
      const match = pattern.exec(text);
      if (match) return { cells: row, args: match.slice(1) };
    }
    return null;
  }

  /** Falls back to the English text. */
  function t(text, ...args) {
    if (!text) return text;
    const column = languages.indexOf(language());
    if (column <= 0) return fill(text, args);
    const found = find(text) || find(sentence(text));
    if (!found?.cells[column]) return fill(text, args);
    const values = args.length ? args : found.args.map((value) =>
      /^\d{1,3}(,\d{3})+$/.test(value) ? Number(value.replaceAll(',', '')).toLocaleString(locales[language()]) : t(value));
    return fill(found.cells[column], values);
  }

  /** Translates an error. Technical ones without a translation get a general message. */
  function reason(message, code) {
    const technical = ['invalid-contract', 'unsafe-path', 'invalid-file', 'unsupported-platform', 'platform-mismatch',
      'unsupported-placeholder'].includes(code);
    return technical && language() !== 'en' && !find(sentence(message))
      ? t('This folder is not a working Sapphire client.') : t(message);
  }

  return { t, reason };
}

module.exports = { create_words, sentence, supported, languages, names, locales };
