'use strict';

const builds = require('./builds.json');

// Builds named by the signed game file index launch without a launcher release; builds.json pins
// registered builds for local client folders. A build the index revokes never launches.
let signed = { trusted: () => false, revoked: () => false };

function set_signed_builds(source) {
  signed = source;
}

function get_build_verification(build_id, contract_hash) {
  const launch_allowed = arguments.length === 0
    ? Object.keys(builds).length > 0
    : typeof contract_hash === 'string' && !signed.revoked(build_id)
      && ((Object.hasOwn(builds, build_id) && builds[build_id] === contract_hash)
        || signed.trusted(build_id, contract_hash));
  return {
    launch_allowed,
    message: launch_allowed ? '' : 'Select a checked Sapphire runtime.'
  };
}

function assert_launch_verified(build_id, contract_hash) {
  const verification = get_build_verification(build_id, contract_hash);
  if (!verification.launch_allowed) throw new Error(verification.message);
}

module.exports = { get_build_verification, assert_launch_verified, set_signed_builds };
