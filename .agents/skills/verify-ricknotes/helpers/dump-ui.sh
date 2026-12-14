#!/usr/bin/env bash
# Dump the emulator's current UI hierarchy and print every node with text or content-desc.
# Usage: bash helpers/dump-ui.sh [output-xml-path]
set -euo pipefail

if (($# > 1)); then
  printf 'usage: bash helpers/dump-ui.sh [output-xml-path]\n' >&2
  exit 1
fi

out_path=""
if (($# == 1)); then
  if [[ -z ${1//[[:space:]]/} ]]; then
    printf 'error: output-xml-path must not be empty\n' >&2
    exit 1
  fi
  if [[ $1 == \~ || $1 == \~/* ]]; then
    printf 'error: tilde is not expanded; pass an explicit path instead of: %s\n' "$1" >&2
    exit 1
  fi
  if [[ -d $1 ]]; then
    printf 'error: output-xml-path is a directory: %s\n' "$1" >&2
    exit 1
  fi
  out_path="$1"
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

tmp_xml="$(mktemp "${TMPDIR:-/tmp}/ricknotes-ui-XXXXXX.xml")"
trap 'rm -f -- "$tmp_xml"' EXIT

dump_out=""
if ! dump_out="$("$adb_bin" -e shell uiautomator dump /sdcard/ui.xml 2>&1)"; then
  printf 'error: uiautomator dump failed: %s\n' "$dump_out" >&2
  exit 1
fi
if ! "$adb_bin" -e exec-out cat /sdcard/ui.xml >"$tmp_xml"; then
  printf 'error: failed to read /sdcard/ui.xml from emulator\n' >&2
  exit 1
fi

python3 - "$tmp_xml" <<'PY'
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

xml_path = Path(sys.argv[1])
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

count = 0
for node in root.iter("node"):
    text = node.attrib.get("text", "")
    desc = node.attrib.get("content-desc", "")
    bounds = node.attrib.get("bounds", "")
    clickable = node.attrib.get("clickable", "")
    if text or desc:
        count += 1
        print(f"text={text!r} content-desc={desc!r} clickable={clickable} bounds={bounds}")
if count == 0:
    print("(no nodes with text or content-desc)")
PY

if [[ -n $out_path ]]; then
  if [[ $out_path == */* ]]; then
    parent="${out_path%/*}"
    if [[ -n $parent ]]; then
      mkdir -p -- "$parent"
    fi
  fi
  mv -- "$tmp_xml" "$out_path"
  printf 'Saved UI dump: %s\n' "$out_path"
fi
