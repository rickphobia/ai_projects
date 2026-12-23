#!/usr/bin/env bash
# Dump the emulator's UI, find the one node matching exact text or content-desc, and tap its centre.
# Fails non-zero and lists every label seen on screen when 0 or >1 nodes match.
# Usage: bash helpers/tap-text.sh <exact-text-or-content-desc>
set -euo pipefail

if (($# != 1)); then
  printf 'usage: bash helpers/tap-text.sh <exact-text-or-content-desc>\n' >&2
  exit 1
fi

target="$1"
if [[ -z ${target//[[:space:]]/} ]]; then
  printf 'error: target text must not be empty or whitespace-only\n' >&2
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
require_emulator_lock

adb_bin="$(resolve_adb_bin)"
serial="$(require_single_emulator "$adb_bin")"

tmp_xml="$(mktemp "${TMPDIR:-/tmp}/ricknotes-tap-XXXXXX.xml")"
trap 'rm -f -- "$tmp_xml"' EXIT

dump_out=""
if ! dump_out="$("$adb_bin" -s "$serial" shell uiautomator dump /sdcard/ui.xml 2>&1)"; then
  printf 'error: uiautomator dump failed: %s\n' "$dump_out" >&2
  exit 1
fi
if ! "$adb_bin" -s "$serial" exec-out cat /sdcard/ui.xml >"$tmp_xml"; then
  printf 'error: failed to read /sdcard/ui.xml from emulator\n' >&2
  exit 1
fi

coords="$(python3 - "$tmp_xml" "$target" <<'PY'
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

xml_path = Path(sys.argv[1])
target = sys.argv[2]

try:
    raw = xml_path.read_text(encoding="utf-8", errors="strict")
except (OSError, UnicodeDecodeError) as exc:
    print(f"error: cannot read UI dump XML: {exc}", file=sys.stderr)
    sys.exit(1)

if not raw.strip():
    print("error: UI dump XML is empty", file=sys.stderr)
    sys.exit(1)

try:
    root = ET.fromstring(raw)
except ET.ParseError as exc:
    print(f"error: UI dump XML is malformed: {exc}", file=sys.stderr)
    sys.exit(1)

seen = []
seen_set = set()
matches = []

for node in root.iter("node"):
    text = node.attrib.get("text", "")
    desc = node.attrib.get("content-desc", "")
    bounds = node.attrib.get("bounds", "")
    for label in (text, desc):
        if label and label not in seen_set:
            seen_set.add(label)
            seen.append(label)
    if text == target or desc == target:
        matches.append((text, desc, bounds))

def print_seen() -> None:
    if seen:
        print("Labels seen on screen:", file=sys.stderr)
        for item in seen:
            print(f"  - {item!r}", file=sys.stderr)
    else:
        print("Labels seen on screen: (none)", file=sys.stderr)

if len(matches) == 0:
    print(f"error: no UI node matched {target!r}", file=sys.stderr)
    print_seen()
    sys.exit(1)

if len(matches) > 1:
    print(f"error: {len(matches)} UI nodes matched {target!r} (expected 1)", file=sys.stderr)
    for text, desc, bounds in matches:
        print(f"  match: text={text!r} content-desc={desc!r} bounds={bounds}", file=sys.stderr)
    print_seen()
    sys.exit(1)

_, _, bounds = matches[0]
m = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", bounds)
if not m:
    print(f"error: matched node for {target!r} has invalid bounds: {bounds!r}", file=sys.stderr)
    sys.exit(1)

x1, y1, x2, y2 = (int(v) for v in m.groups())
if x2 <= x1 or y2 <= y1:
    print(f"error: matched node for {target!r} has empty bounds: {bounds!r}", file=sys.stderr)
    sys.exit(1)

cx = (x1 + x2) // 2
cy = (y1 + y2) // 2
print(f"{cx} {cy} {bounds}")
PY
)"

read -r tap_x tap_y matched_bounds <<<"$coords"
"$adb_bin" -s "$serial" shell input tap "$tap_x" "$tap_y"
printf 'Tapped %s at (%s, %s) (bounds %s).\n' "$target" "$tap_x" "$tap_y" "$matched_bounds"
