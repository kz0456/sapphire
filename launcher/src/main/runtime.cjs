'use strict';

const fs = require('node:fs/promises');
const { createReadStream: create_read_stream } = require('node:fs');
const os = require('node:os');
const { execFile: exec_file } = require('node:child_process');
const path = require('node:path');
const { createHash: create_hash } = require('node:crypto');
const { versions, validatePreferences: validate_preferences } = require('./preferences.cjs');
const { get_build_verification } = require('./verification.cjs');
const { launch_identity } = require('./account-profile.cjs');
const knot_client = 'net.fabricmc.loader.impl.launch.knot.KnotClient';

const account_arguments = {
  '--username': 'auth_player_name',
  '--uuid': 'auth_uuid',
  '--accessToken': 'auth_access_token',
  '--userType': 'auth_user_type',
  '--userProperties': 'auth_user_properties'
};

class ContractError extends Error {
  constructor(code, message) {
    super(message);
    this.code = code;
  }
}

function fail(code, message) {
  throw new ContractError(code, message);
}

function object(value, name) {
  if (!value || typeof value !== 'object' || Array.isArray(value))
    fail('invalid-contract', `${name} must be an object.`);
}

function text(value, name) {
  if (typeof value !== 'string' || !value.trim() || /[\0\r\n]/.test(value))
    fail('invalid-contract', `${name} must be a nonempty single-line string.`);
  return value;
}

// A relative path with forward slashes that stays inside the runtime folder on every system.
function safe_relative_path(value, name) {
  text(value, name);
  if (
    path.isAbsolute(value) ||
    value.includes('\\') ||
    value.split('/').some((part) => !part || part === '..' || part === '.') ||
    /[\x00-\x1f<>:|?*;]/.test(value) ||
    value
      .split('/')
      .some(
        (part) =>
          /[. ]$/.test(part) || /^(?:con|prn|aux|nul|com[1-9]|lpt[1-9])(?:\.|$)/i.test(part)
      )
  )
    fail('unsafe-path', `${name} needs a relative path inside the runtime folder.`);
  return value;
}

function validate_record(record, name) {
  object(record, name);
  safe_relative_path(record.path, `${name}.path`);
  if (typeof record.sha256 !== 'string' || !/^[a-f0-9]{64}$/.test(record.sha256))
    fail('invalid-contract', `${name} needs a lowercase SHA256 digest.`);
}

function validate_contract(contract, platform = process.platform, arch = process.arch) {
  object(contract, 'runtime contract');
  if (platform === 'darwin' && arch !== 'arm64')
    fail('unsupported-platform', 'macOS runtimes require Apple Silicon arm64.');
  if (![1, 2].includes(contract.schemaVersion) || contract.product !== 'Sapphire')
    fail('invalid-contract', 'this is not a Sapphire runtime contract.');
  text(contract.buildId, 'buildId');
  if (contract.workingDirectory !== undefined && !['runtime', 'game'].includes(contract.workingDirectory))
    fail('invalid-contract', 'workingDirectory must be runtime or game.');
  if (contract.closeRequest !== undefined && typeof contract.closeRequest !== 'boolean')
    fail('invalid-contract', 'closeRequest must be a boolean.');
  if (!versions.includes(contract.minecraftVersion))
    fail('invalid-contract', 'unsupported Minecraft version.');
  if (
    !['win32', 'darwin', 'linux'].includes(contract.platform) ||
    !['x64', 'arm64'].includes(contract.arch)
  )
    fail('invalid-contract', 'unsupported runtime platform or architecture.');
  if (contract.platform !== platform || contract.arch !== arch)
    fail('platform-mismatch', `the runtime must target ${platform}/${arch}.`);
  text(contract.mainClass, 'mainClass');
  if (!/^[A-Za-z_$][\w$]*(?:\.[A-Za-z_$][\w$]*)*$/.test(contract.mainClass))
    fail('invalid-contract', 'a valid Java main class is required.');
  if (contract.mainClass === 'net.minecraft.launchwrapper.Launch')
    fail('legacy-forge', 'This client uses Forge. Install the current Sapphire game files.');
  if (contract.schemaVersion === 1 && (contract.mods || contract.defaults || contract.mainClass === knot_client))
    fail('invalid-contract', 'Fabric clients require runtime contract version 2.');
  if (contract.schemaVersion === 2 && (contract.mainClass !== knot_client || contract.javaVersion !== 25 ||
      contract.workingDirectory !== 'game' || contract.authorization?.mode !== 'profile'))
    fail('invalid-contract', 'This client requires Fabric, Java 25 and a player profile.');
  validate_record(contract.java, 'java');
  const java_name = path.posix.basename(contract.java.path);
  if (!(platform === 'win32' ? ['java.exe', 'javaw.exe'] : ['java']).includes(java_name))
    fail('invalid-contract', 'the executable must be the runtime Java binary.');
  if (
    !Array.isArray(contract.classpath) ||
    !contract.classpath.length ||
    contract.classpath.length > 4096
  )
    fail('invalid-contract', 'a nonempty classpath is required.');
  contract.classpath.forEach((record, index) => validate_record(record, `classpath[${index}]`));
  if (!Array.isArray(contract.files) || contract.files.length > 100000)
    fail('invalid-contract', 'files must list the resource files and their hashes.');
  contract.files.forEach((record, index) => validate_record(record, `files[${index}]`));
  object(contract.directories, 'directories');
  for (const key of ['assets', 'natives'])
    validate_record(
      {
        path: contract.directories[key],
        sha256: '0'.repeat(64)
      },
      `directories.${key}`
    );
  object(contract.authorization, 'authorization');
  const account_mode = ['local', 'microsoft', 'profile'].includes(contract.authorization.mode);
  if (!['none', 'required', 'local', 'microsoft', 'profile'].includes(contract.authorization.mode))
    fail('invalid-contract', 'authorization.mode must be none, required, local, microsoft or profile.');
  for (const key of ['jvmArguments', 'gameArguments']) {
    if (!Array.isArray(contract[key]) || contract[key].length > 2048)
      fail('invalid-contract', `${key} must be an array.`);
    contract[key].forEach((item, index) => {
      text(item, `${key}[${index}]`);
      substitute(item, {
        game_directory: '',
        assets_directory: '',
        natives_directory: '',
        version_name: '',
        launcher_name: '',
        launcher_version: '',
        resolution_width: '',
        resolution_height: '',
        ...(account_mode && key === 'gameArguments'
          ? Object.fromEntries(Object.values(account_arguments).map((name) => [name, '']))
          : {})
      });
    });
  }
  const game_dirs = contract.gameArguments.filter((arg) => arg === '--gameDir');
  if (
    game_dirs.length !== 1 ||
    contract.gameArguments[contract.gameArguments.indexOf('--gameDir') + 1] !==
      '${game_directory}' ||
    contract.gameArguments.some((arg) => arg.startsWith('--gameDir='))
  )
    fail(
      'invalid-contract',
      'gameArguments must set --gameDir exactly once to ${game_directory}.'
    );
  for (const [flag, name] of Object.entries(account_arguments)) {
    const token = '${' + name + '}';
    const positions = contract.gameArguments.flatMap((arg, index) =>
      arg === flag ? [index] : []
    );
    if (
      contract.gameArguments.some((arg) => arg.startsWith(`${flag}=`)) ||
      (account_mode
        ? positions.length !== 1 || contract.gameArguments[positions[0] + 1] !== token
        : positions.length !== 0) ||
      contract.gameArguments.some(
        (arg, index) =>
          arg.includes(token) && (arg !== token || contract.gameArguments[index - 1] !== flag)
      )
    )
      fail(
        'invalid-contract',
        'account arguments must use the exact launcher-owned profile flags and placeholders.'
      );
  }
  for (const arg of contract.jvmArguments) {
    if (
      !arg.startsWith('-') ||
      /^(?:-cp$|-classpath$|--class-path(?:=|$)|-jar$|--module(?:=|$)|--source(?:=|$)|-m$|-Xmx|-Xms|-Xmn|-D(?:java\.library\.path|fabric\.addMods|fabric\.modsFolder)(?:=|$))/.test(
        arg
      )
    )
      fail(
        'invalid-contract',
        'the launcher owns the classpath, memory, mod and native directory arguments.'
      );
    if (
      /^(?:-javaagent:|-agent(?:lib|path):|-Xrun|-Xbootclasspath|--(?:patch-module|module-path|upgrade-module-path)(?:=|$)|-p(?:=|$)|-XX:(?:OnError|OnOutOfMemoryError|Flags|VMOptionsFile|SharedArchiveFile)(?:=|$)|-D(?:java\.home|java\.ext\.dirs|java\.endorsed\.dirs|sun\.boot\.library\.path)(?:=|$))/.test(
        arg
      )
    )
      fail(
        'invalid-contract',
        'unsupported JVM option: external code, option files and error commands are not part of this contract.'
      );
  }
  const records = [contract.java, ...contract.classpath, ...contract.files];
  const hashes = new Map();
  for (const record of records) {
    const key = platform === 'win32' ? record.path.toLowerCase() : record.path;
    if (hashes.has(key) && hashes.get(key) !== record.sha256)
      fail('invalid-contract', `conflicting identities for ${record.path}.`);
    hashes.set(key, record.sha256);
  }
  if (contract.schemaVersion === 2) {
    const files = new Set(contract.files.map(record => record.path));
    for (const group of ['common', 'vulkan']) {
      const names = contract.mods?.[group];
      if (!Array.isArray(names) || !names.length ||
          names.some(name => !files.has(name) || !name.startsWith('mods/' + group + '/') || !name.endsWith('.jar')))
        fail('invalid-contract', 'The Fabric mod list must reference checked JARs.');
    }
    if (!Array.isArray(contract.defaults) || contract.defaults.some(name =>
      !files.has(name) || !/^defaults\/[\w.-]+\.json$/.test(name)))
      fail('invalid-contract', 'Game defaults must reference checked configuration files.');
    const { client, assetIndex } = contract.vanilla || {};
    for (const item of [client, assetIndex]) {
      if (!item || !/^https:\/\/(?:piston-data\.mojang\.com|launcher\.mojang\.com|launchermeta\.mojang\.com|piston-meta\.mojang\.com)\//.test(item.url) ||
          !/^[a-f0-9]{40}$/.test(item.sha1) || !Number.isSafeInteger(item.size) || item.size <= 0)
        fail('invalid-contract', 'The Minecraft download metadata is incomplete.');
    }
    if (assetIndex.id !== (contract.minecraftVersion === '1.8.9' ? '1.8' : '1.7.10'))
      fail('invalid-contract', 'The asset index does not match the Minecraft version.');
  }
  return contract;
}

async function confined(root, relative, directory = false) {
  const candidate = path.resolve(root, relative);
  let real;
  try {
    real = await fs.realpath(candidate);
  } catch (error) {
    if (error.code === 'ENOENT')
      fail('missing-file', `missing runtime ${directory ? 'directory' : 'file'}: ${relative}.`);
    throw error;
  }
  const rel = path.relative(root, real);
  if (rel.startsWith(`..${path.sep}`) || rel === '..' || path.isAbsolute(rel))
    fail('unsafe-path', `runtime path leaves its folder: ${relative}.`);
  if (real.includes(path.delimiter))
    fail('unsafe-path', `runtime path contains a Java classpath separator: ${relative}.`);
  const stat = await fs.stat(real);
  if (directory ? !stat.isDirectory() : !stat.isFile())
    fail('invalid-file', `invalid runtime path: ${relative}.`);
  return real;
}

async function digest(filename) {
  const hash = create_hash('sha256');
  for await (const chunk of create_read_stream(filename)) hash.update(chunk);
  return hash.digest('hex');
}

async function read_runtime_contract(
  runtime_root,
  platform = process.platform,
  arch = process.arch
) {
  if (!runtime_root)
    fail('not-configured', 'Choose a Sapphire client folder.');
  let root;
  try {
    root = await fs.realpath(runtime_root);
  } catch (error) {
    if (error.code === 'ENOENT')
      fail('not-configured', 'the selected Sapphire runtime folder is missing.');
    throw error;
  }
  if (root.includes(path.delimiter))
    fail('unsafe-path', 'the runtime folder contains a Java classpath separator.');
  const descriptor = await confined(root, 'sapphire-runtime.json');
  if ((await fs.stat(descriptor)).size > 4 * 1024 * 1024)
    fail('invalid-contract', 'the runtime contract exceeds 4 MiB.');
  let contract, descriptor_data;
  try {
    descriptor_data = await fs.readFile(descriptor);
    contract = JSON.parse(descriptor_data.toString('utf8'));
  } catch (error) {
    fail('invalid-contract', `cannot parse sapphire-runtime.json: ${error.message}`);
  }
  validate_contract(contract, platform, arch);
  return { root, contract, descriptor_data };
}

async function read_runtime_version(runtime_root) {
  const { contract } = await read_runtime_contract(runtime_root);
  return contract.minecraftVersion;
}

// Downloads carry no permissions. Java itself and the helper it starts other programs with need to be executable.
async function make_executable(root, contract, records) {
  const helper = path.posix.join(path.posix.dirname(path.posix.dirname(contract.java.path)), 'lib/jspawnhelper');
  for (const name of [contract.java.path, helper]) {
    if (!records.has(name)) continue;
    const filename = await confined(root, name);
    const { mode } = await fs.stat(filename);
    if ((mode & 0o100) === 0) await fs.chmod(filename, mode | 0o755);
  }
}

/**
 * Hashes every file the contract lists. state (verified-state.cjs): a folder whose files are unchanged
 * since they last hashed correctly is accepted without hashing, unless full. quick: only that
 * comparison, null when it cannot vouch for the folder.
 */
async function verify_runtime(runtime_root, version, platform, arch, { state, full = false, quick = false } = {}) {
  const { root, contract, descriptor_data } = await read_runtime_contract(runtime_root, platform, arch);
  if (contract.minecraftVersion !== version)
    fail(
      'version-mismatch',
      `This folder contains Minecraft ${contract.minecraftVersion}. Choose a folder for ${version}.`
    );
  if (contract.authorization.mode === 'required')
    fail(
      'authorization-required',
      'This runtime requires an unsupported sign-in method. Choose a Sapphire client.'
    );
  const directories = {
    assets: await confined(root, contract.directories.assets, true),
    natives: await confined(root, contract.directories.natives, true)
  };
  const records = new Map(
    [contract.java, ...contract.classpath, ...contract.files].map((record) => [
      record.path,
      record
    ])
  );
  const contract_hash = create_hash('sha256').update(descriptor_data).digest('hex');
  const names = [...records.keys()];
  if (state && !full && (await state.unchanged(root, contract_hash, names)))
    return {
      root,
      contract,
      paths: new Map(names.map((name) => [name, path.join(root, ...name.split('/'))])),
      directories,
      contract_hash,
      checkedFiles: records.size,
      quick: true
    };
  if (quick) return null;
  if (contract.platform !== 'win32') await make_executable(root, contract, records);
  const before = state ? await state.snapshot(root, names) : null;
  const paths = new Map();
  try {
    for (const record of records.values()) {
      const filename = await confined(root, record.path);
      if ((await digest(filename)) !== record.sha256)
        fail(
          'hash-mismatch',
          `SHA256 mismatch: ${record.path}. restore the runtime from its trusted build.`
        );
      paths.set(record.path, filename);
    }
  } catch (error) {
    await state?.forget(root);
    throw error;
  }
  await state?.remember(root, contract_hash, names, before);
  return {
    root,
    contract,
    paths,
    directories,
    contract_hash,
    checkedFiles: records.size
  };
}

function public_failure(error) {
  const unavailable = [
    'not-configured',
    'missing-file',
    'version-mismatch',
    'authorization-required',
    'platform-mismatch'
  ];
  return {
    state: unavailable.includes(error.code) ? 'unavailable' : 'error',
    code: error.code || 'runtime-error',
    message: error.message
  };
}

// options: see verify_runtime. With quick, null when the folder needs hashing.
async function inspect_runtime(runtime_root, version, options = {}) {
  try {
    const verified = await verify_runtime(runtime_root, version, undefined, undefined, options);
    if (!verified) return null;
    const { contract, contract_hash, checkedFiles: checked_files } = verified;
    const verification = get_build_verification(contract.buildId, contract_hash);
    return {
      state: verification.launch_allowed ? 'ready' : 'prepared',
      code: 'files-verified',
      message: verification.launch_allowed
        ? 'Ready to play.'
        : 'Select a checked Sapphire runtime.',
      buildId: contract.buildId,
      contractHash: contract_hash,
      version: contract.minecraftVersion,
      accountMode: contract.authorization.mode,
      supportsWarmup: contract.schemaVersion === 2,
      checkedFiles: checked_files
    };
  } catch (error) {
    return public_failure(error);
  }
}

function substitute(argument, variables) {
  if (argument.replace(/\$\{[^}]+\}/g, '').includes('${'))
    fail('unsupported-placeholder', 'incomplete or empty runtime argument placeholder.');
  return argument.replace(/\$\{([^}]+)\}/g, (_, key) => {
    if (!Object.hasOwn(variables, key))
      fail(
        'unsupported-placeholder',
        `unsupported runtime argument placeholder: ${key}. no account values are synthesized.`
      );
    return String(variables[key]);
  });
}

// G1 with a 5 ms pause goal and a young generation held to 2-10% of the heap: frequent, short
// young collections. With a 50 ms goal G1 grew the young generation of an 8 GB heap until each
// collection stopped the game for 14-47 ms, the longest frames of a lobby profile. In the
// windowless bench these settings kept every pause at 1-4 ms and were as fast or faster than the
// 50 ms goal. ZGC had no pauses but cost 5-25% of the frame rate and gave longer slow frames on
// 1.8.9. The heap starts at full size so it never grows mid-game.
const g1_arguments = Object.freeze([
  '-XX:+UseG1GC',
  '-XX:MaxGCPauseMillis=5',
  '-XX:+UnlockExperimentalVMOptions',
  '-XX:G1NewSizePercent=2',
  '-XX:G1MaxNewSizePercent=10',
  '-XX:+ParallelRefProcEnabled',
  '-XX:+DisableExplicitGC',
  '-XX:-OmitStackTraceInFastThrow'
]);

function collector_arguments() {
  return g1_arguments;
}

function memory_arguments(settings) {
  const args = [`-Xmx${settings.ram}M`, `-Xms${settings.ram}M`];
  // With a fixed heap, Java still waits until first use to touch each page by default.
  if (settings.preallocate) {
    if (settings.ram * 1024 * 1024 < os.freemem()) args.push('-XX:+AlwaysPreTouch');
    else console.warn('Skipping heap preallocation because it would use all available physical memory.');
  }
  return args;
}

function mod_arguments(contract, resolve) {
  if (!contract.mods) return [];
  const names = [...contract.mods.common, ...contract.mods.vulkan];
  return [`-Dfabric.addMods=${names.map(resolve).join(path.delimiter)}`];
}

// Java cannot open files with special characters in their name, such as resource packs with colors, without a UTF-8
// locale. A single locale that is set but not installed already turns it off.
function utf8_locale(env) {
  return new Promise(resolve => {
    exec_file('locale', ['charmap'], { env, timeout: 5000 }, (error, charmap, warnings) => {
      resolve(!error && charmap.trim() === 'UTF-8' && !warnings.trim());
    });
  });
}

// stage is told which step is about to run: files, then account when the client needs one.
async function plan_launch(runtime_root, value, user_data, get_profile, stage = () => {}, state = null, launcher_version = 'unknown') {
  const settings = validate_preferences(value);
  stage('files');
  const verified = await verify_runtime(runtime_root, settings.version, undefined, undefined, { state });
  const { root, contract, paths, directories } = verified;
  const game_directory = path.join(user_data, 'game', settings.version);
  const account_mode = contract.authorization.mode;
  const needs_account = ['local', 'microsoft', 'profile'].includes(account_mode);
  if (needs_account) stage('account');
  const identity = needs_account
    ? launch_identity(
        typeof get_profile === 'function' ? await get_profile() : null,
        settings.version,
        account_mode
      )
    : {};
  const variables = {
    game_directory: game_directory,
    assets_directory: directories.assets,
    natives_directory: directories.natives,
    version_name: settings.version,
    launcher_name: 'Sapphire',
    launcher_version,
    resolution_width: settings.width,
    resolution_height: settings.height
  };
  const args = [
    ...collector_arguments(settings, contract),
    `-Djava.library.path=${variables.natives_directory}`,
    ...memory_arguments(settings),
    ...mod_arguments(contract, name => paths.get(name)),
    ...contract.jvmArguments.map((arg) => substitute(arg, variables)),
    '-cp',
    [...new Set(contract.classpath.map((record) => paths.get(record.path)))].join(
      path.delimiter
    ),
    contract.mainClass,
    ...contract.gameArguments.map((arg) => substitute(arg, { ...variables, ...identity })),
    ...(settings.fullscreen
      ? ['--fullscreen']
      : ['--width', String(settings.width), '--height', String(settings.height)])
  ];
  const env = {
    ...process.env
  };
  const injected_options = new Set([
    'JAVA_TOOL_OPTIONS',
    '_JAVA_OPTIONS',
    'JDK_JAVA_OPTIONS',
    'NODE_OPTIONS'
  ]);
  for (const key of Object.keys(env))
    if (injected_options.has(key.toUpperCase())) delete env[key];
  if (process.platform === 'linux' && !await utf8_locale(env)) env.LC_ALL = 'C.UTF-8';
  return {
    executable: paths.get(contract.java.path),
    args,
    cwd: contract.workingDirectory === 'game' ? game_directory : root,
    gameDirectory: game_directory,
    accountMode: account_mode,
    closeRequest: contract.closeRequest === true,
    env,
    contractHash: verified.contract_hash,
    buildId: contract.buildId
  };
}

module.exports = {
  ContractError,
  validateContract: validate_contract,
  readRuntimeVersion: read_runtime_version,
  verifyRuntime: verify_runtime,
  inspectRuntime: inspect_runtime,
  planLaunch: plan_launch,
  readRuntimeContract: read_runtime_contract,
  collector_arguments,
  memory_arguments,
  mod_arguments,
  knot_client,
  publicFailure: public_failure,
  safeRelativePath: safe_relative_path,
  substitute
};
