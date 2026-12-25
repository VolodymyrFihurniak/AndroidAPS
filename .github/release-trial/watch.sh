#!/bin/bash
# watch.sh <out dir> <watch APKs...>: installs all watch apps on one watch, starts each one and checks the faces inside.
# For the review only, drop it before a merge.
OUT="$1"; shift; mkdir -p "$OUT"; BT=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1); FAIL=0
{
  adb logcat -b crash -c
  for a in "$@"; do
    id=$("$BT/aapt2" dump packagename "$a"); echo "== $a: $id"
    "$BT/aapt2" dump badging "$a" | grep -E "versionName|application-label:|launchable" | cut -c1-200
    rm -rf /tmp/faces && mkdir /tmp/faces && unzip -q "$a" 'assets/watchfacepush/*' -d /tmp/faces
    for f in /tmp/faces/assets/watchfacepush/*.apk; do
      face=$("$BT/aapt2" dump packagename "$f"); echo "face $(basename "$f"): $face"
      case "$face" in "$id.watchfacepush."*) ;; *) echo "FAIL: the face does not follow the id of the watch app"; FAIL=1 ;; esac
    done
    r=$(adb install -g "$a" 2>&1 | tail -1); echo "install: $r"; [ "$r" = Success ] || FAIL=1
  done
  for a in "$@"; do
    id=$("$BT/aapt2" dump packagename "$a"); adb shell monkey -p "$id" -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1
    sleep 15; adb exec-out screencap -p > "$OUT/$id.png"
    if [ -n "$(adb shell pidof "$id")" ]; then echo "$id runs"; else echo "FAIL: $id does not run"; FAIL=1; fi
  done
  adb shell pm list packages info.nightscout
  adb logcat -d -b crash > "$OUT/crash.txt"; echo "crashes: $(grep -c "FATAL EXCEPTION" "$OUT/crash.txt")"
  echo "RESULT $([ $FAIL = 0 ] && echo ok || echo failed)"
} 2>&1 | tee "$OUT/log.txt"
grep -q "RESULT ok" "$OUT/log.txt"
