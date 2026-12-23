#!/usr/bin/env bash
# Build RickNotes debug APK with ANDROID_HOME fallback, refusing if a local emulator is running,
# then stop the Gradle daemon and print the APK path. Does not write local.properties.
# Usage: bash helpers/build-debug.sh
set -euo pipefail

if (($# > 0)); then
  printf 'usage: bash helpers/build-debug.sh\n' >&2
  exit 1
fi

sdk="${ANDROID_HOME:-$HOME/Android/Sdk}"
if [[ -z ${sdk//[[:space:]]/} ]]; then
  printf 'error: ANDROID_HOME must not be whitespace-only\n' >&2
  exit 1
fi
if [[ $sdk == \~ || $sdk == \~/* ]]; then
  printf 'error: tilde is not expanded in ANDROID_HOME; pass an explicit path instead of: %s\n' "$sdk" >&2
  exit 1
fi
if [[ ! -d "$sdk/platforms" ]]; then
  printf 'error: Android SDK platforms/ directory not found at %s/platforms (set ANDROID_HOME or run projects/ricknotes/scripts/setup-android-sdk.sh)\n' "$sdk" >&2
  exit 1
fi
sdk="$(CDPATH='' cd -- "$sdk" && pwd -P)"
export ANDROID_HOME="$sdk"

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

adb_bin="$(resolve_adb_bin)"
emu_st=0
emu_out="$(require_single_emulator "$adb_bin" 2>&1)" || emu_st=$?
case "$emu_st" in
  1)
    ;;
  0|2)
    if ! vm_device "$emu_out"; then
      printf 'error: an emulator is already running (%s); never run a Gradle build beside a local emulator — stop it first (helpers/shutdown.sh in local mode)\n' "$emu_out" >&2
      exit 1
    fi
    ;;
  *)
    printf 'error: cannot verify no emulator is running before Gradle build (exit %d): %s\n' "$emu_st" "$emu_out" >&2
    exit 1
    ;;
esac

repo_root="$(CDPATH='' cd -- "$script_dir/../../../.." && pwd -P)"
project_dir="$repo_root/projects/ricknotes"
gradlew="$project_dir/gradlew"
apk_path="$project_dir/app/build/outputs/apk/debug/app-debug.apk"

if [[ ! -d $project_dir || ! -x $gradlew ]]; then
  printf 'error: Gradle wrapper not found or not executable: %s\n' "$gradlew" >&2
  exit 1
fi

printf 'Building RickNotes debug APK with ANDROID_HOME=%s...\n' "$ANDROID_HOME"
build_status=0
(
  CDPATH='' cd -- "$project_dir" || exit 1
  ./gradlew assembleDebug
) || build_status=$?

stop_status=0
(
  CDPATH='' cd -- "$project_dir" || exit 1
  ./gradlew --stop
) || stop_status=$?

if ((build_status != 0)); then
  printf 'error: ./gradlew assembleDebug failed (exit %d)\n' "$build_status" >&2
  exit "$build_status"
fi
if ((stop_status != 0)); then
  printf 'error: ./gradlew --stop failed (exit %d)\n' "$stop_status" >&2
  exit "$stop_status"
fi

if [[ ! -f $apk_path || ! -r $apk_path ]]; then
  printf 'error: expected debug APK not found after build: %s\n' "$apk_path" >&2
  exit 1
fi

printf 'Built debug APK: %s\n' "$apk_path"
