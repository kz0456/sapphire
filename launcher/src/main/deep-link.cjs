'use strict';

function parse_deep_link(text) {
  const url = new URL(text);
  if (url.protocol !== 'sapphire:' || url.username || url.password || url.port)
    throw new Error('unsupported Sapphire link.');
  const pages = new Set(['home', 'settings', 'about']);
  if (url.hostname === 'open') {
    const page = (url.searchParams.get('selectedPage') || 'home').toLowerCase();
    if (!pages.has(page)) throw new Error('unknown launcher page.');
    return {
      route: page === 'home' ? '/' : `/${page}`
    };
  }
  if (url.hostname === 'connect')
    throw new Error(
      'Server links are not supported.'
    );
  if (url.hostname === 'launch') {
    const query = new URLSearchParams(url.search || url.pathname.replace(/^\//, ''));
    for (const key of query.keys())
      if (key !== 'version') throw new Error(`unsupported launch option: ${key}.`);
    const version = query.get('version');
    if (version && !['1.7.10', '1.8.9'].includes(version))
      throw new Error('unsupported Minecraft version.');
    return {
      route: '/',
      ...(version
        ? {
            version
          }
        : {}),
      message: 'Review your launch settings, then select Launch.'
    };
  }
  throw new Error('unknown Sapphire link action.');
}

module.exports = {
  parseDeepLink: parse_deep_link
};
