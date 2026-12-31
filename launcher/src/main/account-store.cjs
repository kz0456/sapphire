'use strict';

const fs = require('node:fs/promises');
const path = require('node:path');
const { randomBytes: random_bytes } = require('node:crypto');
const { AuthError } = require('./auth-error.cjs');

function create_account_store(root, safe_storage, platform = process.platform) {
  const directory = path.join(root, 'accounts');

  async function available() {
    try {
      // without a keyring on Linux, only the permissions of the file protect it, as in other launchers
      if (!safe_storage || !(await safe_storage.isAsyncEncryptionAvailable()))
        throw new AuthError('secure-storage-unavailable');
    } catch {
      throw new AuthError('secure-storage-unavailable');
    }
  }

  async function read(name) {
    try {
      const filename = path.join(directory, name);
      if ((await fs.stat(filename)).size > 4 * 1024 * 1024) throw new AuthError('account-data');
      return await fs.readFile(filename);
    } catch (error) {
      if (error.code === 'ENOENT') return null;
      throw new AuthError(error instanceof AuthError ? error.code : 'account-storage');
    }
  }

  async function write(name, bytes) {
    const filename = path.join(directory, name);
    const temporary = `${filename}.${random_bytes(8).toString('hex')}.tmp`;
    try {
      await fs.mkdir(directory, { recursive: true, mode: 0o700 });
      await fs.writeFile(temporary, bytes, { mode: 0o600, flag: 'wx' });
      await fs.rename(temporary, filename);
    } catch {
      throw new AuthError('account-storage');
    } finally {
      await fs.rm(temporary, { force: true }).catch(() => {});
    }
  }

  function parse(bytes) {
    try {
      return JSON.parse(bytes);
    } catch {
      throw new AuthError('account-data');
    }
  }

  return {
    available,
    async read_local() {
      const bytes = await read('profiles.json');
      return bytes ? parse(bytes.toString('utf8')) : { version: 1, selected: '', profiles: [] };
    },
    async write_local(value) {
      await write('profiles.json', JSON.stringify(value) + '\n');
    },
    async read_microsoft() {
      const bytes = await read('microsoft.bin');
      if (!bytes) return { version: 1, profiles: [] };
      await available();
      const decrypted = await safe_storage.decryptStringAsync(bytes).catch(() => {
        throw new AuthError(platform === 'linux' ? 'keyring-locked' : 'account-storage');
      });
      try {
        const value = parse(decrypted.result);
        if (decrypted.shouldReEncrypt) await this.write_microsoft(value);
        return value;
      } catch (error) {
        throw new AuthError(error instanceof AuthError ? error.code : 'account-storage');
      }
    },
    async write_microsoft(value) {
      await available();
      try {
        await write(
          'microsoft.bin',
          await safe_storage.encryptStringAsync(JSON.stringify(value))
        );
      } catch (error) {
        throw new AuthError(error instanceof AuthError ? error.code : 'account-storage');
      }
    }
  };
}

module.exports = { create_account_store };
