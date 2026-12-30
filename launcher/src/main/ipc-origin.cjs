'use strict';

function verify_ipc_sender(event, window) {
  if (!window || window.isDestroyed() || event.sender !== window.webContents)
    throw new Error('unsupported launcher caller.');

  const frame = event.senderFrame;
  const main_frame = window.webContents.mainFrame;
  // Different wrappers can identify the same Electron frame.
  if (
    !frame ||
    !main_frame ||
    frame.detached ||
    !Number.isInteger(frame.processId) ||
    !Number.isInteger(frame.routingId) ||
    frame.processId !== main_frame.processId ||
    frame.routingId !== main_frame.routingId
  )
    throw new Error('unsupported launcher caller.');

  let url;
  try {
    url = new URL(frame.url);
  } catch {
    throw new Error('unsupported launcher caller.');
  }

  if (
    url.protocol !== 'sapphire-app:' ||
    url.hostname !== 'launcher' ||
    url.username ||
    url.password ||
    url.port ||
    url.pathname !== '/index.html' ||
    url.search
  )
    throw new Error('unsupported launcher caller.');
}

module.exports = { verify_ipc_sender };
