# Twinport UFO 50

Twinport UFO 50 plays **UFO 50** (Mossmouth) on Android from **your own copy** of the game. It runs the game with the open-source [Butterscotch](https://github.com/ButterscotchRunner/Butterscotch) GameMaker runner, with native gamepad support, and shows a touch-only companion screen (INFO, CONTROLS, SHELF) on dual-screen handhelds such as the Retroid Pocket Duo. It is part of the Twinport series of Android ports.

The app contains no game data. The game comes from your own Steam install and never leaves your device. The app has no network access, ads, billing, analytics or updater, and its only permission is `REORDER_TASKS` (it keeps its game window in front of the handheld's launcher).

*UFO 50 is a game by Mossmouth. This project is not affiliated with or endorsed by Mossmouth or Butterscotch. Please buy the game.*

## Install

[![Add Twinport UFO 50 to Obtainium](docs/badge_obtainium.png)](https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fapp%2F%257B%2522id%2522%253A%2522io.github.twinportgames.ufo50%2522%252C%2522url%2522%253A%2522https%253A%252F%252Fgithub.com%252Ftwinportgames%252Ftwinport-ufo50%2522%252C%2522author%2522%253A%2522twinportgames%2522%252C%2522name%2522%253A%2522Twinport%2520UFO%252050%2522%252C%2522additionalSettings%2522%253A%2522%257B%255C%2522apkFilterRegEx%255C%2522%253A%255C%2522%255Etwinport%255C%255C%255C%255C-ufo50-%255B0-9%255D%255B0-9.%255D%252A%255C%255C%255C%255C.apk%2524%255C%2522%257D%2522%257D)

Or download `twinport-ufo50-0.1.0.apk` from the [releases page](https://github.com/twinportgames/twinport-ufo50/releases) and install it. Releases are signed with one Twinport key, so each one installs over the last and keeps your saves. There is no in-app updater yet: use Obtainium, or install the new APK over the old one.

Requirements: an arm64 Android device, Android 11 or newer. Tested on the Retroid Pocket Duo.

## You need your own Steam copy

The app contains no game data. You need your own copy of UFO 50 on Steam: Steam app 1147860, the Windows build.

1. Get the game's folder from your PC (the one that holds `data.win`) onto the device, as a folder or a zip. Put it somewhere the Android file picker can open, such as `Download` or a new folder on the SD card.
2. Open the app and tap **IMPORT FOLDER** (pick the folder that contains `data.win`) or **IMPORT ZIP**.
3. The app copies `data.win`, `options.ini`, the `audiogroup*.dat` sound banks and the `textures`, `ext` and `fonts` folders (about 480 MB). Windows programs and the `steamapps` folder are never copied.
4. Every file is hashed while it is read and again from disk; if anything is wrong the import stops. **VERIFY FILES** in the launcher re-checks later.
5. Tap **PLAY**.

About 480 MB of free space is needed for the game data (it goes to the SD card when there is one). Saves, settings and notes live in the app's private storage: **EXPORT SAVES** in the launcher writes them to a zip, **IMPORT SAVES** restores one.

## Playing

- **Controller:** passed to the game as a real gamepad, so UFO 50 shows its own controller prompts (ADR 0014). In the launcher the D-pad and the left stick move up and down the lists (wrapping), A chooses and B goes back; touch works too.
- **Android Back button:** opens the app menu (Resume, Settings, Save export, Quit to launcher). Controller buttons always go to the game.
- **Companion screen** (second display, touch only): three tabs. In the hub: SHELF (the cartridges, which you can scroll and flick, with a RANDOM button), and INFO and CONTROLS for the cartridge you are on. While a game runs: PLAYING (its cartridge, a session clock, its controls, its goals and its records on one page), INFO, and WINS (the hub info panel's WINS, GARDEN, TIME SPENT and STATISTICS pages). It shows only what the game itself would show. In the launcher the second screen shows the logo and a cartridge you can spin. Everything is drawn from your own game files at run time.
- **Single screen:** everything works with one display; the companion becomes a drawer over the game.
- **Settings:** an optional FPS counter. **REMOVE GAME DATA** keeps your saves.

## Building

`scripts/build.sh` runs the unit tests, then `assembleDebug`. Needs the Twinport toolchains directory (JDK 17, Android SDK, NDK 27.2). `scripts/fetch-butterscotch.sh` fetches Butterscotch at the commit named in `NOTICE` and applies `patches/butterscotch/`. Debug builds also take `--es import_dir <folder>` (a staged install on the device; `scripts/push-staging.sh`).

## Runner faults and the negative-index safety net

- A failed requirement in the runner logs the game code that was running before it stops: code entry, self object and instance, the event's object, the bytecode offset and up to eight callers (`logs/latest.log`, tag `Requirement failed` followed by `in gml_...` / `called from ...`).
- **Shipped builds do not abort on an array write with a negative index.** `engine/build.gradle.kts` passes `-DBS_LENIENT_NEGATIVE_ARRAY_WRITE=ON`: the first such write is logged once with the same context and skipped, later ones are skipped silently. GameMaker itself would stop the game there, so a logged skip always means a runner bug to fix; the net only keeps the player's session alive. Desktop builds leave the option off and stop at the fault.
- `scripts/test-filter-cycle.sh` is the desktop regression test for the shelf crash seen in RC2. It runs the patched runner headless against your own `data.win` (nothing from the game enters the repo), checks that the game's random number generator never goes negative, and cycles every shelf filter in both directions with wrap-around. Cause of that crash: the runner did `& | ^ << >> ~` in 32 bits where GameMaker uses 64 (`patches/butterscotch/0030`).
- `scripts/test-game-start.sh` is the desktop regression test for the RC5 black screen (pick a game on the shelf and nothing is drawn). It starts every game on the shelf headless against your own `data.win` and checks that a frame after the pick is not black; `GAMES="4 23"` limits it to some games. It runs with `BS_AUDIO_DEVICE=null` (`patches/butterscotch/0034`): the real audio backend on a null device. A plain `--headless` run uses the silent backend, which reports every audio group as loaded, and so passed while devices failed. Cause of that black screen: the runner kept loaded audio groups in load order but looked them up by group number, and the game's title screen waits for its music group to report loaded (`patches/butterscotch/0033`).
- `scripts/test-menu-text.sh` is the desktop regression test for the RC6 font mix-up (menus and the shelf drawn in another game's font). It plays Paint Chase, opens START and SETTINGS, returns to the library, and checks that the menu text fits its box and that the shelf's name bar is the same before and after.
- `scripts/test-room-perf.sh` is the desktop regression test for the RC6 slowdown in Golfaria (28 FPS on the Retroid Pocket Duo). It plays the game headless against your own `data.win` with the runner's cross-checks on (`BS_VERIFY_COLLISION_PREFILTER=1`, `BS_VERIFY_DRAW_ORDER=1`: the slow paths run next to the fast ones and any difference is logged), then reports the frame time; `BUDGET_MS=<ms>` makes a slow median a failure. Cause of the slowdown: the room has about 2,900 instances, 16,000 tiles and 19,000 layer elements, and the runner drew every tile whether on screen or not, tested every collision pair, scanned the whole collision grid for each moving instance and searched the layer elements for each instance (`patches/butterscotch/0037` to `0041`).
- `scripts/test-collision-edge.sh` is the desktop regression test for the 0.1.0 collision fault in Mortol (a stone made flush against a wall fell through the floor). It plays Mortol headless against your own `data.win` and checks that the stone stays on the ledge, and that the game's own stone downwarp (an arrow turned to stone inside a wall) still happens. It also runs the native test of the rule: GameMaker 2022.1+ does not count a box overlap that rounds to no pixels.

## Licences in the app

The app is licensed under the **GNU Affero General Public License, version 3** (see `LICENSE`), because Butterscotch is. The complete corresponding source is this repository plus the Butterscotch commit named in `NOTICE`; `scripts/fetch-butterscotch.sh` fetches it and applies `patches/butterscotch/`. The licence texts of the third-party code inside the app are shown in the launcher under **LICENSES** and are in `app/src/main/assets/licenses.txt`.

## AI disclosure

This project's code, documentation and companion designs were written largely with AI coding assistants (Anthropic's Claude), directed, tested on real hardware and approved by a human maintainer. No game assets are included or generated; game content is read from your own copy at run time.

## Credits

- **UFO 50** by Mossmouth (not included).
- **Butterscotch** by the Butterscotch authors, the GameMaker runner this app is built on (AGPL-3.0). Our patches to it are in `patches/butterscotch/`.
- The "Get it on Obtainium" badge (`docs/badge_obtainium.png`) is from [Obtainium](https://github.com/ImranR98/Obtainium) by ImranR98 and contributors, GPL-3.0, unmodified. This project is not affiliated with Obtainium.
- Twinport: the app, the launcher, the import and save tools, the companion screens and the pixel font (original work).
