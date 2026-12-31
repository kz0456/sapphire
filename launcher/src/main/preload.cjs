'use strict';

const { contextBridge: context_bridge, ipcRenderer: ipc_renderer } = require('electron');

async function invoke(channel, ...args) {
  const response = await ipc_renderer.invoke(channel, ...args);
  if (!response.ok) throw new Error(response.error);
  return response.value;
}

function subscribe(channel, callback) {
  const listener = (_, value) => callback(value);
  ipc_renderer.on(channel, listener);
  return () => {
    ipc_renderer.removeListener(channel, listener);
  };
}
context_bridge.exposeInMainWorld(
  'sapphire',
  Object.freeze({
    bootstrap: () => invoke('sapphire:bootstrap'),
    changelog: () => invoke('sapphire:changelog'),
    applyUpdate: () => invoke('sapphire:apply-update'),
    installUpdate: () => invoke('sapphire:install-update'),
    deferUpdate: () => invoke('sapphire:defer-update'),
    copyUpdateCommand: () => invoke('sapphire:copy-update-command'),
    openDownloadPage: () => invoke('sapphire:open-download-page'),
    inspectRuntime: () => invoke('sapphire:inspect-runtime'),
    cancelDownload: () => invoke('sapphire:cancel-download'),
    selectRuntime: () => invoke('sapphire:select-runtime'),
    useIncludedClient: () => invoke('sapphire:use-included-client'),
    saveSettings: (value) => invoke('sapphire:save-settings', value),
    resetSettings: () => invoke('sapphire:reset-settings'),
    deleteGameFiles: () => invoke('sapphire:delete-game-files'),
    signIn: (method) => invoke('sapphire:account-sign-in', method),
    openSignInLink: () => invoke('sapphire:account-link-open'),
    cancelSignIn: () => invoke('sapphire:account-cancel'),
    refreshAccount: () => invoke('sapphire:account-refresh'),
    selectAccount: (id) => invoke('sapphire:account-select', id),
    removeAccount: (id) => invoke('sapphire:account-remove', id),
    copyClientId: () => invoke('sapphire:copy-client-id'),
    launch: () => invoke('sapphire:launch'),
    stop: () => invoke('sapphire:stop'),
    startWarmup: () => invoke('sapphire:warmup-start'),
    cancelWarmup: () => invoke('sapphire:warmup-cancel'),
    warmupLater: () => invoke('sapphire:warmup-later'),
    window: (action) => invoke('sapphire:window', action),
    onState: (callback) => subscribe('sapphire:state', callback),
    onRoute: (callback) => subscribe('sapphire:route', callback)
  })
);
