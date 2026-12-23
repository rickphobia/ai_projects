#!/usr/bin/env bash
# Check that the Android SDK, emulator, ricknotes-tablet AVD, Java, and Python 3 are ready.
# Usage: bash helpers/doctor.sh
set -euo pipefail

if (($# > 0)); then
  printf 'usage: bash helpers/doctor.sh\n' >&2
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
source "$script_dir/../../../../scripts/emulator-vm.sh"
use_local_adb

sdk="${ANDROID_HOME:-$HOME/Android/Sdk}"
avd="${RICKNOTES_AVD:-ricknotes-tablet}"
if [[ -z ${avd//[[:space:]]/} ]]; then
  printf 'error: RICKNOTES_AVD must not be empty\n' >&2
  exit 1
fi

failures=0

check_ok() { printf 'ok   %s\n' "$1"; }
check_warn() { printf 'warn %s\n' "$1"; }
check_fail() {
  printf 'FAIL %s\n' "$1" >&2
  failures=$((failures + 1))
}

if [[ -d $sdk ]]; then
  check_ok "Android SDK directory exists: $sdk"
else
  check_fail "Android SDK directory missing: $sdk (set ANDROID_HOME or run projects/ricknotes/scripts/setup-android-sdk.sh)"
fi

adb_bin="$sdk/platform-tools/adb"
if [[ ! -x $adb_bin ]]; then
  adb_bin="$(command -v adb || true)"
fi
if [[ -n $adb_bin && -x $adb_bin ]]; then
  check_ok "adb found: $adb_bin"
else
  check_fail "adb not found at $sdk/platform-tools/adb or on PATH"
fi

if vm_configured; then
  # shellcheck disable=SC2154 # set in emulator-vm.sh
  for tablet in "${emulator_tablets[@]}"; do
    if ! (use_tablet "$tablet" && load_emulator_vm); then check_fail "settings of $tablet"; fi
  done
  for tool in gcloud tmux ss timeout flock; do
    command -v "$tool" >/dev/null || check_fail "$tool missing for the VM emulator"
  done
else
  emulator_bin="$sdk/emulator/emulator"
  if [[ ! -x $emulator_bin ]]; then
    emulator_bin="$(command -v emulator || true)"
  fi
  if [[ -n $emulator_bin && -x $emulator_bin ]]; then
    check_ok "emulator found: $emulator_bin"
  else
    check_fail "emulator not found at $sdk/emulator/emulator or on PATH"
  fi

  if [[ -n $emulator_bin && -x $emulator_bin ]]; then
    avds=""
    if avds="$("$emulator_bin" -list-avds 2>&1)"; then
      if printf '%s\n' "$avds" | grep -Fx -- "$avd" >/dev/null; then
        check_ok "AVD exists: $avd"
      else
        check_fail "AVD '$avd' not found. Create it with: avdmanager create avd -n $avd -k \"system-images;android-36;google_apis_tablet;x86_64\" -d pixel_tablet"
      fi
    else
      check_fail "emulator -list-avds failed: $avds"
    fi
  fi
fi

if command -v java >/dev/null 2>&1; then
  check_ok "java found: $(command -v java)"
else
  check_fail "java not found on PATH (Gradle needs Java 17+)"
fi

if command -v python3 >/dev/null 2>&1; then
  check_ok "python3 found: $(command -v python3)"
else
  check_fail "python3 not found on PATH (needed by UI dump and tap helpers)"
fi

if [[ -n $adb_bin && -x $adb_bin ]]; then
  emu_st=0
  emu_out="$(require_single_emulator "$adb_bin" 2>&1)" || emu_st=$?
  case "$emu_st" in
    1)
      check_ok "no emulator currently running"
      ;;
    0)
      if vm_device "$emu_out"; then
        check_ok "VM emulator $emu_out can run during a Gradle build"
      else
        check_warn "emulator already running ($emu_out) — shut it down before running a Gradle build"
      fi
      ;;
    2)
      check_warn "emulator running in non-ready or multi-instance state ($emu_out) — shut it down before running a Gradle build"
      ;;
    *)
      check_fail "cannot check running emulators (exit $emu_st): $emu_out"
      ;;
  esac
fi

if [[ -r /proc/meminfo ]]; then
  avail_kb="$(awk '/^MemAvailable:/ {print $2; exit}' /proc/meminfo || true)"
  if [[ $avail_kb =~ ^[0-9]+$ ]]; then
    avail_mb=$((avail_kb / 1024))
    if ((avail_mb < 4500)); then
      check_warn "available RAM is ${avail_mb} MB (emulator uses ~4.0-4.8 GB; stop Gradle daemons first)"
    else
      check_ok "available RAM: ${avail_mb} MB"
    fi
  fi
fi

if ((failures > 0)); then
  printf 'doctor: %d check(s) failed\n' "$failures" >&2
  exit 1
fi
printf 'doctor: ok\n'
