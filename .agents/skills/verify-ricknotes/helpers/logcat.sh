#!/usr/bin/env bash
# Capture RickNotes logcat lines (tag RickNotes, debug and above) into the given file path.
# Usage: bash helpers/logcat.sh <output-file>
set -euo pipefail

if (($# != 1)); then
  printf 'usage: bash helpers/logcat.sh <output-file>\n' >&2
  exit 1
fi

out_path="$1"
if [[ -z ${out_path//[[:space:]]/} ]]; then
  printf 'error: output-file must not be empty\n' >&2
  exit 1
fi
if [[ $out_path == \~ || $out_path == \~/* ]]; then
  printf 'error: tilde is not expanded; pass an explicit path instead of: %s\n' "$out_path" >&2
  exit 1
fi
if [[ -d $out_path ]]; then
  printf 'error: output-file is a directory: %s\n' "$out_path" >&2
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
use_held_tablet

adb_bin="$(resolve_adb_bin)"
serial="$(require_single_emulator "$adb_bin")"

tmp_log="$(mktemp "${TMPDIR:-/tmp}/ricknotes-logcat-XXXXXX.txt")"
trap 'rm -f -- "$tmp_log"' EXIT

if ! "$adb_bin" -s "$serial" logcat -d 'RickNotes:D' '*:S' >"$tmp_log"; then
  printf 'error: adb logcat failed\n' >&2
  exit 1
fi

if [[ $out_path == */* ]]; then
  parent="${out_path%/*}"
  if [[ -n $parent ]]; then
    mkdir -p -- "$parent"
  fi
fi

lines="$(wc -l <"$tmp_log" | tr -d '[:space:]')"
mv -- "$tmp_log" "$out_path"
printf 'Saved RickNotes logcat (%s lines): %s\n' "$lines" "$out_path"
