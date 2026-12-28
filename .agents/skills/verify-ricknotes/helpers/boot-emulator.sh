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

source_path="${BASH_SOURCE[0]}"
hops=0
while [[ -L $source_path ]]; do
  hops=$((hops + 1))
  if ((hops > 40)); then
    printf 'error: too many symlink levels resolving script path: %s\n' "${BASH_SOURCE[0]}" >&2
    exit 1
  fi
  link_dir="$(CDPATH='' cd -- "$(dirname -- "$source_path")" && pwd -P)"
  source_path="$(readlink -- "$source_path")"
  [[ $source_path == /* ]] || source_path="$link_dir/$source_path"
done
script_dir="$(CDPATH='' cd -- "$(dirname -- "$source_path")" && pwd -P)"
# shellcheck source=/dev/null
source "$script_dir/emulator-serial.sh"
# shellcheck source=/dev/null
source "$script_dir/emulator-lock.sh"
require_emulator_lock

adb_bin="$(resolve_adb_bin)"
if vm_configured; then
  rc=0
  boot_emulator_vm "$adb_bin" "$boot_timeout" || rc=$?
  # shellcheck disable=SC2154 # set in emulator-vm.sh
  if ((rc == vm_not_started)); then
    if ! several_tablets && EMULATOR_VM_CHECK_TIMEOUT="${EMULATOR_VM_CHECK_TIMEOUT:-5}" github_check_no "$tablet_name"; then
      give_back_tablet force
    else
      give_back_tablet
    fi
  fi
  exit "$rc"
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

emu_st=0
emu_out="$(require_single_emulator "$adb_bin" 2>&1)" || emu_st=$?
case "$emu_st" in
  1)
    ;;
  0|2)
    printf 'error: an emulator is already running (%s); shut it down with helpers/shutdown.sh first\n' "$emu_out" >&2
    exit 1
    ;;
  *)
    printf 'error: cannot check running emulators before boot (exit %d): %s\n' "$emu_st" "$emu_out" >&2
    exit 1
    ;;
esac

printf 'Starting emulator %s (log: %s)...\n' "$avd" "$emu_log"
"$emulator_bin" -avd "$avd" -no-window -no-audio -no-boot-anim -no-snapshot \
  -gpu swiftshader_indirect -memory 3072 -cores 4 >"$emu_log" 2>&1 </dev/null &
emu_pid=$!

elapsed=0
serial=""
while ((elapsed <= boot_timeout)); do
  if ! kill -0 "$emu_pid" 2>/dev/null; then
    printf 'error: emulator process exited before coming online (see %s)\n' "$emu_log" >&2
    tail -n 20 "$emu_log" >&2 || true
    exit 1
  fi
  adb_rc=0
  read_adb_devices "$adb_bin" || adb_rc=$?
  if ((adb_rc != 0)); then
    printf 'error: adb devices failed while waiting for emulator (exit %d): %s\n' "$adb_rc" "$ADB_DEVICES_ERROR" >&2
    kill "$emu_pid" 2>/dev/null || true
    exit 1
  fi
  if ((${#ADB_ANY_EMULATORS[@]} > 1)); then
    seen="$(adb_join_list ", " "${ADB_ALL_DEVICES[@]}")"
    printf 'error: expected 1 running emulator during boot, found %d (adb devices saw: %s)\n' \
      "${#ADB_ANY_EMULATORS[@]}" "$seen" >&2
    kill "$emu_pid" 2>/dev/null || true
    exit 1
  fi
  if ((${#ADB_READY_EMULATORS[@]} == 1 && ${#ADB_ANY_EMULATORS[@]} == 1)); then
    serial="${ADB_READY_EMULATORS[0]}"
    break
  fi
  sleep "$poll_interval"
  elapsed=$((elapsed + poll_interval))
done

if [[ -z $serial ]]; then
  printf 'error: emulator did not come online within %ds (see %s)\n' "$boot_timeout" "$emu_log" >&2
  kill "$emu_pid" 2>/dev/null || true
  exit 1
fi

"$adb_bin" -s "$serial" wait-for-device

booted=0
while ((elapsed <= boot_timeout)); do
  if ! kill -0 "$emu_pid" 2>/dev/null; then
    printf 'error: emulator process exited during boot (see %s)\n' "$emu_log" >&2
    tail -n 20 "$emu_log" >&2 || true
    exit 1
  fi
  prop="$("$adb_bin" -s "$serial" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r\n' || true)"
  if [[ $prop == "1" ]]; then
    booted=1
    break
  fi
  sleep "$poll_interval"
  elapsed=$((elapsed + poll_interval))
done

if ((booted == 0)); then
  printf 'error: sys.boot_completed did not reach 1 within %ds\n' "$boot_timeout" >&2
  "$adb_bin" -s "$serial" emu kill >/dev/null 2>&1 || true
  exit 1
fi

if ((post_boot_wait > 0)); then
  printf 'Boot completed; waiting %ds for System UI to settle...\n' "$post_boot_wait"
  sleep "$post_boot_wait"
fi

"$adb_bin" -s "$serial" shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null
"$adb_bin" -s "$serial" shell settings put global window_animation_scale 0
"$adb_bin" -s "$serial" shell settings put global transition_animation_scale 0
"$adb_bin" -s "$serial" shell settings put global animator_duration_scale 0

printf 'Emulator %s (%s) is ready (dialogs dismissed, animations off).\n' "$avd" "$serial"
