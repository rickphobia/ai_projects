#!/usr/bin/env bash
# Push a test PDF (default: fixtures/sample.pdf) into a folder on the emulator's /sdcard.
# Usage: bash helpers/push-test-pdf.sh [local-pdf] [device-folder]
set -euo pipefail

if (($# > 2)); then
  printf 'usage: bash helpers/push-test-pdf.sh [local-pdf] [device-folder]\n' >&2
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
default_pdf="$(CDPATH='' cd -- "$script_dir/.." && pwd -P)/fixtures/sample.pdf"

if (($# >= 1)); then
  if [[ -z ${1//[[:space:]]/} ]]; then
    printf 'error: local-pdf must not be empty\n' >&2
    exit 1
  fi
  local_pdf="$1"
else
  local_pdf="$default_pdf"
fi

if (($# == 2)); then
  if [[ -z ${2//[[:space:]]/} ]]; then
    printf 'error: device-folder must not be empty\n' >&2
    exit 1
  fi
  device_folder="$2"
else
  device_folder="/sdcard/RickNotesTest"
fi

if [[ ! -f $local_pdf || ! -r $local_pdf ]]; then
  printf 'error: PDF not found or unreadable: %s\n' "$local_pdf" >&2
  exit 1
fi

header="$(head -c 5 "$local_pdf" 2>/dev/null | tr -d '\0' || true)"
if [[ $header != "%PDF-" ]]; then
  printf 'error: file does not start with %%PDF-: %s\n' "$local_pdf" >&2
  exit 1
fi

if [[ ! $device_folder =~ ^/sdcard/[A-Za-z0-9._/-]+$ ]] || [[ $device_folder == *..* ]]; then
  printf 'error: device-folder must be a clean path under /sdcard/ (no .. or spaces), got: %s\n' "$device_folder" >&2
  exit 1
fi

pdf_name="${local_pdf##*/}"
if [[ $pdf_name == *$'\n'* || -z ${pdf_name//[[:space:]]/} ]]; then
  printf 'error: invalid PDF filename: %s\n' "$pdf_name" >&2
  exit 1
fi

adb_bin="$(resolve_adb_bin)"
serial="$(require_single_emulator "$adb_bin")"

"$adb_bin" -s "$serial" shell mkdir -p "$device_folder"
"$adb_bin" -s "$serial" push "$local_pdf" "$device_folder/$pdf_name"
printf 'Pushed %s to %s/%s on %s.\n' "$local_pdf" "$device_folder" "$pdf_name" "$serial"
