import { packager } from '@electron/packager';
import { fileURLToPath as file_url_to_path } from 'node:url';
import path from 'node:path';
import { access, mkdir, readFile, writeFile } from 'node:fs/promises';

const platform = process.argv[2] || 'win32';
if (!['win32', 'linux'].includes(platform)) throw new Error('the platform must be win32 or linux.');
const executable = platform === 'win32' ? 'Sapphire.exe' : 'sapphire';
const root = file_url_to_path(new URL('../', import.meta.url));
const { version } = JSON.parse(await readFile(path.join(root, 'dist/package.json'), 'utf8'));
const output_root = process.env.SAPPHIRE_PACKAGE_OUT || path.join(root, 'release');
if (!path.isAbsolute(output_root) || !path.resolve(output_root).startsWith(root))
  throw new Error('the package output must stay within this project.');
await access(path.join(root, 'dist/main/main.cjs'));
const temporary_root = path.join(root, '.cache/package-temp');
await mkdir(temporary_root, {
  recursive: true
});
process.env.TEMP = temporary_root;
process.env.TMP = temporary_root;
const outputs = await packager({
  dir: path.join(root, 'dist'),
  out: output_root,
  name: 'Sapphire',
  executableName: path.parse(executable).name,
  appBundleId: 'sapphire.launcher',
  appVersion: version,
  buildVersion: version,
  electronVersion: '45.2.1',
  platform,
  arch: 'x64',
  asar: true,
  overwrite: false,
  prune: false,
  icon: path.join(root, 'assets/sapphire.ico'),
  download: {
    cacheRoot: path.join(root, '.cache/electron')
  },
  win32metadata: {
    CompanyName: 'Sapphire',
    FileDescription: 'Sapphire',
    ProductName: 'Sapphire',
    OriginalFilename: 'Sapphire.exe'
  }
});
// Electron fuses: switches compiled into the executable. Off by default they let anyone run the
// launcher as plain Node, attach a debugger, or load an edited app.asar. Packager has already written
// app.asar's hash into the Windows executable, so integrity checking can be switched on there. Electron
// has no such check on Linux.
const FUSE_SENTINEL = Buffer.from('dL7pKGdnNz796PbbjQWNKmHXBZaB9tsX');
const FUSES = {
  // RunAsNode
  0: '0',
  // EnableCookieEncryption
  1: '1',
  // EnableNodeOptionsEnvironmentVariable
  2: '0',
  // EnableNodeCliInspectArguments
  3: '0',
  // EnableEmbeddedAsarIntegrityValidation
  4: platform === 'win32' ? '1' : '0',
  // OnlyLoadAppFromAsar
  5: '1',
  // GrantFileProtocolExtraPrivileges
  7: '0'
};
for (const output of outputs) {
  const exe = path.join(output, executable);
  const data = await readFile(exe);
  const at = data.indexOf(FUSE_SENTINEL);
  if (at < 0 || data.indexOf(FUSE_SENTINEL, at + 1) >= 0)
    throw new Error(`${executable} must hold exactly one Electron fuse wire.`);
  const wire = at + FUSE_SENTINEL.length;
  if (data[wire] !== 1) throw new Error(`Unknown Electron fuse wire version ${data[wire]}.`);
  const count = data[wire + 1];
  for (const [index, value] of Object.entries(FUSES)) {
    if (Number(index) >= count) throw new Error(`Electron fuse ${index} is missing from ${executable}.`);
    data[wire + 2 + Number(index)] = value.charCodeAt(0);
  }
  await writeFile(exe, data);
}
console.log(
  JSON.stringify(
    {
      outputs,
      fuses: FUSES,
      executed: false,
      signed: false,
      installer: false
    },
    null,
    2
  )
);
