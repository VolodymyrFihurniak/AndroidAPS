#!/bin/bash
# Installs the system image $1 and starts one emulator with it. For the review only, drop it before a merge.
set -e
IMG="$1"; SDK="$ANDROID_HOME"; BIN=$(ls -d "$SDK"/cmdline-tools/*/bin | tail -1)
echo 'KERNEL=="kvm", GROUP="kvm", MODE="0666", OPTIONS+="static_node=kvm"' | sudo tee /etc/udev/rules.d/99-kvm4all.rules
sudo udevadm control --reload-rules && sudo udevadm trigger --name-match=kvm
yes 2>/dev/null | "$BIN/sdkmanager" "$IMG" emulator platform-tools > sdk.log 2>&1 || tail -20 sdk.log
echo no | "$BIN/avdmanager" create avd -n walk -k "$IMG" -d pixel_6 --force
echo "$SDK/platform-tools" >> "$GITHUB_PATH"
nohup "$SDK/emulator/emulator" -avd walk -no-window -gpu swiftshader_indirect -no-snapshot -noaudio -no-boot-anim \
  -camera-back none -memory 4096 -cores 3 > emulator.log 2>&1 &
"$SDK/platform-tools/adb" wait-for-device
for i in $(seq 1 150); do
  [ "$("$SDK/platform-tools/adb" shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break
  sleep 2
done
"$SDK/platform-tools/adb" shell getprop ro.build.version.release
