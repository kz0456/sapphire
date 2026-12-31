'use strict';

const { AuthError, auth_failure } = require('./auth-error.cjs');
const { local_profile, valid_name, create_session } = require('./account-profile.cjs');
const { validate_client_id } = require('./microsoft-auth.cjs');
const { qr_code } = require('./qr-code.cjs');

function validate_profiles(value, kind) {
  if (
    !value ||
    value.version !== 1 ||
    !Array.isArray(value.profiles) ||
    value.profiles.length > 32
  )
    throw new AuthError('account-data');
  const ids = new Set();
  for (const profile of value.profiles) {
    if (!profile || !valid_name(profile.name) || profile.kind !== kind || ids.has(profile.id))
      throw new AuthError('account-data');
    if (kind === 'local') {
      const expected = local_profile(profile.name);
      if (
        Object.keys(profile).some((key) => !Object.hasOwn(expected, key)) ||
        profile.uuid !== expected.uuid ||
        profile.id !== expected.id
      )
        throw new AuthError('account-data');
    } else {
      if (
        typeof profile.uuid !== 'string' ||
        !/^[a-f0-9]{32}$/.test(profile.uuid) ||
        profile.id !== `microsoft:${profile.uuid}` ||
        !Number.isFinite(profile.expires_at) ||
        profile.expires_at < 0 ||
        !['access_token', 'refresh_token'].every(
          (key) =>
            typeof profile[key] === 'string' &&
            profile[key].length > 0 &&
            profile[key].length <= 65536 &&
            !/[\x00-\x20\x7f]/.test(profile[key])
        )
      )
        throw new AuthError('account-data');
      try {
        validate_client_id(profile.client_id);
      } catch {
        throw new AuthError('account-data');
      }
    }
    ids.add(profile.id);
  }
  if (
    kind === 'local' &&
    (typeof value.selected !== 'string' ||
      Object.keys(value).some((key) => !['version', 'profiles', 'selected'].includes(key)))
  )
    throw new AuthError('account-data');
  return value;
}

function create_accounts({
  store,
  auth,
  client_id,
  publish = () => {},
  locked = () => false
}) {
  let local = { version: 1, selected: '', profiles: [] };
  let microsoft = { version: 1, profiles: [] };
  let queue = Promise.resolve();
  let operation = null;
  let revision = 0;
  let status = {
    state: 'idle',
    code: '',
    message: 'sign in with Microsoft to play.'
  };
  let storage_error = null;
  let local_error = null;

  function available() {
    return microsoft.profiles;
  }

  function summary() {
    let config;
    try {
      validate_client_id(client_id);
      config = { configured: true, code: '', message: '' };
    } catch (error) {
      config = { configured: false, ...auth_failure(error) };
    }
    const profiles = available();
    return {
      selected: profiles.some(({ id }) => id === local.selected) ? local.selected : '',
      profiles: profiles.map(({ id, kind, name, uuid }) => ({
        id,
        kind,
        name,
        uuid
      })),
      operation: { ...status },
      can_cancel: !!operation,
      configuration: config,
      storage_error: storage_error ? auth_failure(storage_error) : null,
      local_error: local_error ? auth_failure(local_error) : null
    };
  }

  function notify() {
    publish(summary());
  }

  function enqueue(callback) {
    const task = queue.catch(() => {}).then(callback);
    queue = task;
    return task;
  }

  function check_locked() {
    if (locked()) throw new AuthError('account-locked');
  }

  function supersede() {
    ++revision;
    operation?.abort();
    return revision;
  }

  function current(captured) {
    if (captured !== revision) throw new AuthError('auth-canceled');
  }

  async function commit(next_local, next_microsoft, captured) {
    current(captured);
    if (local_error) throw local_error;
    const old_local = local;
    const old_microsoft = microsoft;
    const changed = next_microsoft !== microsoft;
    if (changed && storage_error) throw storage_error;
    try {
      if (changed) await store.write_microsoft(next_microsoft);
      current(captured);
      await store.write_local(next_local);
      current(captured);
    } catch (error) {
      // A selection or sign-out requested during a disk write also cancels its stored result.
      try {
        if (changed) await store.write_microsoft(old_microsoft);
        await store.write_local(old_local);
      } catch {
        storage_error = new AuthError('account-storage');
        throw storage_error;
      }
      throw error;
    }
    local = next_local;
    microsoft = next_microsoft;
  }

  function outcome(callback, captured) {
    return enqueue(async () => {
      try {
        current(captured);
        check_locked();
        await callback();
      } catch (error) {
        if (captured === revision) status = { state: 'error', ...auth_failure(error) };
      } finally {
        notify();
      }
      return summary();
    });
  }

  async function initialize() {
    return enqueue(async () => {
      try {
        local = validate_profiles(await store.read_local(), 'local');
      } catch (error) {
        local_error = error instanceof AuthError ? error : new AuthError('account-storage');
      }
      try {
        microsoft = validate_profiles(await store.read_microsoft(), 'microsoft');
      } catch (error) {
        // the keyring may be gone for good, so this must not stop the player from signing in again
        if (error.code === 'keyring-locked') status = { state: 'error', ...auth_failure(error) };
        else storage_error = error instanceof AuthError ? error : new AuthError('account-storage');
      }
      if (
        ![...local.profiles, ...microsoft.profiles].some(
          (profile) => profile.id === local.selected
        )
      )
        local.selected = '';
      notify();
      return summary();
    });
  }

  function select(id) {
    check_locked();
    if (typeof id !== 'string') throw new AuthError('profile-missing');
    const captured = supersede();
    return outcome(async () => {
      if (!available().some((profile) => profile.id === id))
        throw new AuthError('profile-missing');
      await commit({ ...local, selected: id }, microsoft, captured);
      status = {
        state: 'idle',
        code: 'profile-selected',
        message: 'account selected.'
      };
    }, captured);
  }

  function remove(id) {
    check_locked();
    if (typeof id !== 'string') throw new AuthError('profile-missing');
    const captured = supersede();
    return outcome(async () => {
      if (!available().some((profile) => profile.id === id))
        throw new AuthError('profile-missing');
      const next_microsoft = microsoft.profiles.some((profile) => profile.id === id)
        ? { ...microsoft, profiles: microsoft.profiles.filter((profile) => profile.id !== id) }
        : microsoft;
      await commit(
        {
          ...local,
          selected: local.selected === id ? '' : local.selected,
          profiles: local.profiles.filter((profile) => profile.id !== id)
        },
        next_microsoft,
        captured
      );
      status = {
        state: 'idle',
        code: 'profile-removed',
        message:
          'signed out of Sapphire. Browser sign-in and Microsoft app consent are managed by Microsoft.'
      };
    }, captured);
  }

  // Closing the sign-in window can also cancel an in-game sign-in.
  function cancel() {
    supersede();
    status = { state: 'idle', ...auth_failure(new AuthError('auth-canceled')) };
    notify();
    return summary();
  }

  // method 'link' signs in with a code entered at microsoft.com/link instead of the sign-in window.
  function sign_in(method) {
    check_locked();
    if (operation) throw new AuthError('account-busy');
    validate_client_id(client_id);
    const captured = supersede();
    return outcome(() => microsoft_profile(captured, null, method === 'link' ? {} : null), captured);
  }

  // Both sign-in and refresh verify ownership before changing the selected account. With link, a new
  // account signs in by device code: link.on_code also receives the code shown in the status.
  async function microsoft_profile(captured, previous = null, link = null) {
    if (storage_error) throw storage_error;
    if (local_error) throw local_error;
    if (!previous) validate_client_id(client_id);
    await store.available();
    current(captured);
    const controller = new AbortController();
    operation = controller;
    status = {
      state: previous ? 'refreshing' : 'signing-in',
      code: '',
      message: previous
        ? 'refreshing the Microsoft account and checking Minecraft ownership.'
        : link
          ? 'getting a sign-in code from Microsoft.'
          : 'finish Microsoft sign-in in the sign-in window, or cancel here.',
      ...(link && !previous ? { method: 'link' } : {})
    };
    notify();
    const on_code = (value) => {
      if (captured !== revision || operation !== controller) return;
      const shown = { ...value, qr: qr_code(value.uri) };
      status = {
        state: 'signing-in',
        code: '',
        method: 'link',
        message: 'enter the code at microsoft.com/link, or cancel here.',
        link: shown
      };
      notify();
      link.on_code?.(shown);
    };
    try {
      const profile = previous
        ? await auth.refresh({ ...previous }, controller.signal)
        : await auth.sign_in(controller.signal, link ? on_code : undefined);
      current(captured);
      validate_profiles({ version: 1, profiles: [profile] }, 'microsoft');
      if (previous && (profile.uuid !== previous.uuid || profile.id !== previous.id))
        throw new AuthError('account-mismatch');
      // Keep the previous selection if the new session would already fail launch_identity.
      if (profile.expires_at <= Date.now() + 30000) throw new AuthError('auth-required');
      const profiles = microsoft.profiles.slice();
      const index = profiles.findIndex((item) => item.id === profile.id);
      if (index >= 0) profiles[index] = profile;
      else if (profiles.length >= 32) throw new AuthError('profile-limit');
      else profiles.push(profile);
      await commit({ ...local, selected: profile.id }, { ...microsoft, profiles }, captured);
      status = {
        state: 'idle',
        code: previous ? 'refreshed' : 'signed-in',
        message: previous
          ? 'Microsoft session refreshed and Minecraft ownership/profile checks completed.'
          : 'Microsoft sign-in and Minecraft: Java Edition ownership/profile checks completed.'
      };
      return profile;
    } finally {
      if (operation === controller) operation = null;
    }
  }

  function refresh() {
    check_locked();
    if (operation) throw new AuthError('account-busy');
    const captured = supersede();
    return outcome(() => {
      const profile = microsoft.profiles.find((item) => item.id === local.selected);
      if (!profile) throw new AuthError('profile-missing');
      return microsoft_profile(captured, profile);
    }, captured);
  }

  // Only the verified launch and its private game bridge can request a session.
  function launch_session(id = local.selected, link = null) {
    const captured = supersede();
    return enqueue(async () => {
      try {
        current(captured);
        const profile = available().find((item) => item.id === id);
        if (!profile && id !== 'add') throw new AuthError('profile-missing');
        const active = await microsoft_profile(captured, profile, profile ? null : link);
        current(captured);
        return create_session(active);
      } catch (error) {
        if (captured === revision) status = { state: 'error', ...auth_failure(error) };
        throw new AuthError(auth_failure(error).code);
      } finally {
        notify();
      }
    });
  }

  function dispose() {
    supersede();
  }

  return {
    initialize,
    summary,
    select,
    remove,
    cancel,
    sign_in,
    refresh,
    launch_session,
    dispose
  };
}

module.exports = { create_accounts };
