#!/usr/bin/env bash
# Desktop regression test for "a game with a large room runs slowly" (RC6: Golfaria dropped to 28 FPS on the Retroid Pocket Duo).
# Runs the patched Butterscotch headless against YOUR OWN data.win, walks a fresh profile to the shelf, picks Golfaria
# (shelf number 18: a 3872x3440 room with about 2,900 instances, 16,000 legacy tiles and 19,000 layer elements) and plays
# scripted input for 4,000 frames. It checks three things:
#   1. the runner's own cross-checks stay silent: with BS_VERIFY_COLLISION_PREFILTER=1 and BS_VERIFY_DRAW_ORDER=1 the runner
#      runs the slow paths next to the fast ones (patches/butterscotch/0037, 0039) and logs any difference;
#   2. the game is in the golf room and its frame is not black;
#   3. a second run without the cross-checks reports the frame time (step and draw, without the buffer swap), and fails when
#      the median is above BUDGET_MS, if that is set. The time depends on the machine: on the Twinport Mac the median was
#      2.4 ms before patches 0036 to 0040 and 0.9 ms after.
# It also runs the native tests of the two helpers (view culling, spatial-grid cell removal).
#
# Usage: scripts/test-room-perf.sh [path/to/data.win]
#   default data.win: $TWINPORT_UFO50_DATA, else ../recomp-building/game-files/ufo50/data.win
#   GAME=18                    shelf number to play (default: Golfaria)
#   ROOM=rm06_Golfania         the room the game must be in
#   BUDGET_MS=<ms>             fail when the median frame time is above this (default: report only)
#   KEEP=<folder>              keep the logs and frames there (default: a temporary folder, removed at the end)
#   BUTTERSCOTCH_BIN=<binary>  use an existing desktop runner instead of building one (macOS build, cmake, about 1 minute)
# Needs uv (the frame check runs Pillow through `uv run`). Nothing from the game is written into the repo.
# The build is a heavy job: on the Twinport Mac wrap this script in /tmp/build-lock.sh.
set -euo pipefail
HERE="$(cd "$(dirname "$0")/.." && pwd)"
DATA="${1:-${TWINPORT_UFO50_DATA:-$HERE/../recomp-building/game-files/ufo50/data.win}}"
[ -f "$DATA" ] || { echo "data.win not found: $DATA" >&2; exit 2; }
GAME="${GAME:-18}"; ROOM="${ROOM:-rm06_Golfania}"
if [ -n "${KEEP:-}" ]; then WORK="$KEEP"; mkdir -p "$WORK"; else
    WORK="$(mktemp -d "${TMPDIR:-/tmp}/twinport-uf-roomperf.XXXXXX")"; trap 'rm -rf "$WORK"' EXIT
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

# 1. The helpers.
sh "$HERE/third_party/butterscotch/tests/native/run_view_cull_test.sh"
sh "$HERE/third_party/butterscotch/tests/native/run_spatial_grid_cells_test.sh"

# 2. Inputs. Keys: 90 is the game's default action key, 88 the second one, 13 Enter, 37 to 40 the arrows. "frame:key:frames held".
#    Frame numbers fit a fresh save folder and --seed 1: the shelf is up by frame 4400, the pick is at 4600. The title screen
#    waits for the game's music group, which loads in real time, so the action key is pressed again and again after the pick.
START=6000; END=10000
idx=$((GAME-1)); col=$((idx%10)); row=$((idx/10))
ev=""; f=100; while [ $f -lt 4000 ]; do ev="$ev $f:90 $((f+15)):88 $((f+30)):13"; f=$((f+45)); done
ev="$ev 4000:90 4030:90"; f=4250
i=0; while [ $i -lt $col ]; do ev="$ev $f:39"; f=$((f+20)); i=$((i+1)); done
i=0; while [ $i -lt $row ]; do ev="$ev $f:40"; f=$((f+20)); i=$((i+1)); done
ev="$ev 4600:90 4700:90 4800:90 4900:90"
f=5300; while [ $f -lt 6200 ]; do ev="$ev $f:90"; f=$((f+60)); done
f=6300; while [ $f -lt $((END-100)) ]; do
    ev="$ev $f:39:40 $((f+50)):90:30 $((f+100)):40:30 $((f+140)):90:5 $((f+160)):37:25 $((f+200)):38:30 $((f+240)):90:45"; f=$((f+300))
done
perl -e '($end,$ev)=@ARGV; for (split " ",$ev){($f,$k,$h)=split ":"; $h||=3; push @{$p{$f}},$k; push @{$r{$f+$h}},$k}
  print "{".join(",",map{"\"$_\":{\"keysPressed\":[".join(",",@{$p{$_}||[]})."],\"keysReleased\":[".join(",",@{$r{$_}||[]})."]}"}0..$end)."}"' \
    "$END" "$ev" > "$WORK/inputs.json"

run() { # run <name> [env assignments...]
    name=$1; shift; mkdir -p "$WORK/$name/save"
    env BS_AUDIO_DEVICE=null "$@" "$BIN" "$DATA" --headless --seed 1 --playback-inputs "$WORK/inputs.json" --exit-at-frame "$END" \
        --save-folder "$WORK/$name/save" --trace-frames --screenshot "$WORK/$name/f%d.png" --screenshot-at-frame $((END-10)) \
        > "$WORK/$name/log.txt" 2>&1 || { echo "FAIL: the runner exited with $? ($name)" >&2; tail -5 "$WORK/$name/log.txt" >&2; exit 1; }
    grep -a -q "Room changed: .* -> $ROOM " "$WORK/$name/log.txt" || { echo "FAIL: the game never reached $ROOM ($name)" >&2; exit 1; }
    if grep -a -q 'Requirement failed' "$WORK/$name/log.txt"; then echo "FAIL: runner fault ($name)" >&2; exit 1; fi
}

# 3. Cross-checked run.
run verify BS_VERIFY_COLLISION_PREFILTER=1 BS_VERIFY_DRAW_ORDER=1
MISSES=$(grep -a -c -E 'Collision prefilter missed an event|Draw order index mismatch' "$WORK/verify/log.txt" || true)
if [ "$MISSES" != 0 ]; then
    grep -a -m5 -E 'Collision prefilter missed an event|Draw order index mismatch' "$WORK/verify/log.txt" >&2
    echo "FAIL: $MISSES difference(s) between the fast paths and the slow ones" >&2; exit 1
fi
cat > "$WORK/frames.py" <<'PY'
import sys
from PIL import Image
px = list(Image.open(sys.argv[1]).convert("L").resize((96, 54)).getdata())
print(f"{sum(1 for v in px if v > 8) / len(px):.3f}")
PY
LIT=$(uv run -q --with pillow python "$WORK/frames.py" "$WORK/verify/f$((END-10)).png" 2>/dev/null || echo 0.000)
awk -v l="$LIT" 'BEGIN{exit !(l < 0.05)}' && { echo "FAIL: the frame in $ROOM is black (lit share $LIT)" >&2; exit 1; }

# 4. Timed run.
run timed
perl -ne 'if (/Frame (\d+) \(End, ([\d.]+) ms\)/ && $1 >= '"$START"') { push @v, $2 }
  END { @v = sort { $a <=> $b } @v; die "no frames timed\n" unless @v;
        printf "frames=%d  p10=%.2f ms  median=%.2f ms  p95=%.2f ms\n", scalar @v, $v[@v/10], $v[@v/2], $v[int(.95*@v)];
        print STDERR "MEDIAN=$v[@v/2]\n" }' "$WORK/timed/log.txt" 2> "$WORK/median.txt"
MEDIAN=$(sed -n 's/^MEDIAN=//p' "$WORK/median.txt")
if [ -n "${BUDGET_MS:-}" ]; then
    awk -v m="$MEDIAN" -v b="$BUDGET_MS" 'BEGIN{exit !(m > b)}' && { echo "FAIL: median frame time $MEDIAN ms is above the budget of $BUDGET_MS ms" >&2; exit 1; }
fi
echo "PASS: $ROOM cross-checks silent, frame drawn (lit share $LIT), median frame time $MEDIAN ms"
