#!/usr/bin/env bash
# Print the serial (emulator-<port>) of the single ready Android emulator, refusing otherwise.
# Also provides reusable adb devices parsing functions when sourced by sibling helpers.
# Usage: bash helpers/emulator-serial.sh
#
# Exit codes:
#   0  One ready emulator serial (emulator-<port>) printed to stdout.
#   1  No emulator running (adb output understood; no emulator-<port> in any state).
#   2  More than one emulator, or an emulator not in state "device".
#   3  Unknown or failed adb output (or adb missing / invalid arguments).
set -euo pipefail

ADB_ALL_DEVICES=()
ADB_ANY_EMULATORS=()
ADB_READY_EMULATORS=()
ADB_DEVICES_ERROR=""

adb_join_list() {
  local sep="$1"
  shift
  local out="" item=""
  for item in "$@"; do
    if [[ -n $out ]]; then
      out+="$sep$item"
    else
      out="$item"
    fi
  done
  printf '%s\n' "$out"
}

adb_array_contains() {
  local needle="$1"
  shift
  local item=""
  for item in "$@"; do
    if [[ $item == "$needle" ]]; then
      return 0
    fi
  done
  return 1
}

resolve_adb_bin() {
  local sdk="${ANDROID_HOME:-$HOME/Android/Sdk}"
  local adb_bin="$sdk/platform-tools/adb"
  if [[ ! -x $adb_bin ]]; then
    adb_bin="$(command -v adb || true)"
  fi
  if [[ -z $adb_bin || ! -x $adb_bin ]]; then
    printf 'error: adb not found at %s/platform-tools/adb or on PATH\n' "$sdk" >&2
    return 1
  fi
  printf '%s\n' "$adb_bin"
}

read_adb_devices() {
  local adb_bin="$1"
  ADB_ALL_DEVICES=()
  ADB_ANY_EMULATORS=()
  ADB_READY_EMULATORS=()
  ADB_DEVICES_ERROR=""

  local adb_out="" adb_st=0
  adb_out="$("$adb_bin" devices 2>&1)" || adb_st=$?
  if ((adb_st != 0)); then
    ADB_DEVICES_ERROR="adb devices failed (exit $adb_st)${adb_out:+: $adb_out}"
    return 3
  fi
  if [[ -z $adb_out ]]; then
    ADB_DEVICES_ERROR="adb devices produced empty output"
    return 3
  fi

  local tab=$'\t'
  local device_re="^([^[:space:]]+)${tab}(device|offline|unauthorized|authorizing|connecting|recovery|sideload|bootloader)$"
  local seen_header=0 line="" serial="" state=""
  while IFS= read -r line || [[ -n $line ]]; do
    line="${line%$'\r'}"
    if ((seen_header == 0)); then
      if [[ $line == "* daemon not running; starting now at tcp:${ANDROID_ADB_SERVER_PORT:-5037}" \
         || $line == "* daemon started successfully" ]]; then
        continue
      fi
      if [[ $line == "List of devices attached" ]]; then
        seen_header=1
        continue
      fi
      ADB_DEVICES_ERROR="unexpected adb devices output before header: $line"
      return 3
    fi
    if [[ -z $line ]]; then
      continue
    fi
    if [[ $line =~ $device_re ]]; then
      serial="${BASH_REMATCH[1]}"
      state="${BASH_REMATCH[2]}"
    else
      ADB_DEVICES_ERROR="unexpected line in adb devices output: $line"
      return 3
    fi
    ADB_ALL_DEVICES+=("$serial ($state)")
    if [[ $serial =~ ^emulator-[0-9]+$ ]]; then
      ADB_ANY_EMULATORS+=("$serial")
      if [[ $state == "device" ]]; then
        ADB_READY_EMULATORS+=("$serial")
      fi
    fi
  done <<<"$adb_out"

  if ((seen_header == 0)); then
    ADB_DEVICES_ERROR="adb devices output missing 'List of devices attached' header"
    return 3
  fi
  return 0
}

select_single_emulator() {
  local seen="none"
  if ((${#ADB_ALL_DEVICES[@]} > 0)); then
    seen="$(adb_join_list ", " "${ADB_ALL_DEVICES[@]}")"
  fi
  if ((${#ADB_READY_EMULATORS[@]} == 1 && ${#ADB_ANY_EMULATORS[@]} == 1)); then
    printf '%s\n' "${ADB_READY_EMULATORS[0]}"
    return 0
  fi
  if ((${#ADB_ANY_EMULATORS[@]} == 0)); then
    printf 'error: no running emulator matching ^emulator-[0-9]+$ (adb devices saw: %s)\n' \
      "$seen" >&2
    return 1
  fi
  if ((${#ADB_ANY_EMULATORS[@]} > 1)); then
    printf 'error: expected 1 running emulator, found %d (adb devices saw: %s)\n' \
      "${#ADB_ANY_EMULATORS[@]}" "$seen" >&2
    return 2
  fi
  printf 'error: emulator not ready in state device (adb devices saw: %s)\n' \
    "$seen" >&2
  return 2
}

require_single_emulator() {
  local adb_bin="$1"
  local rc=0
  read_adb_devices "$adb_bin" || rc=$?
  if ((rc != 0)); then
    printf 'error: %s\n' "$ADB_DEVICES_ERROR" >&2
    return 3
  fi
  rc=0
  select_single_emulator || rc=$?
  return "$rc"
}

if [[ ${BASH_SOURCE[0]} == "$0" ]]; then
  if (($# > 0)); then
    printf 'usage: bash helpers/emulator-serial.sh\n' >&2
    exit 3
  fi
  # shellcheck source=/dev/null
  source "$(dirname -- "$(readlink -f -- "${BASH_SOURCE[0]}")")/emulator-lock.sh"
  use_held_tablet || exit 3
  adb_bin="$(resolve_adb_bin)" || exit 3
  rc=0
  require_single_emulator "$adb_bin" || rc=$?
  exit "$rc"
fi
