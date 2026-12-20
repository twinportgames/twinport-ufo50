#!/usr/bin/env bash
# Push a whole game install (the folders import expects) into the app's staging folder on the device, verified by MD5 per file.
# Usage: scripts/push-install.sh <adb-serial> <local-install-dir> <device-staging-dir>
# Copies data.win, options.ini, audiogroup*.dat, textures/, ext/, fonts/ only. Files of 8 MB or more go in 16 MB verified chunks,
# the rest in one tar. Then import with: am start -n <pkg>/.LauncherActivity --es import_dir <device-staging-dir>   (debug builds).
set -euo pipefail
S="$1"; SRC="$2"; D="$3"; T=/data/local/tmp/ufchunks; W=$(mktemp -d); ADB=${ADB:-adb}
trap 'rm -rf "$W"; $ADB -s "$S" shell "rm -rf $T" || true' EXIT
$ADB -s "$S" shell "mkdir -p $T $D"
( cd "$SRC" && find data.win options.ini audiogroup*.dat textures ext fonts -type f | LC_ALL=C sort ) > "$W/files.txt"
( cd "$SRC" && while read -r f; do printf '%s  %s\n' "$(md5 -q "$f")" "$f"; done < "$W/files.txt" ) > "$W/md5.txt"
( cd "$SRC" && while read -r f; do [ "$(stat -f %z "$f")" -lt 8388608 ] && echo "$f" || true; done < "$W/files.txt" ) > "$W/small.txt"
COPYFILE_DISABLE=1 tar -cf "$W/small.tar" -C "$SRC" -T "$W/small.txt"
want=$(md5 -q "$W/small.tar")
for try in 1 2 3; do
  $ADB -s "$S" push "$W/small.tar" $T/small.tar >/dev/null || true
  got=$($ADB -s "$S" shell "md5sum $T/small.tar" 2>/dev/null | cut -d' ' -f1 || true)
  [ "$want" = "$got" ] && break
  [ $try = 3 ] && { echo "small.tar failed" >&2; exit 1; }
done
$ADB -s "$S" shell "cd $D && tar -xf $T/small.tar"
( cd "$SRC" && while read -r f; do [ "$(stat -f %z "$f")" -ge 8388608 ] && echo "$f" || true; done < "$W/files.txt" ) > "$W/big.txt"
while read -r f <&3; do
  rm -f "$W"/c_*; split -b 16m -a 3 "$SRC/$f" "$W/c_"; $ADB -s "$S" shell "rm -f $D/$f"
  for c in "$W"/c_*; do
    b=$(basename "$c"); want=$(md5 -q "$c")
    for try in 1 2 3; do
      $ADB -s "$S" push "$c" "$T/$b" >/dev/null || true
      got=$($ADB -s "$S" shell "md5sum $T/$b" 2>/dev/null | cut -d' ' -f1 || true)
      [ "$want" = "$got" ] && break
      [ $try = 3 ] && { echo "chunk $f/$b failed" >&2; exit 1; }
    done
    $ADB -s "$S" shell "cat $T/$b >> $D/$f; rm $T/$b"; rm -f "$c"
  done
  echo "pushed $f"
done 3< "$W/big.txt"
$ADB -s "$S" shell "cd $D && find . -type f | sort | xargs md5sum" | sed 's#  \./#  #' | LC_ALL=C sort -k2 > "$W/dev.txt"
LC_ALL=C sort -k2 "$W/md5.txt" > "$W/host.txt"
if diff -q "$W/host.txt" "$W/dev.txt" >/dev/null; then echo "VERIFIED: all $(wc -l < "$W/host.txt") files match"; else diff "$W/host.txt" "$W/dev.txt" | head; echo "VERIFY FAILED" >&2; exit 1; fi
