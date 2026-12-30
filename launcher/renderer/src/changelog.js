// Installed launchers and Windows compare three numbers. The player-facing name
// keeps month and day separate. The first release on each date omits revision 0.
const NUMERIC = /^\d+\.\d+\.\d+$/;
const DATED = /^([1-9]\d{3})\.(\d\d)\.(\d\d)(?:\.([1-9]\d{0,4}))?-release$/;
const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];

function calendar(year, month, day) {
  const date = new Date(Date.UTC(year, month - 1, day));
  return date.getUTCFullYear() === year && date.getUTCMonth() + 1 === month && date.getUTCDate() === day;
}

export function display_version(version) {
  if (typeof version !== 'string' || !NUMERIC.test(version)) return version;
  const [year, stamp, revision] = version.split('.').map(Number);
  const month = Math.floor(stamp / 100), day = stamp % 100;
  if (year < 1000 || year > 9999 || revision > 65535 || !calendar(year, month, day)) return version;
  return [year, String(month).padStart(2, '0'), String(day).padStart(2, '0')].join('.') +
    (revision ? '.' + revision : '') + '-release';
}

function parts(version) {
  if (typeof version !== 'string') return null;
  if (NUMERIC.test(version)) return version.split('.').map(Number);
  const match = DATED.exec(version);
  if (!match) return null;
  const [, year, month, day, revision = '0'] = match;
  if (!calendar(+year, +month, +day) || +revision > 65535) return null;
  return [+year, +month * 100 + +day, +revision];
}

function compare(a, b) {
  const left = parts(a.version), right = parts(b.version);
  for (let i = 0; i < 3; i++) if (left[i] !== right[i]) return right[i] - left[i];
  return 0;
}

function short_date(value) {
  const match = /^(\d{4})-(\d{2})-(\d{2})/.exec(typeof value === 'string' ? value : '');
  if (!match || !calendar(+match[1], +match[2], +match[3])) return '';
  return Number(match[3]) + ' ' + MONTHS[Number(match[2]) - 1] + ' ' + match[1];
}

function lines(notes) {
  return Array.isArray(notes) ? notes.filter(note => typeof note === 'string' && note.trim()).map(note => note.trim()) : [];
}

export function release(entry) {
  if (!parts(entry?.version)) return null;
  const version = display_version(entry.version);
  const date = DATED.test(version) ? version.slice(0, 10).replaceAll('.', '-') : entry.date;
  const changes = lines(entry.notes).slice(0, 4).map(text => ({ text }));
  return changes.length ? { version, date: short_date(date), changes } : null;
}

// Merge game-only updates from the verified index with the offline launcher archive.
// Never replace a bundled release or let a bad entry hide earlier releases.
export function release_history(bundled, downloaded) {
  const byVersion = new Map();
  for (const source of [bundled, downloaded]) {
    if (!Array.isArray(source)) continue;
    for (const entry of source) {
      const item = release(entry);
      if (!item || !DATED.test(item.version) || item.version.slice(0, 10) < '2026.12.11' || byVersion.has(item.version)) continue;
      const full = lines(entry.full);
      byVersion.set(item.version, { ...item, full: full.length ? full : lines(entry.notes) });
    }
  }
  return [...byVersion.values()].sort(compare);
}

export function from_manifest(manifest) {
  return release({ version: manifest?.launcher?.version, date: manifest?.issued, notes: manifest?.notes });
}

export function whats_new(entries, manifest) {
  const bundled = Array.isArray(entries) ? entries.map(release) : [];
  return [from_manifest(manifest), ...bundled].filter(Boolean).sort(compare)[0] || null;
}
