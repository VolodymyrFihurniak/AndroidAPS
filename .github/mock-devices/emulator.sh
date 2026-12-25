#!/bin/bash
# Installs the system image $1 and starts one emulator with it. Fails with the log of the emulator when it does not
# start. For the review only, drop it before a merge.
IMG="$1"; SDK="$ANDROID_HOME"; BIN=$(ls -d "$SDK"/cmdline-tools/*/bin | tail -1); ADB="$SDK/platform-tools/adb"
# avdmanager and the emulator do not look in the same folder on every runner image
export ANDROID_AVD_HOME="$HOME/.android/avd"; mkdir -p "$ANDROID_AVD_HOME"
echo "ANDROID_AVD_HOME=$ANDROID_AVD_HOME" >> "$GITHUB_ENV"
echo "$SDK/platform-tools" >> "$GITHUB_PATH"
echo 'KERNEL=="kvm", GROUP="kvm", MODE="0666", OPTIONS+="static_node=kvm"' | sudo tee /etc/udev/rules.d/99-kvm4all.rules
sudo udevadm control --reload-rules && sudo udevadm trigger --name-match=kvm
yes 2>/dev/null | "$BIN/sdkmanager" "$IMG" emulator platform-tools > sdk.log 2>&1 || tail -20 sdk.log
echo no | "$BIN/avdmanager" create avd -n walk -k "$IMG" -d pixel_6 --force
ls "$ANDROID_AVD_HOME"; df -h / | tail -1; "$SDK/emulator/emulator" -accel-check
"$ADB" start-server
for attempt in 1 2 3; do
  nohup "$SDK/emulator/emulator" -avd walk -no-window -gpu swiftshader_indirect -no-snapshot -noaudio -no-boot-anim \
    -camera-back none -memory 4096 -cores 3 > emulator.log 2>&1 < /dev/null &
  PID=$!
  for i in $(seq 1 150); do
    if [ "$(timeout 10 "$ADB" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; then
      echo "booted after $((i * 2)) s: Android $("$ADB" shell getprop ro.build.version.release)"; exit 0
    fi
    kill -0 $PID 2>/dev/null || break
    sleep 2
  done
  echo "attempt $attempt: no booted emulator"; tail -40 emulator.log; kill $PID 2>/dev/null; sleep 5
done
exit 1
