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

## Duo checks

- Duo check: the launcher's left stick (and the D-pad) moves up and down every list (MAIN, IMPORT, SETTINGS and the first-run list), wrapping at the ends, one step per push with no repeat while held; left and right do nothing; A chooses, B goes back; the first item is focused when a page opens. After import the game's own logo (`sUFO50`) shows on the MAIN page; before import the app's text title. The companion screen stays touch only (ADR 0015): the stick does not move anything there.

## Runner faults and the negative-index safety net

- A failed requirement in the runner logs the game code that was running before it stops: code entry, self object and instance, the event's object, the bytecode offset and up to eight callers (`logs/latest.log`, tag `Requirement failed` followed by `in gml_...` / `called from ...`).
- **Shipped builds do not abort on an array write with a negative index.** `engine/build.gradle.kts` passes `-DBS_LENIENT_NEGATIVE_ARRAY_WRITE=ON`: the first such write is logged once with the same context and skipped, later ones are skipped silently. GameMaker itself would stop the game there, so a logged skip always means a runner bug to fix; the net only keeps the player's session alive. Desktop builds leave the option off and stop at the fault.
- `scripts/test-filter-cycle.sh` is the desktop regression test for the RC2 shelf crash. It runs the patched runner headless against your own `data.win` (nothing from the game enters the repo), checks that the game's random number generator never goes negative, and cycles every shelf filter in both directions with wrap-around. Cause of that crash: the runner did `& | ^ << >> ~` in 32 bits where GameMaker uses 64 (`patches/butterscotch/0030`).
