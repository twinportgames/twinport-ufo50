#!/usr/bin/env bash
# Desktop regression test for the shelf's filter row (RC2 crash: "Trying to write to an array using a negative index").
# Runs the patched Butterscotch headless against YOUR OWN data.win, walks a fresh profile to the shelf with recorded key
# presses, steps onto the filter row and cycles every filter to the right and then to the left, wrap-around included.
# The RANDOM filter shuffles the shelf with the game's own random number generator, which is what crashed.
#
# Usage: scripts/test-filter-cycle.sh [path/to/data.win]
#   default data.win: $TWINPORT_UFO50_DATA, else ../recomp-building/game-files/ufo50/data.win
#   BUTTERSCOTCH_BIN=<binary>  use an existing desktop runner instead of building one (macOS build, cmake, about 1 minute)
# Nothing from the game is written into the repo: inputs, saves and logs go to a temporary folder.
# The build is a heavy job: on the Twinport Mac wrap this script in /tmp/build-lock.sh.
set -euo pipefail
HERE="$(cd "$(dirname "$0")/.." && pwd)"
DATA="${1:-${TWINPORT_UFO50_DATA:-$HERE/../recomp-building/game-files/ufo50/data.win}}"
[ -f "$DATA" ] || { echo "data.win not found: $DATA" >&2; exit 2; }
WORK="$(mktemp -d "${TMPDIR:-/tmp}/twinport-uf-filtertest.XXXXXX")"
trap 'rm -rf "$WORK"' EXIT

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

fail() { echo "FAIL: $*" >&2; exit 1; }

# 1. The 64-bit operators themselves.
sh "$HERE/third_party/butterscotch/tests/native/run_bitwise_test.sh"

# 2. The game's random number generator never goes negative (it did about half the time with 32-bit operators).
mkdir -p "$WORK/save1"
"$BIN" "$DATA" --headless --seed 1 --exit-at-frame 90 --save-folder "$WORK/save1" --trace-variable-writes '*' > "$WORK/rng.log" 2>&1 \
    || fail "runner exited with an error during boot (see above)"
STATES=$(grep -a -c 'rng_state_[12] = ' "$WORK/rng.log" || true)
# The first write to each state is the game's own "unseeded" marker, -1.
NEGATIVE=$(grep -a 'rng_state_[12] = ' "$WORK/rng.log" | grep -a -v 'scrInitRandomness' | grep -a -c '(-' || true)
[ "$STATES" -gt 20 ] || fail "expected the game to seed and step its generator, saw $STATES state writes"
[ "$NEGATIVE" -eq 0 ] || fail "$NEGATIVE of $STATES generator states are negative"
echo "rng: $STATES states, none negative"

# 3. Cycle the filters. Keys: 90 and 88 are the game's default action keys, 13 Enter, 37-40 the arrows.
#    Each key is held for 3 frames. Frame numbers fit a fresh save folder and --seed 1.
EVENTS=""
f=100; while [ $f -lt 4000 ]; do EVENTS="$EVENTS $f:90 $((f+15)):88 $((f+30)):13"; f=$((f+45)); done   # through the intro to the logo
EVENTS="$EVENTS 4000:90 4030:90"      # logo, then the new profile: lands on the shelf
EVENTS="$EVENTS 4600:38"              # Up from the top row: the filter row
f=4720
for _ in $(seq 1 14); do EVENTS="$EVENTS $f:39"; f=$((f+60)); done   # Right through all 12 filters and round again
for _ in $(seq 1 14); do EVENTS="$EVENTS $f:37"; f=$((f+60)); done   # Left, back round the other way
END=$((f+60))
perl -e '($end,$ev)=@ARGV; for (split " ",$ev){($f,$k)=split ":"; push @{$p{$f}},$k; push @{$r{$f+3}},$k}
  print "{".join(",",map{"\"$_\":{\"keysPressed\":[".join(",",@{$p{$_}||[]})."],\"keysReleased\":[".join(",",@{$r{$_}||[]})."]}"}0..$end)."}"' \
    "$END" "$EVENTS" > "$WORK/inputs.json"
mkdir -p "$WORK/save2"
set +e
"$BIN" "$DATA" --headless --seed 1 --playback-inputs "$WORK/inputs.json" --exit-at-frame "$END" --save-folder "$WORK/save2" \
    --trace-variable-writes selSort > "$WORK/cycle.log" 2>&1
RC=$?
set -e
grep -a 'Requirement failed\|negative index\|  in gml_\|  called from' "$WORK/cycle.log" >&2 || true
[ $RC -eq 0 ] || fail "runner exited with $RC while cycling the filters"
! grep -a -q 'Requirement failed\|negative index' "$WORK/cycle.log" || fail "the runner reported a fault"
SEQ=$(grep -a 'selSort = ' "$WORK/cycle.log" | sed -E 's/.*selSort = [a-z0-9]*\((-?[0-9]+)\).*/\1/' | tr '\n' ' ')
echo "filters visited: $SEQ"
for n in 0 1 2 3 4 5 6 7 8 9 10 11; do
    case " $SEQ" in *" $n "*) ;; *) fail "filter $n was never selected";; esac
done
case " $SEQ" in *" 11 0 1 "*) ;; *) fail "no wrap-around to the right (11 -> 0)";; esac
case " $SEQ" in *" 0 -1 11 10 "*|*" 0 11 10 "*) ;; *) fail "no wrap-around to the left (0 -> 11)";; esac
RANDOM_VISITS=$(printf '%s\n' $SEQ | grep -c '^10$' || true)
[ "$RANDOM_VISITS" -ge 2 ] || fail "the RANDOM filter (10) should be reached from both sides, was reached $RANDOM_VISITS time(s)"
echo "PASS: every filter in both directions, wrap-around included; RANDOM reached $RANDOM_VISITS times"
