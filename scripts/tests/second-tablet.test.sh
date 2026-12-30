#!/usr/bin/env bash
# Tests a second test tablet: whose turn is on which, that each chat reaches only its own, the start
# check, and the idle stop. gcloud, tmux, ss and adb are fakes; each adb server is a folder.
# Run: scripts/tests/second-tablet.test.sh
set -euo pipefail

repo="$(cd "$(dirname "$0")/../.." && pwd)"
helpers="$repo/.agents/skills/verify-ricknotes/helpers"
lock="$helpers/emulator-lock.sh"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

export HOME="$work/home" AFTER_MERGE_STATE="$work/state" LOG="$work/log" TMPDIR="$work"
export PATH="$work/bin:$PATH" ANDROID_HOME="$work/sdk" EMU_LOCK_STATE="$work/turns" EMU_LOCK_POLL=0.1
export RICKNOTES_BOOT_TIMEOUT=3
unset EMULATOR_LOCK_NAME ANDROID_ADB_SERVER_PORT ADB_LOCAL_TRANSPORT_MAX_PORT ANDROID_SERIAL
config="$HOME/.config/ai-projects"
mkdir -p "$work/bin" "$config" "$ANDROID_HOME"

cat >"$work/bin/gcloud" <<'STUB'
#!/usr/bin/env bash
echo "gcloud[${CLOUDSDK_CONFIG:-}] $*" >>"$LOG"
if [[ -n ${FAKE_GCLOUD_FAIL:-} && $* == $FAKE_GCLOUD_FAIL ]]; then echo "gcloud: failed" >&2; exit 1; fi
STUB
cat >"$work/bin/tmux" <<'STUB'
#!/usr/bin/env bash
case $1 in
  has-session) [[ -f $HOME/tunnel${3#=} ]] ;;
  new-session) echo "tmux ${*:4}" >>"$LOG"; echo "$*" >"$HOME/tunnel$4" ;;
  kill-session) echo "tmux $*" >>"$LOG"; rm "$HOME/tunnel${3#=}" ;;
esac
STUB
cat >"$work/bin/ss" <<'STUB'
#!/usr/bin/env bash
filter=$*
if grep -qs -- "-L ${filter##*:}:localhost:5555" "$HOME"/tunnel*; then echo 'LISTEN 0 128 *:* users:(("ssh",pid=1,fd=4))'; fi
STUB
cat >"$work/bin/adb" <<'STUB'
#!/usr/bin/env bash
server=${ANDROID_ADB_SERVER_PORT:-5037}
mkdir -p "$HOME/adb-$server"
case "$*" in
  devices)
    echo "List of devices attached"
    for device in "$HOME/adb-$server"/*; do
      if [[ -e $device ]]; then printf '%s\tdevice\n' "${device##*/}"; fi
    done
    exit ;;
  start-server) exit ;;
  'connect emu:'*) port=${2#emu:}; touch "$HOME/adb-$server/emulator-${port%,*}" ;;
  *"cat /sdcard/ui.xml") echo '<h><node text="Go" content-desc="" bounds="[0,0][10,10]"/></h>' ;;
  *"screencap -p") printf '\x89PNG\r\n\x1a\n' ;;
esac
echo "adb@$server scan=${ADB_LOCAL_TRANSPORT_MAX_PORT:-on} $*" >>"$LOG"
STUB
chmod +x "$work/bin/"*
touch "$work/app.apk"
failures=0
ok() { printf 'ok   %s\n' "$1"; }
fail() { printf 'FAIL %s\n     %s\n' "$1" "$2"; failures=$((failures + 1)); }
assert_eq() { if [[ $3 == "$2" ]]; then ok "$1"; else fail "$1" "expected '$2', got '$3'"; fi; }
assert_has() { if [[ $3 == *"$2"* ]]; then ok "$1"; else fail "$1" "expected '$2' in: $3"; fi; }
assert_lacks() { if [[ $3 != *"$2"* ]]; then ok "$1"; else fail "$1" "unexpected '$2' in: $3"; fi; }
run() { st=0; out="$("$@" 2>&1)" || st=$?; }
as() { local name=$1; shift; run env EMULATOR_LOCK_NAME="$name" "$@"; }
log() { cat "$LOG"; }
take() { as "$1" bash "$lock" acquire "$1" 0; }

one_tablet() {
  rm -rf "$EMU_LOCK_STATE" "$AFTER_MERGE_STATE" "$HOME"/adb-* "$HOME"/tunnel* "$config" "$work/no-credit"
  mkdir -p "$config"
  printf 'EMULATOR_VM_INSTANCE=first\nEMULATOR_VM_ZONE=zone-1\nEMULATOR_VM_PROJECT=project-1\n' >"$config/emulator-vm.env"
  : >"$LOG"
}
two_tablets() {
  one_tablet
  cat >"$config/emulator-vm-2.env" <<CONFIG
# A second tablet on another account.
EMULATOR_VM_INSTANCE=second
EMULATOR_VM_ZONE=zone-2
EMULATOR_VM_PROJECT=project-2
EMULATOR_VM_GCLOUD_CONFIG="$HOME/other-login"
EMULATOR_VM_START_CHECK='if [[ -e $work/no-credit ]]; then echo "checked"; echo "RM40 left"; exit 1; fi'
CONFIG
}
both_booted() {
  two_tablets
  take one
  take two
  as one bash "$helpers/boot-emulator.sh"
  assert_eq "boot: tablet 1" "0:VM emulator-5654 is ready." "$st:${out##*$'\n'}"
  as two bash "$helpers/boot-emulator.sh"
  assert_eq "boot: tablet 2" "0:VM emulator-5664 is ready." "$st:${out##*$'\n'}"
}

# --- turns ---
two_tablets
take one
assert_has "the first chat gets tablet 1" "acquired by one: ricknotes-tablet (waited " "$out"
take two
assert_has "the second chat gets tablet 2 at once" "acquired by two: ricknotes-tablet-2 (waited " "$out"
take three
assert_eq "the third chat waits" "1" "$st"
as two bash "$lock" release
take three
assert_has "the third chat gets the one released" "acquired by three: ricknotes-tablet-2" "$out"

# --- each chat reaches only its own tablet ---
both_booted
calls="$(log)"
assert_has "tablet 1 starts its own machine" "gcloud[] compute instances start first --zone=zone-1 --project=project-1" "$calls"
assert_has "tablet 2 starts its own machine, on its own login" \
  "gcloud[$HOME/other-login] compute instances start second --zone=zone-2 --project=project-2" "$calls"
assert_has "tablet 2's tunnel has its own session and ports" "-L 5664:localhost:5554 -L 5665:localhost:5555" \
  "$(cat "$HOME/tunnelemu-tunnel-2")"
assert_has "tablet 2's tunnel keeps the login" "env CLOUDSDK_CONFIG=$HOME/other-login" "$(cat "$HOME/tunnelemu-tunnel-2")"
assert_lacks "no adb server looks for emulators by itself" "scan=on" "$calls"
assert_lacks "nothing uses adb's usual server" "adb@5037" "$calls"

drive_all() { # NAME
  as "$1" bash "$helpers/install-and-start.sh" "$work/app.apk"; codes=$st
  as "$1" bash "$helpers/tap-text.sh" Go; codes+=$st
  as "$1" bash "$helpers/push-test-pdf.sh"; codes+=$st
  as "$1" bash "$helpers/dump-ui.sh"; codes+=$st
  as "$1" bash "$helpers/screenshot.sh" "$work/s.png"; codes+=$st
  as "$1" bash "$helpers/logcat.sh" "$work/l.txt"; codes+=$st
}
: >"$LOG"
drive_all two
assert_eq "every helper works on tablet 2" "000000" "$codes"
assert_eq "every helper of tablet 2's chat reaches only tablet 2" "adb@5142 scan=5553 -s emulator-5664" \
  "$(cut -d' ' -f1-4 "$LOG" | sort -u)"
: >"$LOG"
drive_all one
assert_eq "every helper of tablet 1's chat reaches only tablet 1" "000000 adb@5141 scan=5553 -s emulator-5654" \
  "$codes $(cut -d' ' -f1-4 "$LOG" | sort -u)"
as two bash "$helpers/emulator-serial.sh"
assert_eq "emulator-serial prints the held tablet's" "emulator-5664" "$out"

# A builder's own script.
# shellcheck disable=SC2016 # expanded inside run
script='adb devices | tail -n +2; echo "$ANDROID_SERIAL"; adb shell input tap 1 1'
: >"$LOG"
as two bash "$lock" run bash -c "$script"
assert_eq "run: plain adb sees only the held tablet" $'emulator-5664\tdevice\nemulator-5664' "$out"
assert_eq "run: and drives it" "adb@5142 scan=5553 shell input tap 1 1" "$(log)"
as two bash "$lock" run bash -c 'exit 7'
assert_eq "run: passes the exit code on" "7" "$st"
run adb devices
assert_eq "plain adb outside run finds no tablet" "List of devices attached" "$out"
as two bash "$lock" run bash "$helpers/doctor.sh"
assert_has "doctor inside run looks at this machine" "no emulator currently running" "$out"

: >"$LOG"
for helper in "emulator-lock.sh run adb shell" boot-emulator.sh "tap-text.sh Go" shutdown.sh \
  "screenshot.sh $work/s.png" dump-ui.sh "logcat.sh $work/l.txt" emulator-serial.sh; do
  read -ra call <<<"$helper"
  as nobody bash "$helpers/${call[0]}" "${call[@]:1}"
  assert_has "${call[0]} without a turn: refused" "1 error: nobody has no turn" "$((st > 0)) $out"
done
assert_eq "without a turn nothing is touched" "" "$(log)"

as two bash "$helpers/shutdown.sh"
assert_eq "shutdown closes only its own tunnel" "tunnelemu-tunnel-1" "$(cd "$HOME" && echo tunnel*)"

# Tablet 1's tunnel from before there was a second one: only one adb server can hold an emulator.
two_tablets
echo "-L 5555:localhost:5555" >"$HOME/tunnelemu-tunnel"
take one
take two
as two bash "$helpers/boot-emulator.sh"
assert_eq "tablet 2's boot leaves tablet 1's old tunnel" "tunnelemu-tunnel tunnelemu-tunnel-2" "$(cd "$HOME" && echo tunnel*)"
as one bash "$helpers/boot-emulator.sh"
assert_eq "tablet 1's boot closes it" "tunnelemu-tunnel-1 tunnelemu-tunnel-2" "$(cd "$HOME" && echo tunnel*)"

# --- the start check ---
two_tablets
take one
touch "$work/no-credit"
take two
assert_eq "start check fails: tablet 2 isn't handed out" "1" "$st"
assert_has "start check fails: the waiting chat hears why" "ricknotes-tablet-2: free, but out of use: its start check says no (RM40 left)" "$out"
run bash "$lock" who
assert_has "start check fails: who says why" "out of use: its start check says no (RM40 left)" "$out"
as one bash "$lock" release
take two
assert_has "start check fails: the line goes on with tablet 1" "acquired by two: ricknotes-tablet (" "$out"
rm "$work/no-credit"
take one
assert_has "start check passes again: tablet 2 is handed out" "acquired by one: ricknotes-tablet-2" "$out"
# The money runs out between the turn and the boot.
touch "$work/no-credit"
as one bash "$helpers/boot-emulator.sh"
assert_eq "start check fails at boot: refused" "3" "$st"
assert_has "start check fails at boot: says why" "RM40 left" "$out"
assert_lacks "start check fails at boot: machine not started" "instances start" "$(log)"
rm "$work/no-credit"
take three
assert_eq "refused at boot: not handed to the next one either" "1" "$st"

# --- a machine that won't start ---
two_tablets
take one
take two
as two env FAKE_GCLOUD_FAIL='*instances start*' bash "$helpers/boot-emulator.sh"
assert_eq "machine won't start: boot fails" "3" "$st"
assert_has "machine won't start: the turn is given back" "released by two: ricknotes-tablet-2" "$out"
take two
assert_has "machine won't start: who and the line say so" "ricknotes-tablet-2: free, but out of use: its machine did not start" "$out"
as one bash "$lock" release
take two
assert_has "machine won't start: the same chat gets tablet 1" "acquired by two: ricknotes-tablet (" "$out"
touch -d '20 minutes ago' "$EMU_LOCK_STATE/ricknotes-tablet-2/emulator.refused"
take one
assert_has "machine won't start: tried again later" "acquired by one: ricknotes-tablet-2" "$out"
two_tablets
echo 'EMULATOR_VM_INSTANCE=second' >"$config/emulator-vm-2.env"
take one
take two
assert_has "broken settings for tablet 2: out of use, not in the way" "out of use: Missing emulator VM" "$out"

# --- the timer's idle stop ---
stop="$repo/scripts/stop-idle-vm.sh"
idle="$EMU_LOCK_STATE/ricknotes-tablet-2/emulator.idle"
both_booted
: >"$LOG"
run bash "$stop"
assert_eq "both held: neither stops" "0:" "$st:$(log)"
as two bash "$lock" release
run bash "$stop"
assert_eq "just released: tablet 2 has a grace time" "0:" "$st:$(log)"
assert_has "just released: says since when" "ricknotes-tablet-2 has been idle since" "$out"
touch -d '9 minutes ago' "$idle"
run bash "$stop"
assert_eq "idle 9 minutes: still on" "" "$(log)"
touch -d '11 minutes ago' "$idle"
run bash "$stop"
assert_eq "idle 11 minutes: tablet 2 stops though tablet 1 is held" \
  "gcloud[$HOME/other-login] compute instances stop second --zone=zone-2 --project=project-2 -q
tmux kill-session -t =emu-tunnel-2" "$(log)"
assert_eq "tablet 1's tunnel stays" "tunnelemu-tunnel-1" "$(cd "$HOME" && echo tunnel*)"
: >"$LOG"
take two
as two bash "$lock" release
run bash "$stop"
assert_eq "a turn between two passes starts the grace time again" "" "$(log)"
# Someone waits: the lock gives them the tablet at their next look.
touch -d '11 minutes ago' "$idle"
touch "$EMU_LOCK_STATE/emulator.queue/$(date +%s%N).three"
run bash "$stop"
assert_has "a chat waits: tablet 2 stays on" "a chat waits for ricknotes-tablet-2" "$out$(log)"
touch "$work/no-credit"
run bash "$stop"
touch -d '11 minutes ago' "$idle"
run bash "$stop"
assert_has "a chat waits but there is no credit: stops" "instances stop second" "$(log)"
rm "$work/no-credit"
# One tablet's trouble doesn't keep the other on.
rm -f "$EMU_LOCK_STATE"/emulator.queue/* "${idle%/*}/emulator.stopped"
touch -d '11 minutes ago' "$idle"
: >"$LOG"
as one bash "$lock" release
touch -d '11 minutes ago' "$EMU_LOCK_STATE/emulator.idle"
run env FAKE_GCLOUD_FAIL='*instances stop first*' bash "$stop"
assert_has "tablet 1 fails to stop: tablet 2 still does" "1 gcloud[$HOME/other-login] compute instances stop second" \
  "$st $(grep 'stop second' "$LOG")"
: >"$LOG"; run bash "$stop"
assert_eq "tablet 2 stays off while tablet 1 retries" "0:first" \
  "$st:$(awk '/instances stop/ {print $5}' "$LOG")"
rm -f "${idle%/*}/emulator.stopped"
run env FAKE_GCLOUD_FAIL='*instances stop second*' bash "$stop"
assert_eq "a failed stop fails the pass" "1" "$st"
# A holder whose chat has closed doesn't count.
both_booted
echo "$(stat -c '%i-%.9W' "$EMU_LOCK_STATE/ricknotes-tablet-2/emulator.lock/owner") $(cat /proc/sys/kernel/random/boot_id) 4194305 1" \
  >"$EMU_LOCK_STATE/ricknotes-tablet-2/emulator.holder"
touch -d '11 minutes ago' "$idle"
: >"$LOG"
run bash "$stop"
assert_has "closed holder: tablet 2 stops" "instances stop second" "$(log)"

# --- one tablet only: as before ---
one_tablet
take one
as one bash "$helpers/boot-emulator.sh"
assert_eq "one tablet: usual serial" "0:VM emulator-5554 is ready." "$st:${out##*$'\n'}"
assert_has "one tablet: usual tunnel and ports" "-L 5554:localhost:5554 -L 5555:localhost:5555" "$(cat "$HOME/tunnelemu-tunnel")"
as one bash "$helpers/tap-text.sh" Go
assert_has "one tablet: adb's usual server" "adb@5037 scan=on -s emulator-5554 shell input tap 5 5" "$(log)"
run bash "$helpers/screenshot.sh" "$work/s.png"
assert_eq "one tablet: a screenshot needs no turn" "0" "$st"
as one env FAKE_GCLOUD_FAIL='*instances start*' bash "$helpers/boot-emulator.sh"
run bash "$lock" who
assert_has "one tablet: a failed start keeps the turn" "ricknotes-tablet: one, since" "$out"

if ((failures > 0)); then
  printf '%d check(s) failed\n' "$failures"
  exit 1
fi
echo "all checks passed"
