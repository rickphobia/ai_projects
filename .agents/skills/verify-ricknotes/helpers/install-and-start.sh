#!/usr/bin/env bash
# Install RickNotes debug APK on the running emulator, grant All files access, and launch it.
# Usage: bash helpers/install-and-start.sh [--fresh] [apk-path]
set -euo pipefail

fresh=0
apk_arg=""

while (($# > 0)); do
  case "$1" in
    --fresh)
      fresh=1
      shift
      ;;
    -*)
      printf 'error: unknown option: %s\nusage: bash helpers/install-and-start.sh [--fresh] [apk-path]\n' "$1" >&2
      exit 1
      ;;
    *)
      if [[ -n $apk_arg ]]; then
        printf 'error: too many arguments\nusage: bash helpers/install-and-start.sh [--fresh] [apk-path]\n' >&2
        exit 1
      fi
      if [[ -z ${1//[[:space:]]/} ]]; then
        printf 'error: apk-path must not be empty\n' >&2
        exit 1
      fi
      apk_arg="$1"
      shift
      ;;
  esac
done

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
repo_root="$(CDPATH='' cd -- "$script_dir/../../../.." && pwd -P)"
apk_path="${apk_arg:-$repo_root/projects/ricknotes/app/build/outputs/apk/debug/app-debug.apk}"
package="com.rickphobia.ricknotes"

if [[ ! -f $apk_path || ! -r $apk_path ]]; then
  printf 'error: APK not found or unreadable: %s\n' "$apk_path" >&2
  exit 1
fi
if [[ $apk_path != *.apk ]]; then
  printf 'error: expected an .apk file, got: %s\n' "$apk_path" >&2
  exit 1
fi

adb_bin="$(resolve_adb_bin)"
serial="$(require_single_emulator "$adb_bin")"

if ((fresh == 1)); then
  printf 'Uninstalling any existing %s on %s...\n' "$package" "$serial"
  uninstall_out=""
  uninstall_status=0
  uninstall_out="$("$adb_bin" -s "$serial" uninstall "$package" 2>&1)" || uninstall_status=$?
  if ((uninstall_status != 0)); then
    if printf '%s\n' "$uninstall_out" | grep -qiE 'DELETE_FAILED_INTERNAL_ERROR|not installed|unknown package'; then
      printf '%s was not installed; continuing.\n' "$package"
    else
      if [[ -n $uninstall_out ]]; then
        printf '%s\n' "$uninstall_out" >&2
      fi
      printf 'error: adb uninstall failed for %s (exit %d)\n' "$package" "$uninstall_status" >&2
      exit "$uninstall_status"
    fi
  elif [[ -n $uninstall_out ]]; then
    printf '%s\n' "$uninstall_out"
  fi

  printf 'Installing %s on %s...\n' "$apk_path" "$serial"
  "$adb_bin" -s "$serial" install "$apk_path"
else
  printf 'Installing %s on %s...\n' "$apk_path" "$serial"
  install_out=""
  install_status=0
  install_out="$("$adb_bin" -s "$serial" install -r "$apk_path" 2>&1)" || install_status=$?
  if ((install_status != 0)) || printf '%s\n' "$install_out" | grep -q 'INSTALL_FAILED_VERSION_DOWNGRADE'; then
    if [[ -n $install_out ]]; then
      printf '%s\n' "$install_out" >&2
    fi
    if printf '%s\n' "$install_out" | grep -qiE 'INSTALL_FAILED_VERSION_DOWNGRADE|downgrade'; then
      printf 'error: emulator holds a newer %s (downgrade refused); rerun with --fresh to uninstall it first (this wipes app data on the emulator)\n' "$package" >&2
      exit 1
    fi
    printf 'error: adb install failed (exit %d)\n' "$install_status" >&2
    exit "$install_status"
  elif [[ -n $install_out ]]; then
    printf '%s\n' "$install_out"
  fi
fi

printf 'Granting MANAGE_EXTERNAL_STORAGE to %s...\n' "$package"
"$adb_bin" -s "$serial" shell appops set "$package" MANAGE_EXTERNAL_STORAGE allow

"$adb_bin" -s "$serial" logcat -c

printf 'Launching %s...\n' "$package"
"$adb_bin" -s "$serial" shell monkey -p "$package" -c android.intent.category.LAUNCHER 1 >/dev/null

printf 'Installed and started %s from %s on %s.\n' "$package" "$apk_path" "$serial"
