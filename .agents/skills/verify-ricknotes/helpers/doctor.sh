#!/usr/bin/env bash
# Check that the Android SDK, emulator, ricknotes-tablet AVD, Java, and Python 3 are ready.
# Usage: bash helpers/doctor.sh
set -euo pipefail

if (($# > 0)); then
  printf 'usage: bash helpers/doctor.sh\n' >&2
  exit 1
fi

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
  running="$("$adb_bin" devices 2>/dev/null | awk '/^emulator-[0-9]+[[:space:]]/ {print $1}' || true)"
  if [[ -n $running ]]; then
    check_warn "emulator already running ($running) — shut it down before running a Gradle build"
  else
    check_ok "no emulator currently running"
  fi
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
