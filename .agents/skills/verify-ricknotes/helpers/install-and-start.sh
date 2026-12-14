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

script_dir="$(CDPATH='' cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)"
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

sdk="${ANDROID_HOME:-$HOME/Android/Sdk}"
adb_bin="$sdk/platform-tools/adb"
if [[ ! -x $adb_bin ]]; then
  adb_bin="$(command -v adb || true)"
fi
if [[ -z $adb_bin || ! -x $adb_bin ]]; then
  printf 'error: adb not found at %s/platform-tools/adb or on PATH\n' "$sdk" >&2
  exit 1
fi

if ((fresh == 1)); then
  printf 'Uninstalling any existing %s...\n' "$package"
  uninstall_out=""
  uninstall_status=0
  uninstall_out="$("$adb_bin" -e uninstall "$package" 2>&1)" || uninstall_status=$?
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

  printf 'Installing %s...\n' "$apk_path"
  "$adb_bin" -e install "$apk_path"
else
  printf 'Installing %s...\n' "$apk_path"
  install_out=""
  install_status=0
  install_out="$("$adb_bin" -e install -r "$apk_path" 2>&1)" || install_status=$?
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
"$adb_bin" -e shell appops set "$package" MANAGE_EXTERNAL_STORAGE allow

"$adb_bin" -e logcat -c

printf 'Launching %s...\n' "$package"
"$adb_bin" -e shell monkey -p "$package" -c android.intent.category.LAUNCHER 1 >/dev/null

printf 'Installed and started %s from %s.\n' "$package" "$apk_path"
