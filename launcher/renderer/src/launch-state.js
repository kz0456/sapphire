// What the Home launch control shows, worked out from plain values so it can be tested alone.

// The steps of a start, in order. Each is reported by the main process as it begins.
const STAGES = {
  files: 'Checking files',
  account: 'Signing in',
  java: 'Starting'
};

// A start that never opened the game. A crash after it opened leaves the button on Launch.
const FAILURES = {
  files: { line: 'Game files are missing or changed.', detail: 'check' },
  account: { line: 'Your sign-in needs renewing.', detail: 'accounts' },
  start: { line: 'Windows could not open the game.', detail: '' }
};

function progress(stage, needs_account) {
  const order = needs_account ? ['files', 'account', 'java'] : ['files', 'java'];
  const key = order.includes(stage) ? stage : 'files';
  return { phase: 'progress', label: STAGES[key], step: order.indexOf(key) + 1, steps: order.length };
}

/**
 * Phase: idle | blocked | checking | progress | playing | closing | failed
 * press: what a press does: launch | accounts | settings | choose | check | '' (nothing)
 * line, detail: a short line under the button and the action offered beside it
 * download: '' | running | failed | cancelled | unavailable, for a client that downloads its files;
 * percent is the running download's progress and download_line why it failed.
 */
export function launch_view({
  process = {},
  signed_out = false,
  queued = false,
  checking = false,
  can_launch = false,
  has_folder = true,
  files_ready = true,
  settings_error = false,
  needs_account = true,
  download = '',
  percent = 0,
  download_line = '',
  // Prepare game is running (prepare_percent from its steps), or prepare_failed is why it stopped.
  preparing = false,
  prepare_percent = 0,
  prepare_failed = ''
}) {
  if (process.state === 'running') return { phase: 'playing', label: 'Playing', press: '' };
  if (process.state === 'stopping') return { phase: 'closing', label: 'Closing', press: '' };
  if (process.state === 'starting') return { ...progress(process.stage, needs_account), press: '' };
  // Play waits for the warm-up; the line offers its Cancel.
  if (preparing)
    return {
      phase: 'progress',
      label: prepare_percent ? `Optimizing ${prepare_percent}%` : 'Optimizing',
      percent: prepare_percent,
      press: '',
      line: 'Wait for it to finish or cancel.',
      detail: 'cancel-prepare'
    };
  // A press during a download is kept and carried out once the files are checked.
  if (download === 'running')
    return {
      phase: 'progress',
      label: percent ? `Downloading ${percent}%` : 'Downloading',
      percent,
      press: signed_out ? 'accounts' : queued ? '' : 'launch',
      line: queued ? 'The game starts when the download finishes.' : '',
      detail: ''
    };
  // A press during a routine file check waits for it, which is the first step of the start.
  if (queued) return { ...progress('files', needs_account), press: '' };
  if (signed_out) return { phase: 'blocked', label: 'Sign in to play', press: 'accounts' };
  if (checking) return { phase: 'checking', label: 'Checking files', press: '' };
  if (settings_error) return { phase: 'blocked', label: 'Fix settings to play', press: 'settings' };
  if (download === 'failed')
    return { phase: 'failed', label: 'Retry download', press: 'check', line: download_line, detail: '' };
  if (download === 'cancelled') return { phase: 'blocked', label: 'Download', press: 'check' };
  if (download === 'unavailable') return { phase: 'blocked', label: 'Not available yet', press: '' };
  if (!has_folder) return { phase: 'blocked', label: 'Choose a client folder', press: 'choose' };
  const failure = process.state === 'error' && FAILURES[process.code] && {
    ...FAILURES[process.code],
    // An account failure says why: an expired session, no Minecraft on the account, and so on.
    ...(process.code === 'account' && process.message
      ? { line: process.message.replace(/^[a-z]/, (letter) => letter.toUpperCase()) }
      : {})
  };
  if (failure)
    return { phase: 'failed', label: 'Could not start', press: can_launch ? 'launch' : 'check', ...failure };
  if (!files_ready) return { phase: 'blocked', label: 'Check files to play', press: 'check' };
  if (!can_launch) return { phase: 'blocked', label: 'Not ready to launch', press: '' };
  return {
    phase: 'idle',
    label: 'Launch',
    press: 'launch',
    line: process.state === 'error' && process.code === 'crash' ? 'The game closed unexpectedly.'
      : process.state === 'idle' ? prepare_failed : '',
    detail: ''
  };
}
