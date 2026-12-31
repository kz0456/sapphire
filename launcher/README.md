# Launcher

Needs Node 24.19.0 or a later 24.x.

```powershell
npm ci --ignore-scripts --no-audit --no-fund
npm run build
npm run package:win
```

## Installer

After packaging:

```powershell
npx --yes electron-builder@26.0.12 --prepackaged release/Sapphire-win32-x64 --win nsis --x64 --config installer.json --publish never
```

This creates `installer/sapphire-setup.exe`.

## Linux packages

Run `npm run package:linux`, then on Linux:

```sh
bash scripts/linux/package.sh <deb|pacman|rpm> release/Sapphire-linux-x64 <version> <output folder>
```

## Settings for development

- `SAPPHIRE_USER_DATA_DIR`: use another data folder instead of `%APPDATA%/Sapphire`
- `SAPPHIRE_DISABLE_UPDATES=1`: turn off launcher updates

## Translations

Translations are in `src/main/words.txt`. After changing them, run `python scripts/fonts.py <fonts>`.
