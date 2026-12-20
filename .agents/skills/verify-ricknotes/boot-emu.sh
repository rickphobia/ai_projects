#!/usr/bin/env bash
# Run on a dedicated VM. Only one adb server can hold the emulator at a time.
set -euo pipefail
export ANDROID_HOME="$HOME/Android/Sdk"
adb="$ANDROID_HOME/platform-tools/adb"
serial=emulator-5554
trap '"$adb" kill-server' EXIT

booted() {
  [[ $("$adb" -s "$serial" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r') == 1 ]]
}

if booted; then
  echo already-booted
  exit 0
fi

# Clear a stalled instance of this AVD before retrying.
if pgrep -f '[q]emu-system.*-avd ricknotes-tablet' >/dev/null; then
  pkill -f '[q]emu-system.*-avd ricknotes-tablet'
  sleep 1
fi
setsid nohup "$ANDROID_HOME/emulator/emulator" -avd ricknotes-tablet \
  -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect \
  -memory 4096 -cores 4 -accel on -port 5554 >/tmp/emu.log 2>&1 </dev/null &

timeout 180 "$adb" -s "$serial" wait-for-device
until booted; do
  if ((SECONDS >= 180)); then echo "Boot timed out. See /tmp/emu.log" >&2; exit 1; fi
  sleep 3
done
for setting in window_animation_scale transition_animation_scale animator_duration_scale; do
  "$adb" -s "$serial" shell settings put global "$setting" 0
done
echo "booted in $SECONDS s"
