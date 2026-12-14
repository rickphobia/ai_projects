#!/usr/bin/env bash
# Shut down the running Android emulator cleanly and wait until it leaves `adb devices`.
# Usage: bash helpers/shutdown.sh
set -euo pipefail

if (($# > 0)); then
  printf 'usage: bash helpers/shutdown.sh\n' >&2
  exit 1
fi

timeout="${RICKNOTES_SHUTDOWN_TIMEOUT:-20}"
if [[ ! $timeout =~ ^[0-9]+$ ]]; then
  printf 'error: RICKNOTES_SHUTDOWN_TIMEOUT must be a non-negative integer, got: %s\n' "$timeout" >&2
  exit 1
fi

sdk="${ANDROID_HOME:-$HOME/Android/Sdk}"
adb_bin="$sdk/platform-tools/adb"
if [[ ! -x $adb_bin ]]; then
  adb_bin="$(command -v adb || true)"
fi
if [[ -z $adb_bin || ! -x $adb_bin ]]; then
  printf 'error: adb not found at %s/platform-tools/adb or on PATH\n' "$sdk" >&2
  exit 1
fi

running="$("$adb_bin" devices 2>/dev/null | awk '/^emulator-[0-9]+[[:space:]]/ {print $1}' || true)"
if [[ -z $running ]]; then
  printf 'No running emulator found.\n'
  exit 0
fi

printf 'Shutting down emulator (%s)...\n' "$running"
"$adb_bin" -e emu kill

elapsed=0
while ((elapsed < timeout)); do
  still="$("$adb_bin" devices 2>/dev/null | awk '/^emulator-[0-9]+[[:space:]]/ {print $1}' || true)"
  if [[ -z $still ]]; then
    printf 'Emulator shut down.\n'
    exit 0
  fi
  sleep 1
  elapsed=$((elapsed + 1))
done

still="$("$adb_bin" devices 2>/dev/null | awk '/^emulator-[0-9]+[[:space:]]/ {print $1}' || true)"
if [[ -z $still ]]; then
  printf 'Emulator shut down.\n'
  exit 0
fi

printf 'error: emulator still listed after %ds (%s)\n' "$timeout" "$still" >&2
exit 1
