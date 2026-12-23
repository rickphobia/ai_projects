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

tmp_png="$(mktemp "${TMPDIR:-/tmp}/ricknotes-shot-XXXXXX.png")"
trap 'rm -f -- "$tmp_png"' EXIT

if ! "$adb_bin" -s "$serial" exec-out screencap -p >"$tmp_png"; then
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
