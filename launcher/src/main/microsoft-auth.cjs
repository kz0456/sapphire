'use strict';

const http = require('node:http');
const { setTimeout: delay } = require('node:timers/promises');
const {
  randomBytes: random_bytes,
  createHash: create_hash,
  timingSafeEqual: timing_safe_equal,
  randomUUID: random_uuid
} = require('node:crypto');
const { AuthError } = require('./auth-error.cjs');
const { valid_name } = require('./account-profile.cjs');

const authority = 'https://login.microsoftonline.com/consumers/oauth2/v2.0';
const scope = 'XboxLive.SignIn XboxLive.offline_access';

function validate_client_id(value) {
  if (!value) throw new AuthError('missing-client-id');
  if (
    typeof value !== 'string' ||
    !/^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/i.test(value) ||
    /^0{8}-/.test(value)
  )
    throw new AuthError('invalid-client-id');
  return value.toLowerCase();
}

function oauth_error(code) {
  const error = oauth_failure(code);
  error.oauth = typeof code === 'string' ? code : '';
  return error;
}

function oauth_failure(code) {
  if (code === 'expired_token') return new AuthError('auth-expired');
  if (code === 'authorization_declined') return new AuthError('auth-denied');
  if (
    ['invalid_client', 'unauthorized_client', 'invalid_scope', 'invalid_request'].includes(code)
  )
    return new AuthError('auth-config');
  if (
    ['invalid_grant', 'interaction_required', 'login_required', 'consent_required'].includes(
      code
    )
  )
    return new AuthError('auth-required');
  if (code === 'access_denied') return new AuthError('auth-denied');
  return new AuthError('auth-rejected');
}

function xbox_error(value) {
  const codes = {
    2148916233: 'xbox-profile',
    2148916235: 'xbox-region',
    2148916238: 'xbox-family',
    2148916236: 'xbox-age',
    2148916237: 'xbox-playtime',
    2148916227: 'xbox-banned',
    2148916229: 'xbox-permission',
    2148916234: 'xbox-terms'
  };
  return new AuthError(codes[value] || 'auth-rejected');
}

function secret(value) {
  return (
    typeof value === 'string' &&
    value.length > 0 &&
    value.length <= 65536 &&
    !/[\x00-\x20\x7f]/.test(value)
  );
}

function token_response(value, previous_refresh) {
  if (
    !secret(value.access_token) ||
    !secret(value.refresh_token || previous_refresh) ||
    !Number.isFinite(value.expires_in) ||
    value.expires_in <= 0 ||
    value.expires_in > 366 * 86400 ||
    typeof value.token_type !== 'string' ||
    value.token_type.toLowerCase() !== 'bearer'
  )
    throw new AuthError('auth-response');
  return {
    access_token: value.access_token,
    refresh_token: value.refresh_token || previous_refresh
  };
}

function create_microsoft_auth({
  client_id,
  open_browser,
  request = fetch,
  auth_timeout = 5 * 60 * 1000,
  request_timeout = 30000
}) {
  async function json(url, options, signal, service) {
    const timed = AbortSignal.timeout(request_timeout);
    try {
      signal.throwIfAborted();
      const response = await request(url, {
        ...options,
        headers: { Accept: 'application/json', ...options.headers },
        redirect: 'error',
        signal: AbortSignal.any([signal, timed])
      });
      let rejected;
      if (response.status === 429) rejected = 'auth-rate-limit';
      else if (response.status >= 500) rejected = 'auth-service';
      else if (!response.ok && ['minecraft', 'profile'].includes(service)) {
        if (service === 'profile' && response.status === 404) rejected = 'minecraft-profile';
        else if (response.status === 403) rejected = 'minecraft-app';
        else if (response.status === 401) rejected = 'auth-required';
        else rejected = 'auth-rejected';
      }
      if (rejected) {
        await response.body?.cancel();
        throw new AuthError(rejected);
      }
      const chunks = [];
      let size = 0;
      for await (const chunk of response.body || []) {
        size += chunk.length;
        if (size > 1024 * 1024) throw new AuthError('auth-response');
        chunks.push(Buffer.from(chunk));
      }
      let value;
      try {
        value = JSON.parse(Buffer.concat(chunks).toString('utf8'));
      } catch {
        throw new AuthError('auth-response');
      }
      if (!value || typeof value !== 'object' || Array.isArray(value))
        throw new AuthError('auth-response');
      signal.throwIfAborted();
      if (!response.ok) {
        if (service === 'oauth') throw oauth_error(value.error);
        if (service === 'xbox') throw xbox_error(value.XErr);
        if (service === 'profile' && response.status === 404)
          throw new AuthError('minecraft-profile');
        if (response.status === 403) throw new AuthError('minecraft-app');
        if (response.status === 401) throw new AuthError('auth-required');
        throw new AuthError('auth-rejected');
      }
      return value;
    } catch (error) {
      if (signal.aborted)
        throw new AuthError(signal.reason === 'expired' ? 'auth-expired' : 'auth-canceled');
      if (timed.aborted) throw new AuthError('auth-timeout');
      throw error instanceof AuthError ? error : new AuthError('auth-network');
    }
  }

  function post(url, body, signal, service, form = false) {
    return json(
      url,
      {
        method: 'POST',
        headers: {
          'Content-Type': form ? 'application/x-www-form-urlencoded' : 'application/json',
          ...(service === 'xbox' ? { 'x-xbl-contract-version': '1' } : {})
        },
        body: form ? new URLSearchParams(body).toString() : JSON.stringify(body)
      },
      signal,
      service
    );
  }

  async function browser_code(signal) {
    signal.throwIfAborted();
    const state = random_bytes(32).toString('base64url');
    const verifier = random_bytes(48).toString('base64url');
    const challenge = create_hash('sha256').update(verifier).digest('base64url');
    let finish;
    const received = new Promise((resolve, reject) => {
      finish = { resolve, reject };
    });
    // The callback promise can reject while the browser opener is still pending.
    received.catch(() => {});
    const server = http.createServer({ maxHeaderSize: 16384 }, (req, res) => {
      res.setHeader('Content-Type', 'text/plain; charset=utf-8');
      res.setHeader('Cache-Control', 'no-store');
      res.setHeader('Content-Security-Policy', "default-src 'none'; frame-ancestors 'none'");
      res.setHeader('Referrer-Policy', 'no-referrer');
      let url;
      try {
        url = new URL(req.url, 'http://localhost');
      } catch {
        res.writeHead(400).end('invalid callback');
        return;
      }
      const returned_state = url.searchParams.get('state') || '';
      const state_bytes = Buffer.from(returned_state);
      if (
        req.method !== 'GET' ||
        req.headers.host !== `localhost:${server.address().port}` ||
        url.pathname !== '/' ||
        url.searchParams.getAll('state').length !== 1 ||
        state_bytes.length !== Buffer.byteLength(state) ||
        !timing_safe_equal(state_bytes, Buffer.from(state))
      ) {
        res.writeHead(400).end('invalid callback');
        return;
      }
      if (url.searchParams.has('error')) {
        res.writeHead(200).end('Microsoft sign-in did not finish. Return to Sapphire.');
        finish.reject(oauth_error(url.searchParams.get('error')));
      } else if (
        url.searchParams.getAll('code').length === 1 &&
        secret(url.searchParams.get('code'))
      ) {
        res
          .writeHead(200)
          .end(
            'Microsoft sign-in received. Return to Sapphire to finish checking your Minecraft account.'
          );
        finish.resolve(url.searchParams.get('code'));
      } else res.writeHead(400).end('invalid callback');
    });
    server.requestTimeout = 10000;
    server.headersTimeout = 10000;
    server.keepAliveTimeout = 1000;
    const abort = () =>
      finish.reject(
        new AuthError(signal.reason === 'expired' ? 'auth-expired' : 'auth-canceled')
      );
    signal.addEventListener('abort', abort, { once: true });
    // Ends when the sign-in page is no longer needed, so the window showing it can close.
    const page = new AbortController();
    try {
      await new Promise((resolve, reject) => {
        server.once('error', () => reject(new AuthError('auth-listener')));
        server.listen(0, '127.0.0.1', resolve);
      });
      const redirect_uri = `http://localhost:${server.address().port}`;
      const url = new URL(`${authority}/authorize`);
      url.search = new URLSearchParams({
        client_id: validate_client_id(client_id),
        response_type: 'code',
        redirect_uri,
        response_mode: 'query',
        scope,
        state,
        code_challenge: challenge,
        code_challenge_method: 'S256',
        prompt: 'select_account'
      }).toString();
      signal.throwIfAborted();
      try {
        await Promise.race([
          Promise.resolve().then(() => open_browser(url.href, page.signal)),
          received.then(() => {})
        ]);
      } catch {
        throw new AuthError('auth-browser');
      }
      const code = await received;
      signal.throwIfAborted();
      return { code, verifier, redirect_uri };
    } finally {
      page.abort();
      signal.removeEventListener('abort', abort);
      server.close();
      server.closeAllConnections();
    }
  }

  // Device code sign-in: the player enters a short code at microsoft.com/link on any device.
  async function device_tokens(signal, on_code) {
    const value = await post(
      `${authority}/devicecode`,
      { client_id: validate_client_id(client_id), scope },
      signal,
      'oauth',
      true
    );
    let uri;
    try {
      uri = new URL(value.verification_uri);
    } catch {
      throw new AuthError('auth-response');
    }
    if (
      !secret(value.device_code) ||
      typeof value.user_code !== 'string' ||
      !/^[A-Z0-9-]{4,16}$/i.test(value.user_code) ||
      uri.protocol !== 'https:' ||
      uri.port ||
      uri.username ||
      uri.password ||
      !['microsoft.com', 'www.microsoft.com', 'login.microsoftonline.com', 'login.live.com'].includes(uri.hostname) ||
      !Number.isFinite(value.expires_in) ||
      value.expires_in < 60 ||
      value.expires_in > 3600
    )
      throw new AuthError('auth-response');
    const expires_at = Date.now() + value.expires_in * 1000;
    let wait = Math.min(30, Math.max(1, Number.isFinite(value.interval) ? value.interval : 5)) * 1000;
    on_code({ code: value.user_code, uri: uri.href, expires_at });
    for (;;) {
      const left = expires_at - Date.now();
      if (left <= 0) throw new AuthError('auth-expired');
      await delay(Math.min(wait, left), undefined, { signal });
      try {
        return token_response(
          await post(
            `${authority}/token`,
            {
              client_id,
              grant_type: 'urn:ietf:params:oauth:grant-type:device_code',
              device_code: value.device_code
            },
            signal,
            'oauth',
            true
          )
        );
      } catch (error) {
        if (error.oauth === 'authorization_pending') continue;
        if (error.oauth === 'slow_down') wait += 5000;
        else if (error.code === 'auth-rate-limit') wait *= 2;
        else throw error;
      }
    }
  }

  async function minecraft(microsoft, signal, expected_uuid) {
    const user = await post(
      'https://user.auth.xboxlive.com/user/authenticate',
      {
        Properties: {
          AuthMethod: 'RPS',
          SiteName: 'user.auth.xboxlive.com',
          RpsTicket: `d=${microsoft.access_token}`
        },
        RelyingParty: 'http://auth.xboxlive.com',
        TokenType: 'JWT'
      },
      signal,
      'xbox'
    );
    const user_hash = user.DisplayClaims?.xui?.[0]?.uhs;
    if (!secret(user.Token) || !secret(user_hash)) throw new AuthError('auth-response');
    const xsts = await post(
      'https://xsts.auth.xboxlive.com/xsts/authorize',
      {
        Properties: { SandboxId: 'RETAIL', UserTokens: [user.Token] },
        RelyingParty: 'rp://api.minecraftservices.com/',
        TokenType: 'JWT'
      },
      signal,
      'xbox'
    );
    if (!secret(xsts.Token) || xsts.DisplayClaims?.xui?.[0]?.uhs !== user_hash)
      throw new AuthError('auth-response');
    const started_at = Date.now();
    const login = await post(
      'https://api.minecraftservices.com/launcher/login',
      {
        xtoken: `XBL3.0 x=${user_hash};${xsts.Token}`,
        platform: 'PC_LAUNCHER'
      },
      signal,
      'minecraft'
    );
    if (
      !secret(login.access_token) ||
      !Number.isFinite(login.expires_in) ||
      login.expires_in <= 60 ||
      login.expires_in > 366 * 86400
    )
      throw new AuthError('auth-response');
    const options = { headers: { Authorization: `Bearer ${login.access_token}` } };
    const entitlements = await json(
      `https://api.minecraftservices.com/entitlements/license?requestId=${random_uuid()}`,
      options,
      signal,
      'minecraft'
    );
    if (
      !Array.isArray(entitlements.items) ||
      entitlements.items.some((item) => !item || typeof item.name !== 'string')
    )
      throw new AuthError('auth-response');
    if (!entitlements.items.some((item) => item.name === 'game_minecraft'))
      throw new AuthError('minecraft-ownership');
    const profile = await json(
      'https://api.minecraftservices.com/minecraft/profile',
      options,
      signal,
      'profile'
    );
    if (
      !valid_name(profile.name) ||
      typeof profile.id !== 'string' ||
      !/^[a-f0-9]{32}$/.test(profile.id)
    )
      throw new AuthError('auth-response');
    if (expected_uuid && profile.id !== expected_uuid) throw new AuthError('account-mismatch');
    return {
      id: `microsoft:${profile.id}`,
      kind: 'microsoft',
      name: profile.name,
      uuid: profile.id,
      client_id: validate_client_id(client_id),
      refresh_token: microsoft.refresh_token,
      access_token: login.access_token,
      expires_at: started_at + login.expires_in * 1000
    };
  }

  // With on_code, sign-in uses a device code (shown to the player through on_code) instead of the
  // sign-in window. The code sets its own expiry.
  async function sign_in(signal, on_code) {
    validate_client_id(client_id);
    const controller = new AbortController();
    const timer = on_code ? null : setTimeout(() => controller.abort('expired'), auth_timeout);
    const combined = AbortSignal.any([signal, controller.signal]);
    try {
      if (on_code) return await minecraft(await device_tokens(combined, on_code), combined);
      const { code, verifier, redirect_uri } = await browser_code(combined);
      const value = await post(
        `${authority}/token`,
        {
          client_id,
          grant_type: 'authorization_code',
          code,
          redirect_uri,
          code_verifier: verifier,
          scope
        },
        combined,
        'oauth',
        true
      );
      return await minecraft(token_response(value), combined);
    } catch (error) {
      if (combined.aborted)
        throw new AuthError(combined.reason === 'expired' ? 'auth-expired' : 'auth-canceled');
      throw error instanceof AuthError ? error : new AuthError('account-error');
    } finally {
      clearTimeout(timer);
    }
  }

  async function refresh(profile, signal) {
    if (profile.client_id !== validate_client_id(client_id)) throw new AuthError('auth-config');
    const value = await post(
      `${authority}/token`,
      { client_id, grant_type: 'refresh_token', refresh_token: profile.refresh_token, scope },
      signal,
      'oauth',
      true
    );
    return minecraft(token_response(value, profile.refresh_token), signal, profile.uuid);
  }

  return { sign_in, refresh };
}

module.exports = { create_microsoft_auth, validate_client_id };
