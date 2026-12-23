#!/usr/bin/env bash
# Desktop regression test for "pick a game on the shelf and the screen stays black" (RC5).
# Runs the patched Butterscotch headless against YOUR OWN data.win. For each game it walks a fresh profile to the shelf with
# recorded key presses, picks the game and checks that a frame taken after the pick's own transition is not black: the
# game's title (or, for a game without one, the game) is drawn. The title screen waits, black, until the game's music
# group reports loaded; in RC5 that never happened for 48 of the 50 games.
# The runs use the real audio backend on miniaudio's null device (BS_AUDIO_DEVICE=null). A plain --headless run uses the
# silent backend, which answers "loaded" for every audio group and so cannot see this class of bug.
#
# Usage: scripts/test-game-start.sh [path/to/data.win]
#   default data.win: $TWINPORT_UFO50_DATA, else ../recomp-building/game-files/ufo50/data.win
#   GAMES="4 23 48"            shelf numbers to test (default: all 50)
#   JOBS=2                     runs in parallel (each one preloads the game's textures: about 1 GB of memory per run)
#   KEEP=<folder>              keep each run's log and frames there (default: a temporary folder, removed at the end)
#   BUTTERSCOTCH_BIN=<binary>  use an existing desktop runner instead of building one (macOS build, cmake, about 1 minute)
# Needs uv (the frame check runs Pillow through `uv run`). Nothing from the game is written into the repo.
# The build and the sweep are heavy jobs: on the Twinport Mac wrap this script in /tmp/build-lock.sh.
set -euo pipefail
HERE="$(cd "$(dirname "$0")/.." && pwd)"
DATA="${1:-${TWINPORT_UFO50_DATA:-$HERE/../recomp-building/game-files/ufo50/data.win}}"
[ -f "$DATA" ] || { echo "data.win not found: $DATA" >&2; exit 2; }
GAMES="${GAMES:-$(seq 1 50 | tr '\n' ' ')}"
JOBS="${JOBS:-2}"
if [ -n "${KEEP:-}" ]; then WORK="$KEEP"; mkdir -p "$WORK"; else
    WORK="$(mktemp -d "${TMPDIR:-/tmp}/twinport-uf-starttest.XXXXXX")"; trap 'rm -rf "$WORK"' EXIT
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
fi

# 1. The loaded-audio-group table itself.
sh "$HERE/third_party/butterscotch/tests/native/run_audio_group_table_test.sh"

# 2. Start each game. Keys: 90 is the game's default action key, 88 the second one, 13 Enter, 39 Right, 40 Down.
#    Each key is held for 3 frames. Frame numbers fit a fresh save folder and --seed 1: the shelf is up by frame 4400.
SHOTS="5150 5290"; END=5300   # the pick is at 4600; its orange transition is over by 5000
run_one() {
    n=$1; d="$WORK/g$(printf %02d "$n")"; rm -rf "$d"; mkdir -p "$d/save"
    idx=$((n-1)); col=$((idx%10)); row=$((idx/10))
    ev=""; f=100; while [ $f -lt 4000 ]; do ev="$ev $f:90 $((f+15)):88 $((f+30)):13"; f=$((f+45)); done   # through the intro to the logo
    ev="$ev 4000:90 4030:90"                                                                            # logo, then the new profile
    f=4250
    i=0; while [ $i -lt $col ]; do ev="$ev $f:39"; f=$((f+20)); i=$((i+1)); done
    i=0; while [ $i -lt $row ]; do ev="$ev $f:40"; f=$((f+20)); i=$((i+1)); done
    ev="$ev 4600:90 4700:90 4800:90 4900:90"                                                            # pick, then confirm the cartridge card
    perl -e '($end,$ev)=@ARGV; for (split " ",$ev){($f,$k)=split ":"; push @{$p{$f}},$k; push @{$r{$f+3}},$k}
      print "{".join(",",map{"\"$_\":{\"keysPressed\":[".join(",",@{$p{$_}||[]})."],\"keysReleased\":[".join(",",@{$r{$_}||[]})."]}"}0..$end)."}"' \
        "$END" "$ev" > "$d/inputs.json"
    shots=""; for s in $SHOTS; do shots="$shots --screenshot-at-frame $s"; done
    # shellcheck disable=SC2086
    BS_AUDIO_DEVICE=null "$BIN" "$DATA" --headless --seed 1 --playback-inputs "$d/inputs.json" --exit-at-frame "$END" \
        --save-folder "$d/save" --screenshot "$d/f%d.png" $shots > "$d/log.txt" 2>&1
    echo $? > "$d/rc"
}
export -f run_one; export WORK BIN DATA SHOTS END
# shellcheck disable=SC2086
printf '%s\n' $GAMES | xargs -P "$JOBS" -I{} bash -c 'run_one {}'

# 3. Verdicts.
cat > "$WORK/frames.py" <<'PY'
import sys
from PIL import Image
best = 0.0
for path in sys.argv[1:]:
    try:
        px = list(Image.open(path).convert("L").resize((96, 54)).getdata())
    except OSError:
        continue
    best = max(best, sum(1 for v in px if v > 8) / len(px))
print(f"{best:.3f}")
PY
FAILED=0
printf '%-5s %-8s %-28s %s\n' game verdict "room at the end" "lit share of the brightest frame"
for n in $GAMES; do
    d="$WORK/g$(printf %02d "$n")"; verdict=draws
    room=$(grep -a 'Room changed: rmTitleScreens' "$d/log.txt" | head -1 | sed -E 's/.*-> ([A-Za-z0-9_]+).*/\1/' || true)
    lit=$(uv run -q --with pillow python "$WORK/frames.py" "$d"/f*.png 2>/dev/null || echo 0.000)
    [ "$(cat "$d/rc")" = 0 ] || verdict="exit-$(cat "$d/rc")"
    if grep -a -q 'Requirement failed' "$d/log.txt"; then verdict=fault; fi
    [ -n "$room" ] || room="rmTitleScreens"
    awk -v l="$lit" 'BEGIN{exit !(l < 0.01)}' && [ "$verdict" = draws ] && verdict=BLACK
    [ "$verdict" = draws ] || FAILED=$((FAILED+1))
    printf '%-5s %-8s %-28s %s\n' "$(printf %02d "$n")" "$verdict" "$room" "$lit"
done
[ "$FAILED" -eq 0 ] || { echo "FAIL: $FAILED game(s) did not start and draw" >&2; exit 1; }
echo "PASS: every game tested drew after it was picked"
