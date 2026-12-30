import { ref } from 'vue';
import words from '../../src/main/words.cjs';

// The page's side of src/main/words.cjs. main.js hands over the words themselves.
export const { sentence, supported, names, locales } = words;
export const language = ref('en');

const table = ref(words.create_words('', () => language.value));

export function use_words(source) {
  table.value = words.create_words(source, () => language.value);
}

/**
 * Returns the text in the launcher's language, with args filled in for its %s.
 */
export function t(text, ...args) {
  return table.value.t(text, ...args);
}

/**
 * Returns a message from the main process in the launcher's language. The message may start in lower case.
 */
export function say(message, code) {
  return sentence(table.value.reason(message, code));
}

/**
 * Returns the words before and after the one %s in text, for a page that shows something of its own there.
 */
export function around(text) {
  return t(text).split('%s');
}

/**
 * Returns a release's date for its version, or the English date it came with.
 */
export function release_date(entry) {
  if (language.value === 'en') return entry.date;
  const [year, month, day] = entry.version.split('.').map((part) => parseInt(part, 10));
  return new Intl.DateTimeFormat(locales[language.value], {
    day: 'numeric', month: 'short', year: 'numeric', timeZone: 'UTC'
  }).format(Date.UTC(year, month - 1, day));
}
