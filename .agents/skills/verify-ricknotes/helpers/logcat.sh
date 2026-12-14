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

sdk="${ANDROID_HOME:-$HOME/Android/Sdk}"
adb_bin="$sdk/platform-tools/adb"
if [[ ! -x $adb_bin ]]; then
  adb_bin="$(command -v adb || true)"
fi
if [[ -z $adb_bin || ! -x $adb_bin ]]; then
  printf 'error: adb not found at %s/platform-tools/adb or on PATH\n' "$sdk" >&2
  exit 1
fi

tmp_log="$(mktemp "${TMPDIR:-/tmp}/ricknotes-logcat-XXXXXX.txt")"
trap 'rm -f -- "$tmp_log"' EXIT

if ! "$adb_bin" -e logcat -d 'RickNotes:D' '*:S' >"$tmp_log"; then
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
