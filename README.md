# Twinport UFO 50

An Android app that plays **UFO 50** (Mossmouth, GameMaker VM build) from **your own copy** of the game, using the [Butterscotch](https://github.com/ButterscotchRunner/Butterscotch) GameMaker runner. Part of the Twinport series. Structure and import code come from `twinport-zeroranger`.

**Status: spike.** Boots to the hub and plays Barbuta at 59 FPS on the Retroid Pocket Duo (debug build). Local repo only.

- Package `io.github.twinportgames.ufo50`, arm64 only, Android 11 or newer (minSdk 30).
- Licence: **AGPL-3.0** (see `LICENSE` and `NOTICE`); the full source of every build is this repository plus `patches/butterscotch/`.
- **No game data is included or published.** You import the game from your own Steam install. No network permission, ads, billing, analytics or updater.

## Importing your game

In the app tap **IMPORT FOLDER** (the Steam folder that holds `data.win`) or **IMPORT ZIP**. Copied: `data.win`, `options.ini`, `audiogroup*.dat`, and the `textures`, `ext` and `fonts` folders with their structure (about 480 MB). Not copied: Windows programs, `steamapps`, `SAVEDATA`. Every file is hashed while read and again from disk; **VERIFY FILES** re-checks later.

Debug builds also take `--es import_dir <folder>` (a staged install on the device; `scripts/push-staging.sh`).

## Playing

Controller goes to the game as a real gamepad (ADR 0014). Android Back opens the in-app menu (Resume, Settings, Save export, Quit). Companion screen: a placeholder (PAUSE, FPS); its design is not decided.

## Building

`scripts/build.sh` (runs the unit tests, then `assembleDebug`). Needs the Twinport toolchains directory (JDK 17, Android SDK, NDK 27.2).
