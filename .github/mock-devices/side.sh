#!/bin/bash
# side.sh <APK with the id of the real AAPS> <test APK>: installs both, the real one first, and checks that both stay,
# start, and that the data of the first is still there. For the review only, drop it before a merge.
REAL=info.nightscout.androidaps; TEST=$REAL.test; OK=0
BT=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
say() { echo "$1: $2"; [ "$2" = yes ] || OK=1; }
yes_no() { if "$@" > /dev/null 2>&1; then echo yes; else echo no; fi; }
for a in "$1" "$2"; do "$BT/apksigner" verify --print-certs "$a" | grep "SHA-256 digest" | head -1; done
echo "real: $(adb install -g "$1" 2>&1 | tail -1)"
adb shell run-as $REAL sh -c "'mkdir -p files; echo keep > files/marker'"
echo "test: $(adb install -g "$2" 2>&1 | tail -1)"
say "real app installed" "$(yes_no adb shell pm path $REAL)"
say "test app installed" "$(yes_no adb shell pm path $TEST)"
for p in $REAL $TEST; do
  adb shell am start -W -n $p/app.aaps.ComposeMainActivity | grep -E "Status|Error"
  sleep 15
  say "$p runs" "$(yes_no adb shell pidof $p)"
done
say "data of the real app untouched" "$(adb shell run-as $REAL cat files/marker | grep -q keep && echo yes || echo no)"
adb shell dumpsys package permissions 2>/dev/null | grep -A3 "app.aaps.weardata.permission" | head -8
echo "crashes: $(adb logcat -d -b crash | grep -c "FATAL EXCEPTION")"
exit $OK
