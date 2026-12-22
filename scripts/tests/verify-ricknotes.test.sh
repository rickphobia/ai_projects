#!/usr/bin/env bash
# The `bash -c '...' _ ARGS` calls below pass their arguments as $1.. on purpose, so single quotes are right.
# shellcheck disable=SC2016
# Tests .agents/skills/verify-ricknotes helpers and docs with stub adb/gradlew/emulator binaries.
# Run: bash scripts/tests/verify-ricknotes.test.sh
set -euo pipefail

repo="$(CDPATH='' cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd -P)"
skill_dir="$repo/.agents/skills/verify-ricknotes"
helpers_dir="$skill_dir/helpers"
work="$(mktemp -d)"
export HOME="$work/home"
trap 'rm -rf -- "$work"' EXIT
failures=0

ok() { printf 'ok   %s\n' "$1"; }
fail() { printf 'FAIL %s\n     %s\n' "$1" "$2"; failures=$((failures + 1)); }
assert_eq() { if [[ $3 == "$2" ]]; then ok "$1"; else fail "$1" "expected '$2', got '$3'"; fi; }
assert_ne() { if [[ $3 != "$2" ]]; then ok "$1"; else fail "$1" "expected not '$2', got '$3'"; fi; }
assert_has() { if [[ $3 == *"$2"* ]]; then ok "$1"; else fail "$1" "expected '$2' in: $3"; fi; }
assert_not_has() { if [[ $3 != *"$2"* ]]; then ok "$1"; else fail "$1" "unexpected '$2' in: $3"; fi; }
run_cap() { st=0; out="$("$@" 2>&1)" || st=$?; }

fake_repo="$work/fake repo"
fake_helpers="$fake_repo/.agents/skills/verify-ricknotes/helpers"
fake_project="$fake_repo/projects/ricknotes"
mkdir -p "$fake_helpers" "$fake_project" "$fake_repo/scripts"
cp "$repo/scripts/emulator-vm.sh" "$fake_repo/scripts/"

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

write_adb_stub() {
  cat >"$1" <<'STUB'
#!/usr/bin/env bash
set -euo pipefail
[[ -n ${ADB_LOG:-} ]] && printf '%s\n' "$*" >>"$ADB_LOG"
if [[ ${1:-} == "devices" ]]; then
  if [[ -n ${FAKE_ADB_DEVICES_SEQ_FILE:-} && -f $FAKE_ADB_DEVICES_SEQ_FILE ]]; then
    line="$(head -n 1 "$FAKE_ADB_DEVICES_SEQ_FILE")"
    tail -n +2 "$FAKE_ADB_DEVICES_SEQ_FILE" >"$FAKE_ADB_DEVICES_SEQ_FILE.tmp"
    mv "$FAKE_ADB_DEVICES_SEQ_FILE.tmp" "$FAKE_ADB_DEVICES_SEQ_FILE"
    [[ $line == "FAIL" ]] && { echo "adb: server failed" >&2; exit 1; }
    printf '%b' "$line"; exit 0
  fi
  [[ ${FAKE_ADB_DEVICES_FAIL:-0} == "1" ]] && { echo "adb: server failed" >&2; exit 1; }
  printf '%b' "${FAKE_ADB_DEVICES-List of devices attached\n\n}"; exit 0
fi
if [[ ${1:-} == "-s" ]]; then shift 2; elif [[ ${1:-} == "-e" || ${1:-} == "-d" ]]; then shift; fi
case "${1:-}" in
  uninstall) case "${FAKE_UNINSTALL_MODE:-ok}" in
    ok) echo "Success" ;; internal_err) echo "Failure [DELETE_FAILED_INTERNAL_ERROR]"; exit 1 ;;
    not_installed) echo "Failure - not installed for 0"; exit 1 ;;
    unknown_pkg) echo "Unknown package: com.rickphobia.ricknotes"; exit 1 ;;
    no_emu) echo "adb: device not found" >&2; exit 1 ;; esac ;;
  install) case "${FAKE_INSTALL_MODE:-ok}" in
    ok) echo "Performing Streamed Install"; echo "Success" ;;
    downgrade_code) echo "Failure [INSTALL_FAILED_VERSION_DOWNGRADE]" >&2; exit 1 ;;
    downgrade_text) echo "Error: cannot downgrade installed package" >&2; exit 1 ;;
    other_fail) echo "Failure [INSTALL_FAILED_INSUFFICIENT_STORAGE]" >&2; exit 1 ;; esac ;;
  exec-out) if [[ ${2:-} == "screencap" ]]; then printf '\x89PNG\r\n\x1a\nfake'
    elif [[ ${2:-} == "cat" ]]; then printf '<hierarchy><node text="Pick folder" content-desc="" clickable="true" bounds="[0,0][100,40]"/></hierarchy>'; fi ;;
  logcat) if [[ ${2:-} == "-d" ]]; then echo "01-01 00:00:00.000 D/RickNotes: started"; fi ;;
  emu) if [[ ${2:-} == "kill" ]]; then echo "OK: killing emulator, bye bye"; fi ;;
  shell) if [[ ${2:-} == "uiautomator" ]]; then echo "UI hierchary dumped to: /sdcard/ui.xml"; fi ;;
esac
STUB
  chmod +x "$1"
}

make_sdk() {
  local dir="$1"
  mkdir -p "$dir/platforms" "$dir/platform-tools" "$dir/emulator"
  write_adb_stub "$dir/platform-tools/adb"
  cat >"$dir/emulator/emulator" <<'STUB'
#!/usr/bin/env bash
set -euo pipefail
if [[ ${1:-} == "-list-avds" ]]; then printf 'ricknotes-tablet\n'; exit 0; fi
if [[ -n ${EMU_LOG:-} ]]; then printf '%s\n' "$*" >>"$EMU_LOG"; fi
STUB
  chmod +x "$dir/emulator/emulator"
}

fake_home="$work/home"; make_sdk "$fake_home/Android/Sdk"
stub_path_bin="$work/path-bin"; mkdir -p "$stub_path_bin"
write_adb_stub "$stub_path_bin/adb"
printf '#!/usr/bin/env bash\nexit 0\n' >"$stub_path_bin/java"; chmod +x "$stub_path_bin/java"
no_sdk_home="$work/no-sdk-home"; empty_path_bin="$work/no-adb-bin"; caller_dir="$work/elsewhere"
mkdir -p "$no_sdk_home" "$empty_path_bin" "$caller_dir"
for cmd in bash dirname readlink pwd awk grep mkdir rm printf tr mktemp head cat wc tail mv; do
  command -v "$cmd" >/dev/null 2>&1 && ln -sf "$(command -v "$cmd")" "$empty_path_bin/$cmd"
done

# --- 1. build-debug.sh ---
cp "$helpers_dir/build-debug.sh" "$helpers_dir/emulator-serial.sh" "$fake_helpers/"
chmod +x "$fake_helpers"/*.sh
bd="$fake_helpers/build-debug.sh"; glog="$work/gradle.log"
: >"$glog"; rm -rf "$fake_project/app" "$fake_project/local.properties"
run_cap bash -c 'cd "$1" && env -u ANDROID_HOME HOME="$2" GRADLE_LOG="$3" CDPATH="$4" GIT_DIR="$4/no-git" GIT_WORK_TREE="$4/no-tree" bash "$5"' \
  _ "$caller_dir" "$fake_home" "$glog" "$work" "$bd"
assert_eq "build-debug: ANDROID_HOME unset uses fallback from outside repo" "0" "$st"
assert_has "build-debug: prints APK path" "projects/ricknotes/app/build/outputs/apk/debug/app-debug.apk" "$out"
glog_txt="$(cat "$glog")"
assert_has "build-debug: exports fallback ANDROID_HOME to gradlew" "android_home=$fake_home/Android/Sdk|args=assembleDebug" "$glog_txt"
assert_has "build-debug: stops Gradle daemon after assembleDebug" "args=--stop" "$glog_txt"
if [[ -e "$fake_project/local.properties" ]]; then lp_state="exists"; else lp_state="missing"; fi
assert_eq "build-debug: does not write local.properties" "missing" "$lp_state"
run_cap env -u ANDROID_HOME HOME="$fake_home" GRADLE_LOG="$glog" FAKE_ADB_DEVICES='List of devices attached\nR52W001\tdevice\n' bash "$bd"
assert_eq "build-debug: allows physical USB device in adb devices" "0" "$st"

for emu_state in 'emulator-5554\tdevice' 'emulator-5556\toffline'; do
  : >"$glog"
  run_cap env -u ANDROID_HOME HOME="$fake_home" GRADLE_LOG="$glog" FAKE_ADB_DEVICES="List of devices attached\\n${emu_state}\\n" bash "$bd"
  assert_eq "build-debug: refuses when emulator running ($emu_state)" "1" "$st"
  assert_has "build-debug: points to shutdown.sh ($emu_state)" "shutdown.sh" "$out"
  assert_eq "build-debug: skips gradlew when emulator running ($emu_state)" "0" "$(wc -l <"$glog" | tr -d '[:space:]')"
done

no_plat="$work/no-plat-sdk"; mkdir -p "$no_plat/platform-tools"; cp "$fake_home/Android/Sdk/platform-tools/adb" "$no_plat/platform-tools/adb"
file_plat="$work/file-plat-sdk"; mkdir -p "$file_plat"; : >"$file_plat/platforms"
ln -s "$work/does-not-exist" "$work/broken-sdk-link"; nl_sdk="$fake_home/Android/Sdk"$'\n'
for case_item in "missing platforms/|$no_plat" "platforms is a regular file|$file_plat" \
  "non-existent ANDROID_HOME|$work/nope" "whitespace ANDROID_HOME|   " \
  "tilde ANDROID_HOME|~/Android/Sdk" "broken symlink ANDROID_HOME|$work/broken-sdk-link" \
  "trailing newline ANDROID_HOME|$nl_sdk"; do
  run_cap env ANDROID_HOME="${case_item#*|}" GRADLE_LOG="$glog" bash "$bd"
  assert_eq "build-debug: refuses ${case_item%%|*}" "1" "$st"
done

space_sdk="$work/my sdk dir"; make_sdk "$space_sdk"
ln -s "$space_sdk" "$work/sdk-link"; ln -s "$bd" "$work/link-build-debug.sh"
for case_item in "relative ANDROID_HOME|my sdk dir" "symlink ANDROID_HOME|$work/sdk-link" "dotdot after symlink|$work/sdk-link/../my sdk dir"; do
  run_cap bash -c 'cd "$1" && ANDROID_HOME="$2" GRADLE_LOG="$3" bash "$4"' _ "$work" "${case_item#*|}" "$glog" "$work/link-build-debug.sh"
  assert_eq "build-debug: accepts ${case_item%%|*} via symlinked script" "0" "$st"
done

: >"$glog"; run_cap env ANDROID_HOME="$space_sdk" FAKE_ADB_DEVICES_FAIL=1 GRADLE_LOG="$glog" bash "$bd"
assert_eq "build-debug: refuses when adb devices fails" "1" "$st"
assert_eq "build-debug: skips gradlew when adb devices fails" "0" "$(wc -l <"$glog" | tr -d '[:space:]')"
for bad_adb in "empty|" "whitespace|   \n" "no header|random error\n" \
  "duplicate header|List of devices attached\nList of devices attached\n" \
  "malformed line|List of devices attached\nbroken_only_serial\n" \
  "protocol fault|List of devices attached\nerror: protocol fault\n"; do
  : >"$glog"; run_cap env ANDROID_HOME="$space_sdk" FAKE_ADB_DEVICES="${bad_adb#*|}" GRADLE_LOG="$glog" bash "$bd"
  assert_eq "build-debug: refuses unreadable adb devices (${bad_adb%%|*})" "1" "$st"
  assert_eq "build-debug: skips gradlew on unreadable adb devices (${bad_adb%%|*})" "0" "$(wc -l <"$glog" | tr -d '[:space:]')"
done

no_adb_sdk="$work/no-adb-sdk"; mkdir -p "$no_adb_sdk/platforms"
run_cap env PATH="$empty_path_bin" ANDROID_HOME="$no_adb_sdk" GRADLE_LOG="$glog" bash "$bd"; assert_eq "build-debug: refuses when adb missing" "1" "$st"
: >"$glog"; run_cap env ANDROID_HOME="$space_sdk" FAKE_GRADLE_FAIL=1 GRADLE_LOG="$glog" bash "$bd"
assert_eq "build-debug: exits non-zero when assembleDebug fails" "1" "$st"
assert_has "build-debug: still stops daemon when assembleDebug fails" "args=--stop" "$(cat "$glog")"
run_cap env ANDROID_HOME="$space_sdk" FAKE_STOP_FAIL=1 GRADLE_LOG="$glog" bash "$bd"; assert_eq "build-debug: exits non-zero when gradlew --stop fails" "1" "$st"
rm -rf "$fake_project/app"; run_cap env ANDROID_HOME="$space_sdk" FAKE_GRADLE_NO_APK=1 GRADLE_LOG="$glog" bash "$bd"; assert_eq "build-debug: exits non-zero when expected APK missing" "1" "$st"
run_cap env ANDROID_HOME="$space_sdk" GRADLE_LOG="$glog" bash "$bd" --extra; assert_eq "build-debug: refuses extra arguments" "1" "$st"

# --- 2. install-and-start.sh ---
install_src="$helpers_dir/install-and-start.sh"
apk="$work/dir with spaces/app-debug.apk"; mkdir -p "$work/dir with spaces"; printf 'apk-bytes' >"$apk"
adb_log="$work/adb.log"; emu_one='List of devices attached\nemulator-5554\tdevice\n'
for mode in ok internal_err not_installed unknown_pkg; do
  : >"$adb_log"
  run_cap env ANDROID_HOME="$fake_home/Android/Sdk" ADB_LOG="$adb_log" FAKE_ADB_DEVICES="$emu_one" FAKE_UNINSTALL_MODE="$mode" bash "$install_src" --fresh "$apk"
  assert_eq "install-and-start: --fresh succeeds (uninstall=$mode)" "0" "$st"
  assert_has "install-and-start: --fresh uninstalls on verified serial ($mode)" "-s emulator-5554 uninstall com.rickphobia.ricknotes" "$(cat "$adb_log")"
  assert_has "install-and-start: --fresh installs after uninstall ($mode)" "-s emulator-5554 install $apk" "$(cat "$adb_log")"
done
: >"$adb_log"; run_cap env ANDROID_HOME="$fake_home/Android/Sdk" ADB_LOG="$adb_log" FAKE_ADB_DEVICES="$emu_one" FAKE_UNINSTALL_MODE=no_emu bash "$install_src" --fresh "$apk"
assert_eq "install-and-start: --fresh fails on real adb uninstall error" "1" "$st"
assert_not_has "install-and-start: --fresh skips install on uninstall error" "install $apk" "$(cat "$adb_log")"
: >"$adb_log"; run_cap env ANDROID_HOME="$fake_home/Android/Sdk" ADB_LOG="$adb_log" FAKE_ADB_DEVICES="$emu_one" bash "$install_src" "$apk"
assert_eq "install-and-start: without --fresh succeeds" "0" "$st"
assert_has "install-and-start: without --fresh uses install -r" "-s emulator-5554 install -r $apk" "$(cat "$adb_log")"
assert_not_has "install-and-start: without --fresh does not uninstall" "uninstall" "$(cat "$adb_log")"
for dmode in downgrade_code downgrade_text; do
  : >"$adb_log"; run_cap env ANDROID_HOME="$fake_home/Android/Sdk" ADB_LOG="$adb_log" FAKE_ADB_DEVICES="$emu_one" FAKE_INSTALL_MODE="$dmode" bash "$install_src" "$apk"
  assert_eq "install-and-start: downgrade without --fresh fails ($dmode)" "1" "$st"
  assert_has "install-and-start: downgrade advises --fresh ($dmode)" "--fresh" "$out"
  assert_has "install-and-start: downgrade warns data wipe ($dmode)" "wipes" "$out"
  assert_not_has "install-and-start: downgrade skips launch ($dmode)" "monkey" "$(cat "$adb_log")"
done
: >"$adb_log"; run_cap env ANDROID_HOME="$fake_home/Android/Sdk" ADB_LOG="$adb_log" FAKE_ADB_DEVICES="$emu_one" FAKE_INSTALL_MODE=other_fail bash "$install_src" "$apk"
assert_eq "install-and-start: other install failure exits non-zero" "1" "$st"
assert_not_has "install-and-start: other install failure skips --fresh hint" "--fresh" "$out"

not_apk="$work/app.txt"; printf 'x' >"$not_apk"
ln -s "$work/missing.apk" "$work/broken.apk"; ln -s "$work/dir with spaces" "$work/space-link"
for bad_case in "unknown flag|--bogus" "empty apk path|" "whitespace apk path|   " "tilde apk path|~/app-debug.apk" \
  "missing apk path|$work/missing.apk" "non-apk extension|$not_apk" "broken symlink apk|$work/broken.apk" "trailing newline apk|$apk"$'\n'; do
  run_cap env ANDROID_HOME="$fake_home/Android/Sdk" FAKE_ADB_DEVICES="$emu_one" bash "$install_src" "${bad_case#*|}"
  assert_eq "install-and-start: refuses ${bad_case%%|*}" "1" "$st"
done
: >"$adb_log"
run_cap bash -c 'cd "$1" && ANDROID_HOME="$2" ADB_LOG="$3" FAKE_ADB_DEVICES="$4" CDPATH="$1" GIT_DIR="$1/no-git" GIT_WORK_TREE="$1/no-tree" bash "$5" "space-link/../dir with spaces/app-debug.apk"' \
  _ "$work" "$fake_home/Android/Sdk" "$adb_log" "$emu_one" "$install_src"
assert_eq "install-and-start: accepts relative symlink/.. path with spaces and odd env" "0" "$st"

# --- 3. Verified emulator targeting & unknown adb state (stub adb on PATH) ---
emu_serial="$helpers_dir/emulator-serial.sh"
run_path_adb() { run_cap env -u ANDROID_HOME HOME="$no_sdk_home" PATH="$stub_path_bin:$PATH" ADB_LOG="$adb_log" RICKNOTES_SHUTDOWN_TIMEOUT=0 "$@"; }
wireless_only='List of devices attached\n192.0.2.5:5555\tdevice\n'
emu_and_tablet='List of devices attached\nemulator-5554\tdevice\n192.0.2.5:5555\tdevice\n'
two_emus='List of devices attached\nemulator-5554\tdevice\nemulator-5556\tdevice\n'
offline_emu='List of devices attached\nemulator-5554\toffline\n'

: >"$adb_log"; run_path_adb FAKE_ADB_DEVICES="$wireless_only" bash "$install_src" --fresh "$apk"
assert_ne "wireless-only: install-and-start refuses" "0" "$st"; assert_has "wireless-only: install-and-start names wireless serial" "192.0.2.5:5555" "$out"
run_path_adb FAKE_ADB_DEVICES="$wireless_only" bash -c 'serial="$(bash "$1")" && adb -s "$serial" shell rm -rf /sdcard/RickNotesTest' _ "$emu_serial"
assert_ne "wireless-only: cleanup refuses" "0" "$st"
run_path_adb FAKE_ADB_DEVICES="$wireless_only" bash "$helpers_dir/screenshot.sh" "$work/shot.png"
assert_ne "wireless-only: screenshot refuses" "0" "$st"
assert_eq "wireless-only: stub recorded no install/uninstall/shell/exec-out" "" "$(awk '$0 != "devices" {print}' "$adb_log")"

: >"$adb_log"
run_path_adb FAKE_ADB_DEVICES="$emu_and_tablet" bash "$install_src" --fresh "$apk"; assert_eq "emu+tablet: install-and-start succeeds" "0" "$st"
ln -s "$helpers_dir/screenshot.sh" "$work/link-screenshot.sh"
run_path_adb FAKE_ADB_DEVICES="$emu_and_tablet" bash "$work/link-screenshot.sh" "$work/shot.png"; assert_eq "emu+tablet: symlinked screenshot succeeds" "0" "$st"
run_path_adb FAKE_ADB_DEVICES="$emu_and_tablet" bash "$helpers_dir/push-test-pdf.sh"; assert_eq "emu+tablet: push-test-pdf succeeds" "0" "$st"
run_path_adb FAKE_ADB_DEVICES="$emu_and_tablet" bash "$helpers_dir/dump-ui.sh"; assert_eq "emu+tablet: dump-ui succeeds" "0" "$st"
run_path_adb FAKE_ADB_DEVICES="$emu_and_tablet" bash "$helpers_dir/tap-text.sh" "Pick folder"; assert_eq "emu+tablet: tap-text succeeds" "0" "$st"
run_path_adb FAKE_ADB_DEVICES="$emu_and_tablet" bash "$helpers_dir/logcat.sh" "$work/log.txt"; assert_eq "emu+tablet: logcat succeeds" "0" "$st"
run_path_adb FAKE_ADB_DEVICES="$emu_and_tablet" bash -c 'serial="$(bash "$1")" && adb -s "$serial" shell rm -rf /sdcard/RickNotesTest' _ "$emu_serial"
assert_eq "emu+tablet: cleanup succeeds" "0" "$st"
seq_file="$work/shutdown-seq.txt"
printf '%s\n%s\n' 'List of devices attached\nemulator-5554\tdevice\n192.0.2.5:5555\tdevice\n' 'List of devices attached\n192.0.2.5:5555\tdevice\n' >"$seq_file"
run_path_adb FAKE_ADB_DEVICES_SEQ_FILE="$seq_file" bash "$helpers_dir/shutdown.sh"; assert_eq "emu+tablet: shutdown succeeds" "0" "$st"
assert_eq "emu+tablet: every non-devices adb call carries -s emulator-5554" "" "$(awk '$0 != "devices" && $0 !~ /^-s emulator-5554 / {print}' "$adb_log")"

for case_item in "two emulators|$two_emus|emulator-5556" "offline emulator|$offline_emu|offline" \
  "non-numeric serial|List of devices attached\nemulator-abc\tdevice\n|emulator-abc"; do
  label="${case_item%%|*}"; rest="${case_item#*|}"; dev="${rest%%|*}"; expect="${rest#*|}"
  : >"$adb_log"
  run_path_adb FAKE_ADB_DEVICES="$dev" bash "$emu_serial"; assert_ne "$label: emulator-serial refuses" "0" "$st"; assert_has "$label: emulator-serial names seen" "$expect" "$out"
  run_path_adb FAKE_ADB_DEVICES="$dev" bash "$install_src" --fresh "$apk"; assert_ne "$label: install-and-start refuses" "0" "$st"
  run_path_adb FAKE_ADB_DEVICES="$dev" bash "$helpers_dir/screenshot.sh" "$work/shot2.png"; assert_ne "$label: screenshot refuses" "0" "$st"
  run_path_adb FAKE_ADB_DEVICES="$dev" bash "$helpers_dir/shutdown.sh"
  if [[ $label == "non-numeric serial" ]]; then assert_eq "$label: shutdown sees no emulator" "0" "$st"
  else assert_ne "$label: shutdown refuses" "0" "$st"; assert_has "$label: shutdown names seen" "$expect" "$out"; fi
  assert_eq "$label: stub recorded no target adb calls" "" "$(awk '$0 != "devices" {print}' "$adb_log")"
done

emu_log="$work/emu.log"
for bad_mode in "exit1|1|" "noheader|0|broken output\n" "protofault|0|List of devices attached\nerror: protocol fault\n"; do
  mname="${bad_mode%%|*}"; rest="${bad_mode#*|}"; mfail="${rest%%|*}"; mdev="${rest#*|}"
  run_cap env ANDROID_HOME="$fake_home/Android/Sdk" PATH="$stub_path_bin:$PATH" FAKE_ADB_DEVICES_FAIL="$mfail" FAKE_ADB_DEVICES="$mdev" bash "$helpers_dir/doctor.sh"
  assert_ne "adb $mname: doctor exits non-zero" "0" "$st"
  run_path_adb FAKE_ADB_DEVICES_FAIL="$mfail" FAKE_ADB_DEVICES="$mdev" bash "$helpers_dir/shutdown.sh"
  assert_ne "adb $mname: shutdown exits non-zero" "0" "$st"
  : >"$emu_log"
  run_cap env ANDROID_HOME="$fake_home/Android/Sdk" EMU_LOG="$emu_log" RICKNOTES_BOOT_TIMEOUT=0 RICKNOTES_POST_BOOT_WAIT=0 FAKE_ADB_DEVICES_FAIL="$mfail" FAKE_ADB_DEVICES="$mdev" bash "$helpers_dir/boot-emulator.sh"
  assert_ne "adb $mname: boot-emulator refuses" "0" "$st"
  assert_eq "adb $mname: boot-emulator does not launch emulator" "0" "$(wc -l <"$emu_log" | tr -d '[:space:]')"
done
for wait_bad in 'FAIL' 'List of devices attached\nerror: protocol fault\n'; do
  printf '%s\n%s\n' 'List of devices attached\nemulator-5554\tdevice\n' "$wait_bad" >"$seq_file"
  run_path_adb FAKE_ADB_DEVICES_SEQ_FILE="$seq_file" bash "$helpers_dir/shutdown.sh"; assert_ne "shutdown: exits non-zero when adb devices breaks during wait ($wait_bad)" "0" "$st"
done
run_path_adb FAKE_ADB_DEVICES='* daemon not running; starting now at tcp:5037\r\n* daemon started successfully\r\nList of devices attached\r\nemulator-5554\tdevice\r\n' \
  CDPATH="$work" GIT_DIR="$work/no-git" GIT_WORK_TREE="$work/no-tree" bash "$emu_serial"
assert_eq "emulator-serial: accepts daemon preamble, CRLF and odd env" "0" "$st"; assert_eq "emulator-serial: prints clean serial" "emulator-5554" "$out"
run_path_adb FAKE_ADB_DEVICES='List of devices attached\n' bash "$emu_serial"; assert_eq "emulator-serial: header only exits 1" "1" "$st"
for bad_line in "3 fields|List of devices attached\nemulator-5554\tdevice\textra\n" "unknown state|List of devices attached\nemulator-5554\thost\n" \
  "empty|" "space in serial|List of devices attached\nemu 5554\tdevice\n"; do
  run_path_adb FAKE_ADB_DEVICES="${bad_line#*|}" bash "$emu_serial"; assert_eq "emulator-serial: ${bad_line%%|*} exits 3" "3" "$st"
done
run_cap bash "$emu_serial" --extra; assert_eq "emulator-serial: refuses extra arguments" "3" "$st"
run_cap env PATH="$empty_path_bin" ANDROID_HOME="$no_adb_sdk" bash "$emu_serial"; assert_eq "emulator-serial: refuses missing adb" "3" "$st"

# --- 4. SKILL.md & static grep across skill folder ---
skill_txt="$(cat "$skill_dir/SKILL.md")"
assert_has "SKILL.md: Launch step 1 calls build-debug.sh" "bash .agents/skills/verify-ricknotes/helpers/build-debug.sh" "$skill_txt"
assert_not_has "SKILL.md: old raw gradlew command removed" "(cd projects/ricknotes && ./gradlew assembleDebug && ./gradlew --stop)" "$skill_txt"
assert_has "SKILL.md: documents --fresh uninstall behavior" "uninstall" "$skill_txt"
bad_flags="$(grep -rnE '(adb|adb_bin"?|ADB"?)[[:space:]]+-[ed]\b' "$skill_dir/SKILL.md" "$skill_dir/helpers" "$skill_dir/features" || true)"
bad_helpers="$(grep -rnE '"[$]adb_bin"[[:space:]]+(shell|install|uninstall|emu|exec-out|logcat|push|wait-for-device)\b' "$skill_dir/helpers" || true)"
bad_docs="$(grep -rnE '(^|[^[:alnum:]_])(adb|ADB"?)[[:space:]]+(shell|install|uninstall|emu|exec-out|logcat|push)\b' "$skill_dir/SKILL.md" "$skill_dir/features" || true)"
assert_eq "skill folder: no -e/-d flags anywhere" "" "$bad_flags"
assert_eq "skill helpers: no bare adb target calls" "" "$bad_helpers"
assert_eq "skill docs: no bare adb target calls" "" "$bad_docs"
if ((failures > 0)); then printf '%d check(s) failed\n' "$failures"; exit 1; fi
printf 'all checks passed\n'
