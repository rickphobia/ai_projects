#!/usr/bin/env bash
# Push a test PDF (default: fixtures/sample.pdf) into a folder on the emulator's /sdcard.
# Usage: bash helpers/push-test-pdf.sh [local-pdf] [device-folder]
set -euo pipefail

if (($# > 2)); then
  printf 'usage: bash helpers/push-test-pdf.sh [local-pdf] [device-folder]\n' >&2
  exit 1
fi

script_dir="$(CDPATH='' cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)"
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

sdk="${ANDROID_HOME:-$HOME/Android/Sdk}"
adb_bin="$sdk/platform-tools/adb"
if [[ ! -x $adb_bin ]]; then
  adb_bin="$(command -v adb || true)"
fi
if [[ -z $adb_bin || ! -x $adb_bin ]]; then
  printf 'error: adb not found at %s/platform-tools/adb or on PATH\n' "$sdk" >&2
  exit 1
fi

"$adb_bin" -e shell mkdir -p "$device_folder"
"$adb_bin" -e push "$local_pdf" "$device_folder/$pdf_name"
printf 'Pushed %s to %s/%s.\n' "$local_pdf" "$device_folder" "$pdf_name"
