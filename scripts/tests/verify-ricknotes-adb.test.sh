#!/usr/bin/env bash
# The `bash -c '...' _ ARGS` calls below pass their arguments as $1.. on purpose, so single quotes are right.
# shellcheck disable=SC2016
# Tests allow-list adb devices parsing, exit codes (0/1/2/3), and caller handling for verify-ricknotes.
# Run: bash scripts/tests/verify-ricknotes-adb.test.sh
set -euo pipefail

repo="$(CDPATH='' cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd -P)"
helpers_dir="$repo/.agents/skills/verify-ricknotes/helpers"
work="$(mktemp -d)"
export HOME="$work/home"
trap 'rm -rf -- "$work"' EXIT
failures=0

ok() { printf 'ok   %s\n' "$1"; }
fail() { printf 'FAIL %s\n     %s\n' "$1" "$2"; failures=$((failures + 1)); }
assert_eq() { if [[ $3 == "$2" ]]; then ok "$1"; else fail "$1" "expected '$2', got '$3'"; fi; }
assert_ne() { if [[ $3 != "$2" ]]; then ok "$1"; else fail "$1" "expected not '$2', got '$3'"; fi; }
assert_has() { if [[ $3 == *"$2"* ]]; then ok "$1"; else fail "$1" "expected '$2' in: $3"; fi; }
run_cap() { st=0; out="$("$@" 2>&1)" || st=$?; }

fake_repo="$work/fake repo"
fake_helpers="$fake_repo/.agents/skills/verify-ricknotes/helpers"
fake_project="$fake_repo/projects/ricknotes"
mkdir -p "$fake_helpers" "$fake_project" "$fake_repo/scripts"
cp "$repo/scripts/emulator-vm.sh" "$fake_repo/scripts/"
cp "$helpers_dir/build-debug.sh" "$helpers_dir/emulator-serial.sh" "$fake_helpers/"
chmod +x "$fake_helpers"/*.sh

cat >"$fake_project/gradlew" <<'STUB'
#!/usr/bin/env bash
set -euo pipefail
printf 'args=%s\n' "$*" >>"${GRADLE_LOG:?}"
if [[ ${1:-} == "assembleDebug" ]]; then
  mkdir -p app/build/outputs/apk/debug
  printf 'fake-apk' >app/build/outputs/apk/debug/app-debug.apk
fi
STUB
chmod +x "$fake_project/gradlew"

sdk="$work/sdk"
mkdir -p "$sdk/platforms" "$sdk/platform-tools" "$sdk/emulator"
cat >"$sdk/platform-tools/adb" <<'STUB'
#!/usr/bin/env bash
set -euo pipefail
[[ -n ${ADB_LOG:-} ]] && printf '%s\n' "$*" >>"$ADB_LOG"
if [[ ${1:-} == "devices" ]]; then
  if [[ -n ${FAKE_ADB_SEQ:-} && -f $FAKE_ADB_SEQ ]]; then
    line="$(head -n 1 "$FAKE_ADB_SEQ")"
    tail -n +2 "$FAKE_ADB_SEQ" >"$FAKE_ADB_SEQ.tmp"
    mv "$FAKE_ADB_SEQ.tmp" "$FAKE_ADB_SEQ"
    printf '%b' "$line"
    exit 0
  fi
  [[ ${FAKE_ADB_FAIL:-0} == "1" ]] && { echo "adb: server failed" >&2; exit 1; }
  printf '%b' "${FAKE_ADB_DEVICES-List of devices attached\n\n}"
  exit 0
fi
if [[ ${1:-} == "-s" ]]; then shift 2; fi
case "${1:-}" in
  emu) echo "OK: killing emulator, bye bye" ;;
esac
STUB
chmod +x "$sdk/platform-tools/adb"

cat >"$sdk/emulator/emulator" <<'STUB'
#!/usr/bin/env bash
set -euo pipefail
if [[ ${1:-} == "-list-avds" ]]; then printf 'ricknotes-tablet\n'; exit 0; fi
[[ -n ${EMU_LOG:-} ]] && printf '%s\n' "$*" >>"$EMU_LOG"
STUB
chmod +x "$sdk/emulator/emulator"

stub_bin="$work/bin"
mkdir -p "$stub_bin"
printf '#!/usr/bin/env bash\nexit 0\n' >"$stub_bin/java"
chmod +x "$stub_bin/java"
no_adb_sdk="$work/no-adb-sdk"
empty_path="$work/empty-path"
mkdir -p "$no_adb_sdk/platforms" "$empty_path"
for cmd in bash dirname readlink pwd grep mkdir rm printf tr mktemp head tail mv; do
  command -v "$cmd" >/dev/null 2>&1 && ln -sf "$(command -v "$cmd")" "$empty_path/$cmd"
done

emu_serial="$helpers_dir/emulator-serial.sh"
bd="$fake_helpers/build-debug.sh"
glog="$work/gradle.log"
adb_log="$work/adb.log"
emu_log="$work/emu.log"
apk="$work/app-debug.apk"
printf 'apk' >"$apk"

run_emu() {
  run_cap env ANDROID_HOME="$sdk" PATH="$stub_bin:$PATH" ADB_LOG="$adb_log" \
    RICKNOTES_SHUTDOWN_TIMEOUT=0 RICKNOTES_BOOT_TIMEOUT=0 RICKNOTES_POST_BOOT_WAIT=0 "$@"
}

# --- 1. Exit 0: single ready emulator (with exact daemon notices and non-emulator peer) ---
daemon_ok='* daemon not running; starting now at tcp:5037\n* daemon started successfully\nList of devices attached\nemulator-5554\tdevice\n192.0.2.5:5555\tdevice\n'
run_emu FAKE_ADB_DEVICES="$daemon_ok" bash "$emu_serial"
assert_eq "daemon notices + one emulator: exit 0" "0" "$st"
assert_eq "daemon notices + one emulator: prints serial" "emulator-5554" "$out"

# A tablet's own adb server names its own port when it has to start first.
run_emu ANDROID_ADB_SERVER_PORT=5142 FAKE_ADB_DEVICES="${daemon_ok/5037/5142}" bash "$emu_serial"
assert_eq "daemon notice on ANDROID_ADB_SERVER_PORT: exit 0" "0" "$st"
assert_eq "daemon notice on ANDROID_ADB_SERVER_PORT: prints serial" "emulator-5554" "$out"
run_emu ANDROID_ADB_SERVER_PORT=5142 FAKE_ADB_DEVICES="$daemon_ok" bash "$emu_serial"
assert_eq "daemon notice on another port than asked for: exit 3" "3" "$st"

ln -s "$emu_serial" "$work/link-emulator-serial.sh"
ln -s "$helpers_dir" "$work/helpers-link"
run_cap bash -c 'cd "$1" && ANDROID_HOME="$2" FAKE_ADB_DEVICES="$3" CDPATH="$1" GIT_DIR="$1/no-git" GIT_WORK_TREE="$1/no-tree" bash "$4"' \
  _ "$work" "$sdk" "$daemon_ok" "$work/link-emulator-serial.sh"
assert_eq "symlink + odd env: exit 0" "0" "$st"
assert_eq "symlink + odd env: prints serial" "emulator-5554" "$out"

run_cap bash -c 'cd "$1" && ANDROID_HOME="$2" FAKE_ADB_DEVICES="$3" bash "helpers-link/../helpers/emulator-serial.sh"' \
  _ "$work" "$sdk" 'List of devices attached\nemulator-5554\tdevice\n'
assert_eq "dotdot after symlink: resolves and exits 0" "0" "$st"
assert_eq "dotdot after symlink: prints serial" "emulator-5554" "$out"

broken_adb_sdk="$work/broken-adb-sdk"
mkdir -p "$broken_adb_sdk/platform-tools"
printf 'not-executable\n' >"$broken_adb_sdk/platform-tools/adb"
for odd_sdk in "non-existent|$work/no-such-sdk" "tilde|~/Android/Sdk" "non-exec adb|$broken_adb_sdk"; do
  run_cap env PATH="$empty_path" ANDROID_HOME="${odd_sdk#*|}" bash "$emu_serial"
  assert_eq "exit 3: odd ANDROID_HOME (${odd_sdk%%|*})" "3" "$st"
done

# --- 2. Exit 1: output understood, no emulator running ---
header_only='List of devices attached\n'
: >"$glog"
run_emu FAKE_ADB_DEVICES="$header_only" bash "$emu_serial"
assert_eq "header only: emulator-serial exits 1" "1" "$st"
run_emu FAKE_ADB_DEVICES="$header_only" GRADLE_LOG="$glog" bash "$bd"
assert_eq "header only: build-debug runs and exits 0" "0" "$st"
assert_has "header only: build-debug invoked assembleDebug" "args=assembleDebug" "$(cat "$glog")"
run_emu FAKE_ADB_DEVICES="$header_only" bash "$helpers_dir/shutdown.sh"
assert_eq "header only: shutdown exits 0" "0" "$st"
run_emu FAKE_ADB_DEVICES="$header_only" bash "$helpers_dir/doctor.sh"
assert_eq "header only: doctor exits 0" "0" "$st"

for no_emu_case in \
  "wireless device only|List of devices attached\n192.0.2.5:5555\tdevice\n" \
  "wireless offline only|List of devices attached\n192.0.2.5:5555\toffline\n" \
  "non-numeric emulator serial|List of devices attached\nemulator-abc\tdevice\n"; do
  label="${no_emu_case%%|*}"; payload="${no_emu_case#*|}"
  run_emu FAKE_ADB_DEVICES="$payload" bash "$emu_serial"
  assert_eq "exit 1 ($label)" "1" "$st"
done

# --- 3. Exit 2: >1 emulator or emulator not in state device ---
for bad_state in offline unauthorized authorizing connecting recovery sideload bootloader; do
  run_emu FAKE_ADB_DEVICES="List of devices attached\\nemulator-5554\\t${bad_state}\\n" bash "$emu_serial"
  assert_eq "exit 2: emulator in state $bad_state" "2" "$st"
done
for multi_case in \
  "two ready emulators|List of devices attached\nemulator-5554\tdevice\nemulator-5556\tdevice\n" \
  "ready + offline emulator|List of devices attached\nemulator-5554\tdevice\nemulator-5556\toffline\n"; do
  label="${multi_case%%|*}"; payload="${multi_case#*|}"
  run_emu FAKE_ADB_DEVICES="$payload" bash "$emu_serial"
  assert_eq "exit 2 ($label)" "2" "$st"
done

# --- 4. Exit 3: unknown or failed adb output (allow-list rejects) ---
for unknown_case in \
  "protocol fault|List of devices attached\nerror: protocol fault\n|error: protocol fault" \
  "three fields tab|List of devices attached\nemulator-5554\tdevice\textra\n|extra" \
  "three fields space|List of devices attached\nemulator-5554\tdevice extra\n|device extra" \
  "unknown state|List of devices attached\nemulator-5554\thost\n|host" \
  "no permissions state|List of devices attached\nemulator-5554\tno permissions\n|no permissions" \
  "no permissions detail|List of devices attached\nemulator-5554\tno permissions (udev)\n|no permissions" \
  "empty output||empty" \
  "whitespace only|   \n|unexpected" \
  "leading blank before header|\nList of devices attached\n|before header" \
  "space inside serial|List of devices attached\nemu 5554\tdevice\n|emu 5554" \
  "space instead of tab|List of devices attached\n192.0.2.5:5555 device\n|192.0.2.5:5555 device" \
  "trailing space after state|List of devices attached\nemulator-5554\tdevice \n|emulator-5554" \
  "non-matching daemon notice|* daemon failed to start\nList of devices attached\n|daemon failed" \
  "wrong daemon port|* daemon not running; starting now at tcp:5038\nList of devices attached\n|5038" \
  "daemon notice after header|List of devices attached\n* daemon started successfully\n|daemon started" \
  "daemon notice without header|* daemon started successfully\n|missing" \
  "duplicate header|List of devices attached\nList of devices attached\n|List of devices attached"; do
  label="${unknown_case%%|*}"; rest="${unknown_case#*|}"; payload="${rest%%|*}"; expect="${rest#*|}"
  run_emu FAKE_ADB_DEVICES="$payload" bash "$emu_serial"
  assert_eq "exit 3 ($label)" "3" "$st"
  assert_has "exit 3 ($label) names offending detail" "$expect" "$out"
done

run_emu FAKE_ADB_FAIL=1 bash "$emu_serial"
assert_eq "exit 3: adb non-zero exit" "3" "$st"
run_cap env PATH="$empty_path" ANDROID_HOME="$no_adb_sdk" bash "$emu_serial"
assert_eq "exit 3: missing adb" "3" "$st"
run_emu bash "$emu_serial" --extra
assert_eq "exit 3: extra args" "3" "$st"

# --- 5. Every caller treats exit 3 (protocol fault with adb exit 0) as unknown ---
proto_fault='List of devices attached\nerror: protocol fault\n'
: >"$glog"; : >"$adb_log"; : >"$emu_log"
run_emu FAKE_ADB_DEVICES="$proto_fault" GRADLE_LOG="$glog" bash "$bd"
assert_ne "protocol fault: build-debug refuses" "0" "$st"
assert_eq "protocol fault: build-debug never runs gradlew" "0" "$(wc -l <"$glog" | tr -d '[:space:]')"

run_emu FAKE_ADB_DEVICES="$proto_fault" bash "$helpers_dir/shutdown.sh"
assert_ne "protocol fault: shutdown exits non-zero" "0" "$st"
assert_has "protocol fault: shutdown says cannot tell" "cannot tell" "$out"

seq_file="$work/seq.txt"
printf '%s\n%s\n' 'List of devices attached\nemulator-5554\tdevice\n' "$proto_fault" >"$seq_file"
run_emu FAKE_ADB_SEQ="$seq_file" bash "$helpers_dir/shutdown.sh"
assert_ne "protocol fault during shutdown wait: exits non-zero" "0" "$st"
assert_has "protocol fault during shutdown wait: says cannot tell" "cannot tell" "$out"

run_emu FAKE_ADB_DEVICES="$proto_fault" bash "$helpers_dir/doctor.sh"
assert_ne "protocol fault: doctor fails" "0" "$st"

run_emu FAKE_ADB_DEVICES="$proto_fault" EMU_LOG="$emu_log" bash "$helpers_dir/boot-emulator.sh"
assert_ne "protocol fault: boot-emulator refuses" "0" "$st"
assert_eq "protocol fault: boot-emulator never launches emulator" "0" "$(wc -l <"$emu_log" | tr -d '[:space:]')"

: >"$adb_log"
run_emu FAKE_ADB_DEVICES="$proto_fault" bash "$helpers_dir/install-and-start.sh" --fresh "$apk"
assert_ne "protocol fault: install-and-start refuses" "0" "$st"
run_emu FAKE_ADB_DEVICES="$proto_fault" bash "$helpers_dir/screenshot.sh" "$work/shot.png"
assert_ne "protocol fault: screenshot refuses" "0" "$st"
run_emu FAKE_ADB_DEVICES="$proto_fault" bash "$helpers_dir/push-test-pdf.sh"
assert_ne "protocol fault: push-test-pdf refuses" "0" "$st"
run_emu FAKE_ADB_DEVICES="$proto_fault" bash "$helpers_dir/dump-ui.sh"
assert_ne "protocol fault: dump-ui refuses" "0" "$st"
run_emu FAKE_ADB_DEVICES="$proto_fault" bash "$helpers_dir/tap-text.sh" "Pick folder"
assert_ne "protocol fault: tap-text refuses" "0" "$st"
run_emu FAKE_ADB_DEVICES="$proto_fault" bash "$helpers_dir/logcat.sh" "$work/log.txt"
assert_ne "protocol fault: logcat refuses" "0" "$st"
assert_eq "protocol fault: no target adb commands ran" "" "$(awk '$0 != "devices" {print}' "$adb_log")"

if ((failures > 0)); then printf '%d check(s) failed\n' "$failures"; exit 1; fi
printf 'all checks passed\n'
