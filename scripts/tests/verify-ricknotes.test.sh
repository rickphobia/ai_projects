#!/usr/bin/env bash
# Tests .agents/skills/verify-ricknotes helpers (build-debug.sh, install-and-start.sh)
# and SKILL.md Launch docs with stub adb/gradlew binaries (no real emulator or Gradle).
# Run: bash scripts/tests/verify-ricknotes.test.sh
set -euo pipefail

repo="$(CDPATH='' cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd -P)"
skill_dir="$repo/.agents/skills/verify-ricknotes"
build_src="$skill_dir/helpers/build-debug.sh"
install_src="$skill_dir/helpers/install-and-start.sh"
skill_md="$skill_dir/SKILL.md"

work="$(mktemp -d)"
trap 'rm -rf -- "$work"' EXIT
failures=0

ok() { printf 'ok   %s\n' "$1"; }
fail() { printf 'FAIL %s\n     %s\n' "$1" "$2"; failures=$((failures + 1)); }
assert_eq() { if [[ $3 == "$2" ]]; then ok "$1"; else fail "$1" "expected '$2', got '$3'"; fi; }
assert_has() { if [[ $3 == *"$2"* ]]; then ok "$1"; else fail "$1" "expected '$2' in: $3"; fi; }
assert_not_has() { if [[ $3 != *"$2"* ]]; then ok "$1"; else fail "$1" "unexpected '$2' in: $3"; fi; }

fake_repo="$work/fake repo"
fake_helpers="$fake_repo/.agents/skills/verify-ricknotes/helpers"
fake_project="$fake_repo/projects/ricknotes"
mkdir -p "$fake_helpers" "$fake_project"

cat >"$fake_project/gradlew" <<'STUB'
#!/usr/bin/env bash
set -euo pipefail
printf 'cwd=%s|android_home=%s|args=%s\n' "$(pwd -P)" "${ANDROID_HOME:-<unset>}" "$*" >>"${GRADLE_LOG:?}"
if [[ ${1:-} == "assembleDebug" ]]; then
  [[ ${FAKE_GRADLE_FAIL:-0} == "1" ]] && { echo "FAILURE: Build failed" >&2; exit 1; }
  if [[ ${FAKE_GRADLE_NO_APK:-0} != "1" ]]; then
    mkdir -p app/build/outputs/apk/debug
    printf 'fake-apk' >app/build/outputs/apk/debug/app-debug.apk
  fi
elif [[ ${1:-} == "--stop" && ${FAKE_STOP_FAIL:-0} == "1" ]]; then
  echo "stop failed" >&2; exit 1
fi
STUB
chmod +x "$fake_project/gradlew"

make_sdk() {
  local dir="$1"
  mkdir -p "$dir/platforms" "$dir/platform-tools"
  cat >"$dir/platform-tools/adb" <<'STUB'
#!/usr/bin/env bash
set -euo pipefail
[[ -n ${ADB_LOG:-} ]] && printf '%s\n' "$*" >>"$ADB_LOG"
if [[ ${1:-} == "devices" ]]; then
  [[ ${FAKE_ADB_DEVICES_FAIL:-0} == "1" ]] && { echo "adb: server failed" >&2; exit 1; }
  printf '%b' "${FAKE_ADB_DEVICES:-List of devices attached\n\n}"
  exit 0
fi
[[ ${1:-} == "-e" ]] && shift
case "${1:-}" in
  uninstall)
    case "${FAKE_UNINSTALL_MODE:-ok}" in
      ok) echo "Success" ;;
      internal_err) echo "Failure [DELETE_FAILED_INTERNAL_ERROR]"; exit 1 ;;
      not_installed) echo "Failure - not installed for 0"; exit 1 ;;
      unknown_pkg) echo "Unknown package: com.rickphobia.ricknotes"; exit 1 ;;
      no_emu) echo "adb: no emulators found" >&2; exit 1 ;;
    esac ;;
  install)
    case "${FAKE_INSTALL_MODE:-ok}" in
      ok) echo "Performing Streamed Install"; echo "Success" ;;
      downgrade_code) echo "Failure [INSTALL_FAILED_VERSION_DOWNGRADE]" >&2; exit 1 ;;
      downgrade_text) echo "Error: cannot downgrade installed package" >&2; exit 1 ;;
      other_fail) echo "Failure [INSTALL_FAILED_INSUFFICIENT_STORAGE]" >&2; exit 1 ;;
    esac ;;
esac
STUB
  chmod +x "$dir/platform-tools/adb"
}

fake_home="$work/home"
make_sdk "$fake_home/Android/Sdk"
empty_path_bin="$work/no-adb-bin"
mkdir -p "$empty_path_bin"
for cmd in bash dirname readlink pwd awk grep mkdir rm printf tr mktemp head cat wc; do
  if command -v "$cmd" >/dev/null 2>&1; then
    ln -sf "$(command -v "$cmd")" "$empty_path_bin/$cmd"
  fi
done
caller_dir="$work/elsewhere"
mkdir -p "$caller_dir"

# --- 1. build-debug.sh ---
cp "$build_src" "$fake_helpers/build-debug.sh"
chmod +x "$fake_helpers/build-debug.sh"
bd="$fake_helpers/build-debug.sh"
glog="$work/gradle.log"

: >"$glog"
rm -rf "$fake_project/app" "$fake_project/local.properties"
st=0
out="$(cd "$caller_dir" && env -u ANDROID_HOME HOME="$fake_home" GRADLE_LOG="$glog" \
  CDPATH="$work" GIT_DIR="$work/no-git" GIT_WORK_TREE="$work/no-tree" \
  bash "$bd" 2>&1)" || st=$?
assert_eq "build-debug: ANDROID_HOME unset uses fallback from outside repo" "0" "$st"
assert_has "build-debug: prints APK path" "projects/ricknotes/app/build/outputs/apk/debug/app-debug.apk" "$out"
glog_txt="$(cat "$glog")"
assert_has "build-debug: exports fallback ANDROID_HOME to gradlew" "android_home=$fake_home/Android/Sdk|args=assembleDebug" "$glog_txt"
assert_has "build-debug: stops Gradle daemon after assembleDebug" "args=--stop" "$glog_txt"
if [[ -e "$fake_project/local.properties" ]]; then lp_state="exists"; else lp_state="missing"; fi
assert_eq "build-debug: does not write local.properties" "missing" "$lp_state"

st=0
out="$(cd "$caller_dir" && env -u ANDROID_HOME HOME="$fake_home" GRADLE_LOG="$glog" \
  FAKE_ADB_DEVICES='List of devices attached\nR52W001\tdevice\n' bash "$bd" 2>&1)" || st=$?
assert_eq "build-debug: allows physical USB device in adb devices" "0" "$st"

for emu_state in 'emulator-5554\tdevice' 'emulator-5556\toffline'; do
  : >"$glog"
  st=0
  out="$(cd "$caller_dir" && env -u ANDROID_HOME HOME="$fake_home" GRADLE_LOG="$glog" \
    FAKE_ADB_DEVICES="List of devices attached\\n${emu_state}\\n" bash "$bd" 2>&1)" || st=$?
  assert_eq "build-debug: refuses when emulator running ($emu_state)" "1" "$st"
  assert_has "build-debug: points to shutdown.sh ($emu_state)" "shutdown.sh" "$out"
  assert_eq "build-debug: skips gradlew when emulator running ($emu_state)" "0" "$(wc -l <"$glog" | tr -d '[:space:]')"
done

no_plat="$work/no-plat-sdk"
mkdir -p "$no_plat/platform-tools"
cp "$fake_home/Android/Sdk/platform-tools/adb" "$no_plat/platform-tools/adb"
file_plat="$work/file-plat-sdk"
mkdir -p "$file_plat"
: >"$file_plat/platforms"
ln -s "$work/does-not-exist" "$work/broken-sdk-link"
nl_sdk="$fake_home/Android/Sdk"$'\n'
for case_item in \
  "missing platforms/|$no_plat" \
  "platforms is a regular file|$file_plat" \
  "non-existent ANDROID_HOME|$work/nope" \
  "whitespace ANDROID_HOME|   " \
  "tilde ANDROID_HOME|~/Android/Sdk" \
  "broken symlink ANDROID_HOME|$work/broken-sdk-link" \
  "trailing newline ANDROID_HOME|$nl_sdk"; do
  st=0
  out="$(ANDROID_HOME="${case_item#*|}" GRADLE_LOG="$glog" bash "$bd" 2>&1)" || st=$?
  assert_eq "build-debug: refuses ${case_item%%|*}" "1" "$st"
done

space_sdk="$work/my sdk dir"
make_sdk "$space_sdk"
ln -s "$space_sdk" "$work/sdk-link"
ln -s "$bd" "$work/link-build-debug.sh"
for case_item in \
  "relative ANDROID_HOME|my sdk dir" \
  "symlink ANDROID_HOME|$work/sdk-link" \
  "dotdot after symlink|$work/sdk-link/../my sdk dir"; do
  st=0
  out="$(cd "$work" && ANDROID_HOME="${case_item#*|}" GRADLE_LOG="$glog" bash "$work/link-build-debug.sh" 2>&1)" || st=$?
  assert_eq "build-debug: accepts ${case_item%%|*} via symlinked script" "0" "$st"
done

st=0; out="$(ANDROID_HOME="$space_sdk" FAKE_ADB_DEVICES_FAIL=1 GRADLE_LOG="$glog" bash "$bd" 2>&1)" || st=$?
assert_eq "build-debug: refuses when adb devices fails" "1" "$st"

no_adb_sdk="$work/no-adb-sdk"
mkdir -p "$no_adb_sdk/platforms"
st=0; out="$(PATH="$empty_path_bin" ANDROID_HOME="$no_adb_sdk" GRADLE_LOG="$glog" bash "$bd" 2>&1)" || st=$?
assert_eq "build-debug: refuses when adb missing" "1" "$st"

: >"$glog"
st=0; out="$(ANDROID_HOME="$space_sdk" FAKE_GRADLE_FAIL=1 GRADLE_LOG="$glog" bash "$bd" 2>&1)" || st=$?
assert_eq "build-debug: exits non-zero when assembleDebug fails" "1" "$st"
assert_has "build-debug: still stops daemon when assembleDebug fails" "args=--stop" "$(cat "$glog")"

st=0; out="$(ANDROID_HOME="$space_sdk" FAKE_STOP_FAIL=1 GRADLE_LOG="$glog" bash "$bd" 2>&1)" || st=$?
assert_eq "build-debug: exits non-zero when gradlew --stop fails" "1" "$st"

rm -rf "$fake_project/app"
st=0; out="$(ANDROID_HOME="$space_sdk" FAKE_GRADLE_NO_APK=1 GRADLE_LOG="$glog" bash "$bd" 2>&1)" || st=$?
assert_eq "build-debug: exits non-zero when expected APK missing" "1" "$st"

st=0; out="$(ANDROID_HOME="$space_sdk" GRADLE_LOG="$glog" bash "$bd" --extra 2>&1)" || st=$?
assert_eq "build-debug: refuses extra arguments" "1" "$st"

# --- 2. install-and-start.sh ---
apk="$work/dir with spaces/app-debug.apk"
mkdir -p "$work/dir with spaces"
printf 'apk-bytes' >"$apk"
adb_log="$work/adb.log"

for mode in ok internal_err not_installed unknown_pkg; do
  : >"$adb_log"
  st=0
  out="$(ANDROID_HOME="$fake_home/Android/Sdk" ADB_LOG="$adb_log" FAKE_UNINSTALL_MODE="$mode" \
    bash "$install_src" --fresh "$apk" 2>&1)" || st=$?
  assert_eq "install-and-start: --fresh succeeds (uninstall=$mode)" "0" "$st"
  assert_eq "install-and-start: --fresh uninstalls first ($mode)" "-e uninstall com.rickphobia.ricknotes" "$(head -n 1 "$adb_log")"
  assert_has "install-and-start: --fresh installs after uninstall ($mode)" "-e install $apk" "$(cat "$adb_log")"
done

: >"$adb_log"
st=0
out="$(ANDROID_HOME="$fake_home/Android/Sdk" ADB_LOG="$adb_log" FAKE_UNINSTALL_MODE=no_emu \
  bash "$install_src" --fresh "$apk" 2>&1)" || st=$?
assert_eq "install-and-start: --fresh fails on real adb uninstall error" "1" "$st"
assert_not_has "install-and-start: --fresh skips install on uninstall error" "-e install " "$(cat "$adb_log")"

: >"$adb_log"
st=0
out="$(ANDROID_HOME="$fake_home/Android/Sdk" ADB_LOG="$adb_log" bash "$install_src" "$apk" 2>&1)" || st=$?
assert_eq "install-and-start: without --fresh succeeds" "0" "$st"
assert_has "install-and-start: without --fresh uses install -r" "-e install -r $apk" "$(cat "$adb_log")"
assert_not_has "install-and-start: without --fresh does not uninstall" "uninstall" "$(cat "$adb_log")"

for dmode in downgrade_code downgrade_text; do
  : >"$adb_log"
  st=0
  out="$(ANDROID_HOME="$fake_home/Android/Sdk" ADB_LOG="$adb_log" FAKE_INSTALL_MODE="$dmode" \
    bash "$install_src" "$apk" 2>&1)" || st=$?
  assert_eq "install-and-start: downgrade without --fresh fails ($dmode)" "1" "$st"
  assert_has "install-and-start: downgrade advises --fresh ($dmode)" "--fresh" "$out"
  assert_has "install-and-start: downgrade warns data wipe ($dmode)" "wipes" "$out"
  assert_not_has "install-and-start: downgrade skips launch ($dmode)" "monkey" "$(cat "$adb_log")"
done

: >"$adb_log"
st=0
out="$(ANDROID_HOME="$fake_home/Android/Sdk" ADB_LOG="$adb_log" FAKE_INSTALL_MODE=other_fail \
  bash "$install_src" "$apk" 2>&1)" || st=$?
assert_eq "install-and-start: other install failure exits non-zero" "1" "$st"
assert_not_has "install-and-start: other install failure skips --fresh hint" "--fresh" "$out"

not_apk="$work/app.txt"
printf 'x' >"$not_apk"
ln -s "$work/missing.apk" "$work/broken.apk"
ln -s "$work/dir with spaces" "$work/space-link"
for bad_case in \
  "unknown flag|--bogus" \
  "empty apk path|" \
  "whitespace apk path|   " \
  "tilde apk path|~/app-debug.apk" \
  "missing apk path|$work/missing.apk" \
  "non-apk extension|$not_apk" \
  "broken symlink apk|$work/broken.apk" \
  "trailing newline apk|$apk"$'\n'; do
  st=0
  out="$(ANDROID_HOME="$fake_home/Android/Sdk" bash "$install_src" "${bad_case#*|}" 2>&1)" || st=$?
  assert_eq "install-and-start: refuses ${bad_case%%|*}" "1" "$st"
done

: >"$adb_log"
st=0
out="$(cd "$work" && ANDROID_HOME="$fake_home/Android/Sdk" ADB_LOG="$adb_log" \
  CDPATH="$work" GIT_DIR="$work/no-git" GIT_WORK_TREE="$work/no-tree" \
  bash "$install_src" "space-link/../dir with spaces/app-debug.apk" 2>&1)" || st=$?
assert_eq "install-and-start: accepts relative symlink/.. path with spaces and odd env" "0" "$st"

# --- 3. SKILL.md ---
skill_txt="$(cat "$skill_md")"
assert_has "SKILL.md: Launch step 1 calls build-debug.sh" "bash .agents/skills/verify-ricknotes/helpers/build-debug.sh" "$skill_txt"
assert_not_has "SKILL.md: old raw gradlew command removed" "(cd projects/ricknotes && ./gradlew assembleDebug && ./gradlew --stop)" "$skill_txt"
assert_has "SKILL.md: documents --fresh uninstall behavior" "uninstall" "$skill_txt"

if ((failures > 0)); then
  printf '%d check(s) failed\n' "$failures"
  exit 1
fi
printf 'all checks passed\n'
