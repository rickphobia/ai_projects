#!/usr/bin/env bash
# Capture a PNG screenshot from the running emulator into the given file path.
# Usage: bash helpers/screenshot.sh <output-png-path>
set -euo pipefail

if (($# != 1)); then
  printf 'usage: bash helpers/screenshot.sh <output-png-path>\n' >&2
  exit 1
fi

out_path="$1"
if [[ -z ${out_path//[[:space:]]/} ]]; then
  printf 'error: output-png-path must not be empty\n' >&2
  exit 1
fi
if [[ $out_path == \~ || $out_path == \~/* ]]; then
  printf 'error: tilde is not expanded; pass an explicit path instead of: %s\n' "$out_path" >&2
  exit 1
fi
if [[ -d $out_path ]]; then
  printf 'error: output-png-path is a directory: %s\n' "$out_path" >&2
  exit 1
fi

if ! command -v python3 >/dev/null 2>&1; then
  printf 'error: python3 not found on PATH\n' >&2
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

tmp_png="$(mktemp "${TMPDIR:-/tmp}/ricknotes-shot-XXXXXX.png")"
trap 'rm -f -- "$tmp_png"' EXIT

if ! "$adb_bin" -e exec-out screencap -p >"$tmp_png"; then
  printf 'error: adb exec-out screencap failed\n' >&2
  exit 1
fi

size="$(python3 - "$tmp_png" <<'PY'
import sys
from pathlib import Path

p = Path(sys.argv[1])
data = p.read_bytes()
if len(data) < 8 or data[:8] != b"\x89PNG\r\n\x1a\n":
    print("error: screencap output is not a valid PNG", file=sys.stderr)
    sys.exit(1)
print(len(data))
PY
)"

if [[ $out_path == */* ]]; then
  parent="${out_path%/*}"
  if [[ -n $parent ]]; then
    mkdir -p -- "$parent"
  fi
fi

mv -- "$tmp_png" "$out_path"
printf 'Saved screenshot: %s (%s bytes).\n' "$out_path" "$size"
