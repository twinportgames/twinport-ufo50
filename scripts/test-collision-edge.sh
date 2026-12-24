#!/usr/bin/env bash
# Desktop regression test for "a stone made next to a wall falls through the floor" (0.1.0, Mortol).
# GameMaker 2022.1+ does not count a box overlap that rounds to no pixels: a rectangle that only touches an instance's edge
# is not a hit (patches/butterscotch/0043). Mortol's stone asks collision_rectangle for walls over its own top row when it
# is made and moves down until that is clear, so a runner that counts a touching edge pushes every stone made flush against
# a wall on its right down the whole wall.
# Runs the patched Butterscotch headless against YOUR OWN data.win, walks a fresh profile into Mortol (shelf number 6),
# takes the first citizen onto the first ledge, flush against the wall on its right, and checks two things:
#   1. the Ritual of Stone there leaves the stone on the ledge, at (168,120);
#   2. the game's own stone downwarp is still there: an arrow fired point-blank at that wall has moved into it before its
#      first step, a stone made on that step forms inside the wall and the game moves it down to below the wall, y 168.
# It also runs the native test of the rule.
#
# Usage: scripts/test-collision-edge.sh [path/to/data.win]
#   default data.win: $TWINPORT_UFO50_DATA, else ../recomp-building/game-files/ufo50/data.win
#   KEEP=<folder>              keep the logs, frames and state dumps there (default: a temporary folder, removed at the end)
#   BUTTERSCOTCH_BIN=<binary>  use an existing desktop runner instead of building one (macOS build, cmake, about 1 minute)
# Needs uv (the state dumps are read with Python through `uv run`). Nothing from the game is written into the repo.
# The build is a heavy job: on the Twinport Mac wrap this script in /tmp/build-lock.sh.
set -euo pipefail
HERE="$(cd "$(dirname "$0")/.." && pwd)"
DATA="${1:-${TWINPORT_UFO50_DATA:-$HERE/../recomp-building/game-files/ufo50/data.win}}"
[ -f "$DATA" ] || { echo "data.win not found: $DATA" >&2; exit 2; }
if [ -n "${KEEP:-}" ]; then WORK="$KEEP"; mkdir -p "$WORK"; else
    WORK="$(mktemp -d "${TMPDIR:-/tmp}/twinport-uf-collisionedge.XXXXXX")"; trap 'rm -rf "$WORK"' EXIT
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

# 1. The rule itself.
sh "$HERE/third_party/butterscotch/tests/native/run_collision_overlap_test.sh"

# 2. Inputs. Keys: 90 is the game's default action key (jump), 88 the second one (ritual), 13 Enter, 39 Right, 40 Down.
#    "frame:key:frames held". Frame numbers fit a fresh save folder and --seed 1: the shelf is up by frame 4400, the pick is
#    at 4600, the first citizen has landed by frame 7290. From 7300 it walks right, jumps onto the ledge and stands against
#    the wall by 7460.
COMMON=""; f=100; while [ $f -lt 4000 ]; do COMMON="$COMMON $f:90 $((f+15)):88 $((f+30)):13"; f=$((f+45)); done
COMMON="$COMMON 4000:90 4030:90"; f=4250
i=0; while [ $i -lt 5 ]; do COMMON="$COMMON $f:39"; f=$((f+20)); i=$((i+1)); done
COMMON="$COMMON 4600:90 4700:90 4800:90 4900:90"
f=5300; while [ $f -le 6860 ]; do COMMON="$COMMON $f:90"; f=$((f+40)); done
COMMON="$COMMON 7300:39:150 7340:90:20"

cat > "$WORK/find.py" <<'PY'
import json, sys
state = json.load(open(sys.argv[1]))
for inst in state["instances"]:
    if inst["objectName"] in sys.argv[2:]:
        print(inst["objectName"], round(inst["x"]), round(inst["y"]))
PY
run() { # run <name> <end> <dump frame> <events>
    name=$1; end=$2; dump=$3; mkdir -p "$WORK/$name/save"
    perl -e '($end,$ev)=@ARGV; for (split " ",$ev){($f,$k,$h)=split ":"; $h||=3; push @{$p{$f}},$k; push @{$r{$f+$h}},$k}
      print "{".join(",",map{"\"$_\":{\"keysPressed\":[".join(",",@{$p{$_}||[]})."],\"keysReleased\":[".join(",",@{$r{$_}||[]})."]}"}0..$end)."}"' \
        "$end" "$COMMON $4" > "$WORK/$name/inputs.json"
    BS_AUDIO_DEVICE=null "$BIN" "$DATA" --headless --seed 1 --playback-inputs "$WORK/$name/inputs.json" --exit-at-frame "$end" \
        --save-folder "$WORK/$name/save" --screenshot "$WORK/$name/f%d.png" --screenshot-at-frame "$dump" \
        --dump-frame-json "$dump" --dump-frame-json-file "$WORK/$name/state.json" > "$WORK/$name/log.txt" 2>&1 \
        || { echo "FAIL: the runner exited with $? ($name)" >&2; tail -5 "$WORK/$name/log.txt" >&2; exit 1; }
    grep -a -q "Room changed: .* -> rm29_Sacrifice " "$WORK/$name/log.txt" || { echo "FAIL: the game never reached Mortol ($name)" >&2; exit 1; }
    uv run -q python "$WORK/find.py" "$WORK/$name/state.json" o29_Player o29_PlayerStone o29_PlayerTurnToStone o29_Torpedo o29_TorpedoCrashed
}

FAILED=0
# 3. Ritual of Stone (Down and the ritual key) while standing against the wall: the stone has set on the ledge 60 frames on.
GOT=$(run flush 7540 7530 "7470:40:30 7473:88:5")
if [ "$GOT" = "o29_PlayerStone 168 120" ]; then echo "ok: a stone made flush against the wall stays on the ledge (168,120)"; else
    echo "FAIL: a stone made flush against the wall should be o29_PlayerStone at 168,120; found: ${GOT:-nothing}" >&2; FAILED=1
fi
# 4. An arrow (the ritual key alone) at 7470, Down from the next frame: the stone forms in the wall and is moved below it.
GOT=$(run downwarp 7480 7472 "7470:88:60 7471:40:30")
if [ "$GOT" = "o29_PlayerTurnToStone 176 168" ]; then echo "ok: the game's stone downwarp is kept: an arrow turned to stone inside the wall comes out below it (176,168)"; else
    echo "FAIL: an arrow turned to stone inside the wall should be o29_PlayerTurnToStone at 176,168; found: ${GOT:-nothing}" >&2; FAILED=1
fi
[ "$FAILED" -eq 0 ] || exit 1
echo "PASS: touching a wall is not a collision, and the stone downwarp is unchanged"
