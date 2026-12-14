#!/usr/bin/env bash
# Boot the ricknotes-tablet emulator headless, wait for Android to settle, dismiss
# "System UI isn't responding", and turn animations off.
# Usage: bash helpers/boot-emulator.sh
set -euo pipefail

if (($# > 0)); then
  printf 'usage: bash helpers/boot-emulator.sh\n' >&2
  exit 1
fi

sdk="${ANDROID_HOME:-$HOME/Android/Sdk}"
avd="${RICKNOTES_AVD:-ricknotes-tablet}"
boot_timeout="${RICKNOTES_BOOT_TIMEOUT:-180}"
post_boot_wait="${RICKNOTES_POST_BOOT_WAIT:-30}"
poll_interval="${RICKNOTES_POLL_INTERVAL:-2}"
emu_log="${TMPDIR:-/tmp}/ricknotes-emulator.log"

if [[ -z ${avd//[[:space:]]/} ]]; then
  printf 'error: RICKNOTES_AVD must not be empty\n' >&2
  exit 1
fi
for name in boot_timeout post_boot_wait poll_interval; do
  val="${!name}"
  if [[ ! $val =~ ^[0-9]+$ ]]; then
    printf 'error: %s must be a non-negative integer, got: %s\n' "$name" "$val" >&2
    exit 1
  fi
done
if ((poll_interval < 1)); then
  printf 'error: RICKNOTES_POLL_INTERVAL must be at least 1\n' >&2
  exit 1
fi

adb_bin="$sdk/platform-tools/adb"
if [[ ! -x $adb_bin ]]; then
  adb_bin="$(command -v adb || true)"
fi
if [[ -z $adb_bin || ! -x $adb_bin ]]; then
  printf 'error: adb not found at %s/platform-tools/adb or on PATH\n' "$sdk" >&2
  exit 1
fi

emulator_bin="$sdk/emulator/emulator"
if [[ ! -x $emulator_bin ]]; then
  emulator_bin="$(command -v emulator || true)"
fi
if [[ -z $emulator_bin || ! -x $emulator_bin ]]; then
  printf 'error: emulator not found at %s/emulator/emulator or on PATH\n' "$sdk" >&2
  exit 1
fi

avds="$("$emulator_bin" -list-avds 2>&1)" || {
  printf 'error: emulator -list-avds failed: %s\n' "$avds" >&2
  exit 1
}
if ! printf '%s\n' "$avds" | grep -Fx -- "$avd" >/dev/null; then
  printf 'error: AVD %s not found; run helpers/doctor.sh for setup instructions\n' "$avd" >&2
  exit 1
fi

existing="$("$adb_bin" devices 2>/dev/null | awk '/^emulator-[0-9]+[[:space:]]/ {print $1}' || true)"
if [[ -n $existing ]]; then
  printf 'error: an emulator is already running (%s); shut it down with helpers/shutdown.sh first\n' "$existing" >&2
  exit 1
fi

printf 'Starting emulator %s (log: %s)...\n' "$avd" "$emu_log"
"$emulator_bin" -avd "$avd" -no-window -no-audio -no-boot-anim -no-snapshot \
  -gpu swiftshader_indirect -memory 3072 -cores 4 >"$emu_log" 2>&1 </dev/null &
emu_pid=$!

elapsed=0
online=0
while ((elapsed <= boot_timeout)); do
  if ! kill -0 "$emu_pid" 2>/dev/null; then
    printf 'error: emulator process exited before coming online (see %s)\n' "$emu_log" >&2
    tail -n 20 "$emu_log" >&2 || true
    exit 1
  fi
  if "$adb_bin" devices 2>/dev/null | awk '/^emulator-[0-9]+[[:space:]]+device$/ {found=1} END {exit !found}'; then
    online=1
    break
  fi
  sleep "$poll_interval"
  elapsed=$((elapsed + poll_interval))
done

if ((online == 0)); then
  printf 'error: emulator did not come online within %ds (see %s)\n' "$boot_timeout" "$emu_log" >&2
  "$adb_bin" -e emu kill >/dev/null 2>&1 || true
  exit 1
fi

"$adb_bin" -e wait-for-device

booted=0
while ((elapsed <= boot_timeout)); do
  if ! kill -0 "$emu_pid" 2>/dev/null; then
    printf 'error: emulator process exited during boot (see %s)\n' "$emu_log" >&2
    tail -n 20 "$emu_log" >&2 || true
    exit 1
  fi
  prop="$("$adb_bin" -e shell getprop sys.boot_completed 2>/dev/null | tr -d '\r\n' || true)"
  if [[ $prop == "1" ]]; then
    booted=1
    break
  fi
  sleep "$poll_interval"
  elapsed=$((elapsed + poll_interval))
done

if ((booted == 0)); then
  printf 'error: sys.boot_completed did not reach 1 within %ds\n' "$boot_timeout" >&2
  "$adb_bin" -e emu kill >/dev/null 2>&1 || true
  exit 1
fi

if ((post_boot_wait > 0)); then
  printf 'Boot completed; waiting %ds for System UI to settle...\n' "$post_boot_wait"
  sleep "$post_boot_wait"
fi

"$adb_bin" -e shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null
"$adb_bin" -e shell settings put global window_animation_scale 0
"$adb_bin" -e shell settings put global transition_animation_scale 0
"$adb_bin" -e shell settings put global animator_duration_scale 0

printf 'Emulator %s is ready (dialogs dismissed, animations off).\n' "$avd"
