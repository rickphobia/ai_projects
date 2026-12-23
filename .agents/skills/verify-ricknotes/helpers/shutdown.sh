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

# shellcheck source=/dev/null
source "$script_dir/../../../../scripts/emulator-vm.sh"
if vm_configured; then
  close_emulator_tunnel
  echo "Disconnected. The timer stops the VM when idle."
  exit 0
fi

adb_bin="$(resolve_adb_bin)"

emu_st=0
emu_out="$(require_single_emulator "$adb_bin" 2>&1)" || emu_st=$?
case "$emu_st" in
  0)
    serial="$emu_out"
    ;;
  1)
    printf 'No running emulator found.\n'
    exit 0
    ;;
  2)
    printf '%s\n' "$emu_out" >&2
    exit 1
    ;;
  *)
    printf 'error: cannot tell whether an emulator is running (exit %d): %s\n' "$emu_st" "$emu_out" >&2
    exit 1
    ;;
esac

printf 'Shutting down emulator (%s)...\n' "$serial"
"$adb_bin" -s "$serial" emu kill

check_stopped() {
  local st=0 out=""
  out="$(require_single_emulator "$adb_bin" 2>&1)" || st=$?
  case "$st" in
    1)
      return 0
      ;;
    0)
      if [[ $out != "$serial" ]]; then
        return 0
      fi
      return 1
      ;;
    2)
      return 1
      ;;
    *)
      printf 'error: cannot tell whether emulator %s shut down (exit %d): %s\n' "$serial" "$st" "$out" >&2
      exit 1
      ;;
  esac
}

elapsed=0
while ((elapsed < timeout)); do
  if check_stopped; then
    printf 'Emulator %s shut down.\n' "$serial"
    exit 0
  fi
  sleep 1
  elapsed=$((elapsed + 1))
done

if check_stopped; then
  printf 'Emulator %s shut down.\n' "$serial"
  exit 0
fi

printf 'error: emulator still listed after %ds (%s)\n' "$timeout" "$serial" >&2
exit 1
