#!/usr/bin/env bash
# Tests scripts/release.sh with a tiny APK and throwaway keys made here. Without the Android tools it says so and skips.
# Run: scripts/tests/release.test.sh
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
script="$here/../release.sh"
sdk="${ANDROID_HOME:-$HOME/Android/Sdk}"

# Any installed version will do: this tests the script, not the tools.
newest() { find "$sdk/$1" -path "$2" 2>/dev/null | sort -V | tail -1; }
apksigner="$(newest build-tools '*/apksigner')"
aapt2="$(newest build-tools '*/aapt2')"
android="$(newest platforms '*/android.jar')"
for need in "keytool:$(command -v keytool || true)" "apksigner:$apksigner" "aapt2:$aapt2" "android.jar:$android"; do
  if [[ -z ${need#*:} ]]; then
    echo "SKIPPED release.test.sh: no ${need%%:*} here, so nothing was signed or tested"
    exit 0
  fi
done

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
failures=0

check() {
  if [[ $2 == "$3" ]]; then
    echo "ok: $1"
  else
    echo "FAILED: $1: expected '$3', got '$2'"
    failures=$((failures + 1))
  fi
}

# An app of one manifest. make_apk <file> <package> <build number> [<application attributes>]
make_apk() {
  cat >"$work/AndroidManifest.xml" <<XML
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="$2">
  <application android:hasCode="false" ${4:-} />
</manifest>
XML
  "$aapt2" link -I "$android" --manifest "$work/AndroidManifest.xml" --version-code "$3" --version-name "$3" \
    --min-sdk-version 31 --target-sdk-version 36 -o "$1"
}

# make_key <keystore> <password file> <alias>
make_key() {
  keytool -genkeypair -keystore "$1" -storetype PKCS12 -storepass:file "$2" -alias "$3" -keyalg EC \
    -groupname secp256r1 -dname "CN=$3" -validity 2 2>/dev/null
}

signer() { "$apksigner" verify --print-certs "$1" | sed -n 's/.*certificate DN: //p'; }

secret="throwaway-$RANDOM$RANDOM"
echo "$secret" >"$work/password"
echo "wrong-$secret" >"$work/wrong"
make_key "$work/builder.p12" "$work/password" builder
make_key "$work/owner.p12" "$work/password" owner
app=com.rickphobia.deskwidget
make_apk "$work/plain.apk" "$app" 7
"$apksigner" sign --ks "$work/builder.p12" --ks-pass "file:$work/password" --out "$work/in.apk" "$work/plain.apk"
make_apk "$work/other.apk" com.example.other 7
make_apk "$work/debug.apk" "$app" 7 'android:debuggable="true"'

# The tools under test note their arguments, then do the real work. An SDK that isn't there makes the script use these.
mkdir "$work/bin"
for name in apksigner aapt2; do
  printf '#!/usr/bin/env bash\nprintf "%%s\\n" "$@" >>"%s"\nexec "%s" "$@"\n' "$work/args" "${!name}" >"$work/bin/$name"
  chmod +x "$work/bin/$name"
done

# release <password file> <arguments>...: its exit code; the output is in $work/output.
release() {
  local code=0
  PATH="$work/bin:$PATH" ANDROID_HOME="$work/none" DESK_WIDGET_KEYSTORE_FILE="$work/owner.p12" \
    DESK_WIDGET_KEYSTORE_PASSWORD_FILE="$1" DESK_WIDGET_KEY_ALIAS="${ALIAS:-}" \
    "$script" "${@:2}" >"$work/output" 2>&1 || code=$?
  echo "$code"
}

check "the APK came with the builder's key" "$(signer "$work/in.apk")" "CN=builder"
check "it signs" "$(release "$work/password" 7 "$work/in.apk" "$work/out.apk")" 0
check "the owner's key is the only one now" "$(signer "$work/out.apk")" "CN=owner"
check "the APK that came in is as it was" "$(signer "$work/in.apk")" "CN=builder"
check "it verifies what it signed" "$(grep -c '^verify$' "$work/args")" 1
check "the password isn't on a command line" "$(grep -cF "$secret" "$work/args" || true)" 0
check "nor in the output" "$(grep -cF "$secret" "$work/output" || true)" 0
check "a named key works too" "$(ALIAS=owner release "$work/password" 7 "$work/in.apk" "$work/named.apk")" 0

# refused <what> <password file> <build number> <APK> <words it must say>
refused() {
  check "$1 is refused" "$(release "$2" "$3" "$4" "$work/no.apk")" 1
  check "and says why" "$(grep -cF -- "$5" "$work/output" || true)" 1
  check "and leaves nothing" "$(find "$work" -name 'no.apk' -o -name '.release.*' | wc -l)" 0
}
refused "another build number" "$work/password" 8 "$work/in.apk" "doesn't have build number 8"
refused "a word as build number" "$work/password" x "$work/in.apk" "must be a whole number"
refused "another app" "$work/password" 7 "$work/other.apk" "is another app"
refused "a debug build" "$work/password" 7 "$work/debug.apk" "is a debug build"
refused "a missing password file" "$work/gone" 7 "$work/in.apk" "DESK_WIDGET_KEYSTORE_PASSWORD_FILE"
refused "a missing APK" "$work/password" 7 "$work/gone.apk" "no such APK"
check "a file already there is refused" "$(release "$work/password" 7 "$work/in.apk" "$work/out.apk")" 1
code="$(release "$work/wrong" 7 "$work/in.apk" "$work/no.apk")"
check "a wrong password fails" "$((code != 0))" 1
check "and leaves nothing" "$(find "$work" -name 'no.apk' -o -name '.release.*' | wc -l)" 0

if [[ $failures -gt 0 ]]; then
  echo "$failures failed"
  exit 1
fi
echo "all passed"
