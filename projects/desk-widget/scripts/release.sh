#!/usr/bin/env bash
# Signs an APK that was built elsewhere with a throwaway key, using the owner's own key.
# Run: scripts/release.sh BUILD_NUMBER APK_IN APK_OUT
#
# DESK_WIDGET_KEYSTORE_FILE           the keystore; it stays on this machine
# DESK_WIDGET_KEYSTORE_PASSWORD_FILE  a file whose first line is its password
# DESK_WIDGET_KEY_ALIAS               only for a keystore with more than one key
#
# The password is read by apksigner itself: it is never on a command line, in the output or in a variable here.
set -euo pipefail

fail() {
  echo "release: $1" >&2
  exit 1
}

[[ $# -eq 3 ]] || fail "use: scripts/release.sh BUILD_NUMBER APK_IN APK_OUT"
number=$1 in=$2 out=$3
[[ $number =~ ^[1-9][0-9]{0,8}$ ]] || fail "BUILD_NUMBER must be a whole number from 1"
[[ -f $in ]] || fail "no such APK: $in"
[[ ! -e $out ]] || fail "$out is already there"

keystore=${DESK_WIDGET_KEYSTORE_FILE:-}
password=${DESK_WIDGET_KEYSTORE_PASSWORD_FILE:-}
[[ -n $keystore ]] || fail "set DESK_WIDGET_KEYSTORE_FILE"
[[ -n $password ]] || fail "set DESK_WIDGET_KEYSTORE_PASSWORD_FILE"
[[ -r $keystore ]] || fail "can't read the file in DESK_WIDGET_KEYSTORE_FILE"
[[ -s $password && -r $password ]] || fail "can't read the file in DESK_WIDGET_KEYSTORE_PASSWORD_FILE, or it is empty"

here="$(cd "$(dirname "$0")" && pwd)"
version="$(sed -n 's/^buildTools = "\(.*\)"$/\1/p' "$here/../gradle/libs.versions.toml")"
tools="${ANDROID_HOME:-$HOME/Android/Sdk}/build-tools/$version"

# The pinned tool, or the one on the PATH where the pinned SDK isn't installed.
tool() {
  if [[ -x $tools/$1 ]]; then
    echo "$tools/$1"
  else
    command -v "$1" || fail "no $1: run scripts/setup-android-sdk.sh"
  fi
}
apksigner="$(tool apksigner)"
aapt2="$(tool aapt2)"

# Android refuses an update whose number isn't higher, so a mix-up here would only show on the phone.
about="$("$aapt2" dump badging "$in")" || fail "$in isn't a readable APK"
[[ $about == *"package: name='com.rickphobia.deskwidget'"* ]] || fail "$in is another app"
[[ $about == *" versionCode='$number' "* ]] || fail "$in doesn't have build number $number"
[[ $about != *application-debuggable* ]] || fail "$in is a debug build; build it with assembleRelease"

# Written beside its place first, so that a failed run leaves nothing that looks finished.
work="$(mktemp -d "$(dirname "$out")/.release.XXXXXX")"
trap 'rm -rf "$work"' EXIT

key=(--ks "$keystore" --ks-pass "file:$password")
[[ -z ${DESK_WIDGET_KEY_ALIAS:-} ]] || key+=(--ks-key-alias "$DESK_WIDGET_KEY_ALIAS")
"$apksigner" sign "${key[@]}" --out "$work/signed.apk" "$in"
"$apksigner" verify "$work/signed.apk"
mv -n "$work/signed.apk" "$out"
echo "release: signed and verified build $number: $out"
