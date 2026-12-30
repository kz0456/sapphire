// The first-run checklist on Home: each step is ticked from the launcher's real state.

const OTHER = { '1.7.10': '1.8.9', '1.8.9': '1.7.10' };

/**
 * Each step: { key, label, status: done | next | optional | '', title, note, actions: [{ run, label, accent }] }.
 * The first unfinished step that is not optional is marked next.
 */
export function first_run_steps({
  account_name = '',
  signing_in = false,
  can_cancel = false,
  can_sign_in = true,
  sign_in_failed = false,
  version = '1.7.10',
  // ready | checking | downloading | missing (no folder) | failed
  files = 'ready',
  // What has arrived so far while downloading, as worded by the main process.
  download_note = '',
  launched = false
}) {
  const steps = [];

  if (account_name)
    steps.push({
      key: 'account', label: 'Account', done: true, title: account_name,
      note: 'Microsoft account', actions: []
    });
  else if (signing_in)
    steps.push({
      key: 'account', label: 'Account', title: 'Sign in to play', note: 'Waiting for Microsoft sign-in',
      actions: can_cancel ? [{ run: 'cancel', label: 'Cancel' }] : []
    });
  else
    steps.push({
      key: 'account', label: 'Account', title: 'Sign in to play',
      note: sign_in_failed ? 'Sign-in did not finish' : 'Opens a Microsoft window',
      actions: [
        ...(can_sign_in
          ? [{ run: 'sign-in', label: 'Sign in with Microsoft', accent: true }, { run: 'sign-in-link', label: 'Use a code', quiet: true }]
          : [{ run: 'accounts', label: 'Sign in' }]),
        ...(sign_in_failed ? [{ run: 'accounts', label: 'Details', quiet: true }] : [])
      ]
    });

  const files_step = { key: 'version', label: 'Version', title: `Minecraft ${version}` };
  if (files === 'ready')
    steps.push({ ...files_step, done: true, note: `Switch above for ${OTHER[version] || 'another'}`, actions: [] });
  else if (files === 'checking') steps.push({ ...files_step, note: 'Checking files', actions: [] });
  else if (files === 'downloading')
    steps.push({
      ...files_step,
      note: download_note || 'Downloading game files',
      actions: [{ run: 'cancel-download', label: 'Cancel' }]
    });
  else if (files === 'missing')
    steps.push({ ...files_step, note: 'No game files yet', actions: [{ run: 'choose', label: 'Choose folder' }] });
  else steps.push({ ...files_step, note: 'Game files need a check', actions: [{ run: 'check', label: 'Check files' }] });

  const ready = !!account_name && files === 'ready';
  steps.push({
    key: 'launch',
    label: 'Play',
    done: launched,
    title: launched ? 'Game started' : 'Press Launch',
    note: launched ? '' : ready ? 'Everything is ready' : account_name ? 'Once the files are checked' : 'Once you are signed in',
    actions: []
  });

  let next = false;
  return steps.map(({ done, optional, ...step }) => {
    let status = '';
    if (done) status = 'done';
    else if (optional) status = 'optional';
    else if (!next) {
      next = true;
      status = 'next';
    }
    return { ...step, status };
  });
}
