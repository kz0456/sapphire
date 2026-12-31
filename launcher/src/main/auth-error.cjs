'use strict';

const messages = Object.freeze({
  'missing-client-id':
    'Microsoft sign-in needs Sapphire’s public application client ID.',
  'invalid-client-id':
    'Sapphire’s Microsoft application client ID is invalid.',
  'secure-storage-unavailable':
    'secure account storage is unavailable. Enable the operating system key store, then restart Sapphire.',
  'account-storage':
    'could not read or save Sapphire accounts. Check the launcher data folder and operating system key store.',
  'keyring-locked':
    'your saved accounts are locked in the system keyring. Unlock it and restart Sapphire, or sign in again.',
  'account-data':
    'Sapphire account data is invalid. Restore it from a trusted backup or remove the affected Sapphire account files.',
  'auth-canceled': 'Microsoft sign-in canceled.',
  'auth-expired': 'Microsoft sign-in expired. Try signing in again.',
  'auth-denied': 'Microsoft sign-in was declined. Try again when you are ready.',
  'auth-config':
    'Microsoft rejected Sapphire’s application registration. Check its client ID, desktop redirect URI and Xbox permissions.',
  'auth-browser':
    'could not open the Microsoft sign-in window. Try again.',
  'auth-listener': 'could not start the local Microsoft sign-in callback. Try again.',
  'auth-network':
    'could not reach Microsoft, Xbox or Minecraft services. Check your connection and try again.',
  'auth-timeout': 'the account service did not respond in time. Try again.',
  'auth-rate-limit': 'the account service is rate limiting requests. Wait before trying again.',
  'auth-service': 'the account service is unavailable. Try again later.',
  'auth-response': 'the account service returned an invalid response. Try again later.',
  'auth-required': 'the saved Microsoft session has expired or was revoked. Sign in again.',
  'auth-rejected':
    'the account service rejected sign-in. Check your Microsoft account and try again.',
  'xbox-profile':
    'this Microsoft account needs an Xbox profile. Set it up at xbox.com, then sign in again.',
  'xbox-region': 'Xbox services are unavailable for this account’s country or region.',
  'xbox-family':
    'this Microsoft account requires a family setup. Ask your parent or guardian to review your Microsoft family settings.',
  'xbox-age':
    'this Microsoft account requires proof of age. Review your account at account.microsoft.com.',
  'xbox-playtime':
    'Xbox has restricted this account’s playtime. Review your Microsoft family settings.',
  'xbox-banned': 'Xbox has suspended this account. Review the account’s enforcement status.',
  'xbox-permission':
    'this account’s guardian has not allowed online play. Review Microsoft family permissions.',
  'xbox-terms': 'this Microsoft account must accept the Xbox terms. Sign in at xbox.com.',
  'minecraft-app':
    'Minecraft services rejected Sapphire’s application or account access.',
  'minecraft-ownership':
    'this account has no Minecraft: Java Edition entitlement. Check your purchase or Game Pass subscription.',
  'minecraft-profile':
    'this account has no Minecraft: Java Edition profile. Create or review it at minecraft.net.',
  'account-mismatch':
    'the refreshed Minecraft profile differs from the saved account. Sign in again.',
  'profile-name': 'local names must contain 1 to 16 letters, numbers or underscores.',
  'profile-limit':
    'sign out of an account before adding another. Sapphire keeps up to 32.',
  'profile-missing': 'sign in before continuing.',
  'profile-type': 'this client needs a Microsoft account.',
  'account-busy': 'wait for the current account operation, or cancel sign-in.',
  'account-locked': 'accounts are locked while Java is active.',
  'account-error': 'the account operation failed. Try again.'
});

class AuthError extends Error {
  constructor(code) {
    super(messages[code] || messages['account-error']);
    this.code = Object.hasOwn(messages, code) ? code : 'account-error';
  }
}

function auth_failure(error) {
  const code = error instanceof AuthError ? error.code : 'account-error';
  return { code, message: messages[code] };
}

module.exports = { AuthError, auth_failure, messages };
