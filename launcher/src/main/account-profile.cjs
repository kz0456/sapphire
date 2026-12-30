'use strict';

const { createHash: create_hash } = require('node:crypto');
const { AuthError } = require('./auth-error.cjs');

const sessions = new WeakMap();

function valid_name(name) {
  return typeof name === 'string' && /^[A-Za-z0-9_]{1,16}$/.test(name);
}

function offline_uuid(name) {
  if (!valid_name(name)) throw new AuthError('profile-name');
  const bytes = create_hash('md5').update(`OfflinePlayer:${name}`, 'utf8').digest();
  bytes[6] = (bytes[6] & 15) | 48;
  bytes[8] = (bytes[8] & 63) | 128;
  return bytes.toString('hex');
}

function local_profile(name) {
  const uuid = offline_uuid(name);
  return { id: `local:${uuid}`, kind: 'local', name, uuid };
}

function create_session(profile) {
  if (profile.kind === 'local') {
    if (profile.uuid !== offline_uuid(profile.name)) throw new AuthError('account-data');
  } else if (
    profile.kind !== 'microsoft' ||
    !valid_name(profile.name) ||
    !/^[a-f0-9]{32}$/.test(profile.uuid) ||
    typeof profile.access_token !== 'string' ||
    !profile.access_token ||
    /[\x00-\x20\x7f]/.test(profile.access_token) ||
    !Number.isFinite(profile.expires_at) ||
    profile.expires_at <= Date.now()
  )
    throw new AuthError('auth-required');
  const session = Object.freeze({});
  sessions.set(session, { ...profile });
  return session;
}

function launch_identity(session, version, mode) {
  const profile = sessions.get(session);
  if (!profile) throw new AuthError('profile-missing');
  if (!['local', 'microsoft', 'profile'].includes(mode)
      || (mode !== 'profile' && profile.kind !== mode))
    throw new AuthError('profile-type');
  if (!['1.7.10', '1.8.9'].includes(version)) throw new AuthError('profile-type');
  if (profile.kind === 'microsoft' && profile.expires_at <= Date.now() + 30000)
    throw new AuthError('auth-required');
  // Both supported clients predate the msa session type and accept mojang or legacy.
  return {
    auth_player_name: profile.name,
    auth_uuid: profile.uuid,
    auth_access_token: profile.kind === 'microsoft' ? profile.access_token : '0',
    auth_user_type: profile.kind === 'microsoft' ? 'mojang' : 'legacy',
    auth_user_properties: '{}'
  };
}

module.exports = { valid_name, offline_uuid, local_profile, create_session, launch_identity };
