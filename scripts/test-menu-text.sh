#!/usr/bin/env bash
# Desktop regression test for "the menus are drawn in another game's font" (RC6).
# The game sets a font only when font_exists says it exists. The runner left that answer to stale heap bytes for the
# fonts the game makes itself, so some fonts could never be set: Paint Chase's 16 px font then stayed for the pause
# menu, the shelf and every later game.
# The test runs the patched Butterscotch headless against YOUR OWN data.win: shelf, Paint Chase, a course, START,
# SETTINGS, back to the library. It checks that
#   1. the native font test passes (a font from font_add_sprite* exists),
#   2. the SETTINGS menu's text stays inside its box,
#   3. the shelf's name bar is drawn in the 8 px font, and is the same picture before and after the round trip.
#
# Usage: scripts/test-menu-text.sh [path/to/data.win]
#   default data.win: $TWINPORT_UFO50_DATA, else ../recomp-building/game-files/ufo50/data.win
#   KEEP=<folder>              keep the run's log and frames there (default: a temporary folder, removed at the end)
#   BUTTERSCOTCH_BIN=<binary>  use an existing desktop runner instead of building one (macOS build, cmake, about 1 minute)
# Needs uv (the frame check runs Pillow through `uv run`). Nothing from the game is written into the repo.
set -euo pipefail
HERE="$(cd "$(dirname "$0")/.." && pwd)"
DATA="${1:-${TWINPORT_UFO50_DATA:-$HERE/../recomp-building/game-files/ufo50/data.win}}"
[ -f "$DATA" ] || { echo "data.win not found: $DATA" >&2; exit 2; }
if [ -n "${KEEP:-}" ]; then WORK="$KEEP"; mkdir -p "$WORK"; else
    WORK="$(mktemp -d "${TMPDIR:-/tmp}/twinport-uf-menutext.XXXXXX")"; trap 'rm -rf "$WORK"' EXIT
fi

BIN="${BUTTERSCOTCH_BIN:-}"
if [ -z "$BIN" ]; then
    "$HERE/scripts/fetch-butterscotch.sh" >/dev/null
    # The repo path may hold spaces, which CMake dislikes: build through a symlink.
    LINK="${TMPDIR:-/tmp}/twinport-uf-desktop-src"; OUT="${TMPDIR:-/tmp}/twinport-uf-desktop-build"
    ln -sfn "$HERE/third_party/butterscotch" "$LINK"
    cmake -S "$LINK" -B "$OUT" -DPLATFORM=cli -DBACKEND=appkit -DCMAKE_BUILD_TYPE=Release -DVIDEO_BACKEND=none >/dev/null
    cmake --build "$OUT" -j2 > "$WORK/build.log" 2>&1 || { tail -30 "$WORK/build.log" >&2; exit 1; }
    BIN="$OUT/butterscotch"
    # 1. The run-time font slot itself.
    sh "$HERE/third_party/butterscotch/tests/native/run_font_runtime_test.sh"
fi

# 2. The round trip. Keys: 90 action, 88 back, 13 Enter, 27 Escape (START), 38 Up, 39 Right, 40 Down; each held 3 frames.
#    Frame numbers fit a fresh save folder and --seed 1 (as in test-game-start.sh): the shelf is up by frame 4400.
BEFORE=4580; SETTINGS=6190; AFTER=6800; END=6810
d="$WORK/run"; rm -rf "$d"; mkdir -p "$d/save"
ev=""; f=100; while [ $f -lt 4000 ]; do ev="$ev $f:90 $((f+15)):88 $((f+30)):13"; f=$((f+45)); done   # through the intro to the logo
ev="$ev 4000:90 4030:90"                                    # logo, then the new profile
ev="$ev 4250:39 4270:39 4290:39"                            # to game 04, Paint Chase
ev="$ev 4600:90 4700:90 4800:90 4900:90"                    # pick, then confirm the cartridge card
ev="$ev 5350:90 5450:90 5550:90"                            # 1 PLAYER: the course card is drawn in the game's 16 px font
ev="$ev 5900:27 6000:38 6020:38 6040:38 6100:90"            # START, up to SETTINGS, open it
ev="$ev 6200:88 6300:40 6320:40 6340:40 6360:40 6380:40 6450:90 6550:90"   # back, down to Back to Library, confirm twice
perl -e '($end,$ev)=@ARGV; for (split " ",$ev){($f,$k)=split ":"; push @{$p{$f}},$k; push @{$r{$f+3}},$k}
  print "{".join(",",map{"\"$_\":{\"keysPressed\":[".join(",",@{$p{$_}||[]})."],\"keysReleased\":[".join(",",@{$r{$_}||[]})."]}"}0..$end)."}"' \
    "$END" "$ev" > "$d/inputs.json"
BS_AUDIO_DEVICE=null "$BIN" "$DATA" --headless --seed 1 --playback-inputs "$d/inputs.json" --exit-at-frame "$END" \
    --save-folder "$d/save" --screenshot "$d/f%d.png" --screenshot-at-frame $BEFORE --screenshot-at-frame $SETTINGS \
    --screenshot-at-frame $AFTER > "$d/log.txt" 2>&1 || { echo "FAIL: the runner exited with an error" >&2; tail -5 "$d/log.txt" >&2; exit 1; }

# 3. Verdict. The game draws 384 x 216; the window is a whole multiple of it.
cat > "$WORK/frames.py" <<'PY'
import sys
from PIL import Image

def native(path):
    return Image.open(path).convert("RGB").resize((384, 216), Image.NEAREST)

def text_colour(p):  # white text, or the selected row's yellow
    return p[0] > 200 and p[1] > 200

before, settings, after = (native(p) for p in sys.argv[1:4])
fails = []

# The SETTINGS box spans x 73..310. Its text must not run out of it (the stars around it are blue).
px = settings.load()
out = sum(1 for y in range(30, 190) for x in list(range(0, 70)) + list(range(314, 384)) if text_colour(px[x, y]))
if out: fails.append(f"SETTINGS: {out} text pixels outside the menu box")
inside = sum(1 for y in range(30, 190) for x in range(80, 304) if text_colour(px[x, y]))
if inside < 300: fails.append(f"SETTINGS: the menu is not on screen ({inside} text pixels)")

# The shelf's name bar ("04 PAINT CHASE"): the 8 px font ends at row 211; a 16 px font runs to the screen's edge.
for name, im in (("before", before), ("after", after)):
    px = im.load()
    low = sum(1 for y in range(212, 216) for x in range(4, 180) if text_colour(px[x, y]))
    text = sum(1 for y in range(202, 211) for x in range(4, 180) if text_colour(px[x, y]))
    if low: fails.append(f"shelf {name}: the name bar's text is too tall ({low} pixels below its line)")
    if text < 100: fails.append(f"shelf {name}: no name in the bar ({text} text pixels)")

# The same bar, before and after the game and its menus.
box = (0, 200, 150, 216)
if before.crop(box).tobytes() != after.crop(box).tobytes():
    fails.append("shelf: the name bar changed after the round trip")

for f in fails: print("FAIL " + f)
if not fails: print("menu text: SETTINGS fits its box, the shelf bar is the same before and after")
sys.exit(1 if fails else 0)
PY
uv run --no-project --with pillow python "$WORK/frames.py" "$d/f$BEFORE.png" "$d/f$SETTINGS.png" "$d/f$AFTER.png"
