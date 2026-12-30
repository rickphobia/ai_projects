#!/usr/bin/env bash
# Tests scripts/stop-idle-vm.sh and the shared emulator-vm.lock with fake gcloud, tmux, ss and
# adb binaries and isolated HOME and AFTER_MERGE_STATE. The fake claude only records that it was
# called: the machine must switch itself off when no AI is there to ask.
# Run: scripts/tests/stop-idle-vm.test.sh
set -euo pipefail

repo="$(cd "$(dirname "$0")/../.." && pwd)"
script="$repo/scripts/stop-idle-vm.sh"
helpers="$repo/.agents/skills/verify-ricknotes/helpers"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

export HOME="$work/home" AFTER_MERGE_STATE="$work/state" PATH="$work/bin:$PATH"
export ANDROID_HOME="$work/sdk" RICKNOTES_BOOT_TIMEOUT=3 RICKNOTES_POST_BOOT_WAIT=0
export LOG="$work/log" CLAUDE_LOG="$work/claude.log"
unset EMU_LOCK_STATE EMULATOR_LOCK_NAME
config="$HOME/.config/ai-projects/emulator-vm.env"
turns="$AFTER_MERGE_STATE/emulator-lock"
idle="$turns/emulator.idle"
stopped="$turns/emulator.stopped"
mkdir -p "$work/bin" "$ANDROID_HOME/platforms"
cat >"$work/bin/gcloud" <<'STUB'
#!/usr/bin/env bash
echo "gcloud $*" >>"$LOG"
if [[ $* == *"instances stop"* && ${FAKE_STOP_FAIL:-0} == 1 ]]; then
  echo "gcloud: stop failed" >&2
  exit 1
fi
if [[ $* == *"instances start"* && ${FAKE_START_FAIL:-0} == 1 ]]; then
  echo "gcloud: start failed" >&2
  exit 1
fi
if [[ $* == *boot-emu.sh* ]]; then echo booted; fi
STUB
cat >"$work/bin/tmux" <<'STUB'
#!/usr/bin/env bash
echo "tmux $*" >>"$LOG"
case $1 in
  has-session) [[ $3 == =emu-tunnel && -f $HOME/tunnel ]] ;;
  new-session) touch "$HOME/tunnel" ;;
  kill-session) [[ $3 == =emu-tunnel ]] && rm -f "$HOME/tunnel" ;;
  *) exit 1 ;;
esac
STUB
cat >"$work/bin/claude" <<'STUB'
#!/usr/bin/env bash
echo "claude $*" >>"$CLAUDE_LOG"
exit 1
STUB
cat >"$work/bin/adb" <<'STUB'
#!/usr/bin/env bash
if [[ $* == "connect emu:5554,5555" ]]; then touch "$HOME/connected"; fi
case "$*" in
  devices)
    echo "List of devices attached"
    if [[ -f $HOME/tunnel && -f $HOME/connected ]]; then printf 'emulator-5554\tdevice\n'; fi ;;
esac
STUB
cat >"$work/bin/ss" <<'STUB'
#!/usr/bin/env bash
if [[ -f $HOME/tunnel ]]; then echo 'LISTEN 0 128 localhost:5555 *:* users:(("ssh",pid=1,fd=4))'; fi
STUB
chmod +x "$work/bin/"*

failures=0
ok() { printf 'ok   %s\n' "$1"; }
fail() { printf 'FAIL %s\n     %s\n' "$1" "$2"; failures=$((failures + 1)); }
assert_eq() { if [[ $3 == "$2" ]]; then ok "$1"; else fail "$1" "expected '$2', got '$3'"; fi; }
assert_has() { if [[ $3 == *"$2"* ]]; then ok "$1"; else fail "$1" "expected '$2' in: $3"; fi; }

reset_case() {
  rm -rf "$AFTER_MERGE_STATE" "$HOME/connected"
  mkdir -p "$HOME"; : >"$LOG"; touch "$HOME/tunnel"
}
write_config() {
  mkdir -p "${config%/*}"
  printf '%s\n' "EMULATOR_VM_INSTANCE=fixture" "EMULATOR_VM_ZONE='test-zone'" 'EMULATOR_VM_PROJECT="test-project"' >"$config"
}

run_stop() { st=0; out="$(bash "$script" 2>&1)" || st=$?; }

args='fixture --zone=test-zone --project=test-project -q'

# 1. No config: silent no-op, touches nothing.
reset_case
run_stop
assert_eq "no config: exit 0" "0" "$st"
assert_eq "no config: silent output" "" "$out"
assert_eq "no config: no gcloud or tmux call" "" "$(cat "$LOG")"
if [[ -e $AFTER_MERGE_STATE ]]; then fail "no config: state untouched" "created $AFTER_MERGE_STATE"; else ok "no config: state untouched"; fi

write_config

stops() { grep -c 'instances stop' "$LOG" || true; }
idle_since() { mkdir -p "$turns"; touch -d "$1" "$idle"; }

# 2. Nobody holds the tablet: a grace time first, then it stops.
reset_case
run_stop
assert_eq "first idle pass: exit 0" "0" "$st"
assert_eq "first idle pass: no stop" "0" "$(stops)"
assert_has "first idle pass: says since when" "ricknotes-tablet has been idle since" "$out"
idle_since '9 minutes ago'
run_stop
assert_eq "idle 9 minutes: no stop" "0" "$(stops)"
assert_eq "idle 9 minutes: tunnel stays open" "1" "$([[ -f $HOME/tunnel ]] && echo 1 || echo 0)"
idle_since '11 minutes ago'
run_stop
assert_eq "idle 11 minutes: exit 0" "0" "$st"
assert_has "idle 11 minutes: stops VM" "gcloud compute instances stop $args" "$(cat "$LOG")"
assert_has "idle 11 minutes: closes tunnel" "tmux kill-session -t =emu-tunnel" "$(cat "$LOG")"
if [[ -e $HOME/tunnel ]]; then fail "idle 11 minutes: tunnel removed" "still exists"; else ok "idle 11 minutes: tunnel removed"; fi

run_stop
assert_eq "already off: exit 0" "0" "$st"
assert_eq "already off: no second stop" "1" "$(stops)"
assert_eq "already off: reports only the stop time" "ricknotes-tablet has been off since $(date -r "$stopped" +%H:%M)." "$out"

# Even a turn entirely between passes removes the idle clock.
rm "$idle"
touch -d '20 minutes ago' "$stopped"
run_stop
assert_eq "unseen turn: grace starts again" "1" "$(stops)"
idle_since '11 minutes ago'
run_stop
assert_eq "unseen turn: stops after grace" "2" "$(stops)"

# Retry occasionally in case somebody started the machine by other means.
reset_case; idle_since '2 hours ago'
run_stop
touch -d '59 minutes ago' "$stopped"
run_stop
assert_eq "off 59 minutes: no second stop" "1" "$(stops)"
touch -d '61 minutes ago' "$stopped"
run_stop
assert_eq "off 61 minutes: stops again" "2" "$(stops)"
run_stop
assert_eq "hourly stop is remembered" "2" "$(stops)"
EMULATOR_VM_STOP_AGAIN=0 run_stop
assert_eq "zero retry interval: stops every pass" "3" "$(stops)"

# 3. A holder keeps it on, however old the clock, and the clock starts again after it.
reset_case; idle_since '1 day ago'
run_stop; : >"$LOG"
mkdir -p "$turns/emulator.lock"; echo builder >"$turns/emulator.lock/owner"
run_stop
assert_eq "held: exit 0" "0" "$st"
assert_eq "held: no stop" "0" "$(stops)"
assert_has "held: says who" "held by builder" "$out"
rm -r "$turns/emulator.lock"
run_stop
assert_eq "just released: no stop" "0" "$(stops)"

idle_since '11 minutes ago'
run_stop
assert_eq "after holder: stops again" "1" "$(stops)"

# 4. A chat in line keeps it on.
reset_case; idle_since '1 day ago'
run_stop; : >"$LOG"
mkdir -p "$turns/emulator.queue"; touch "$turns/emulator.queue/1.waiting"
run_stop
assert_eq "a chat waits: no stop" "0" "$(stops)"

rm "$turns/emulator.queue/1.waiting"
idle_since '11 minutes ago'
run_stop
assert_eq "after waiter: stops again" "1" "$(stops)"

# 5. Failed gcloud stop exits non-zero.
reset_case; idle_since '1 day ago'
FAKE_STOP_FAIL=1 run_stop
assert_eq "gcloud stop failure: exit 1" "1" "$st"

run_stop
assert_eq "failed stop: retries next pass" "2" "$(stops)"
assert_eq "retry succeeds" "0" "$st"
run_stop
assert_eq "successful retry is remembered" "2" "$(stops)"

# A missing parent makes touch fail even for root.
reset_case; idle_since '1 day ago'
ln -s "$work/missing/marker" "$stopped"
run_stop
assert_eq "cannot record stop: exit 1" "1" "$st"
assert_has "cannot record stop: names the marker" "emulator.stopped" "$out"
rm "$stopped"
run_stop
assert_eq "unrecorded stop: retries next pass" "2" "$(stops)"

# 6. Invalid config fails before calling gcloud.
reset_case; idle_since '1 day ago'
echo 'EMULATOR_VM_INSTANCE=fixture' >"$config"
run_stop
assert_eq "invalid config: exit 1" "1" "$st"
assert_eq "invalid config: no gcloud" "" "$(cat "$LOG")"

write_config

hold_lock() {
  mkdir -p "${lock%/*}"; rm -f "$work/locked" "$work/release"
  (flock -x 8; touch "$work/locked"; while [[ ! -f $work/release ]]; do sleep 0.05; done) 8>"$lock" &
  holder=$!
  while [[ ! -f $work/locked ]]; do kill -0 "$holder" 2>/dev/null || return 1; sleep 0.05; done
}

# 7. Shared flock: stop decides inside emulator-vm.lock after lock release.
reset_case; idle_since '1 day ago'
lock="$AFTER_MERGE_STATE/emulator-vm.lock"
hold_lock
bash "$script" >"$work/race.out" 2>&1 &
stopper=$!; sleep 0.2
assert_eq "stop waits for emulator-vm.lock" "0" "$(stops)"
bash "$helpers/emulator-lock.sh" acquire >/dev/null
touch "$work/release"; wait "$holder" "$stopper"
assert_eq "stop reads the tablet's lock inside emulator-vm.lock and skips stop" "0" "$(stops)"

# 8. Shared flock: boot-emulator.sh also waits for emulator-vm.lock.
rm -f "$HOME/tunnel" "$HOME/connected"; : >"$LOG"
bash "$helpers/emulator-lock.sh" acquire >/dev/null # the chat's turn, which boot-emulator.sh asks for
hold_lock
bash "$helpers/boot-emulator.sh" >"$work/boot.out" 2>&1 &
booter=$!; sleep 0.2
assert_eq "boot-emulator waits for emulator-vm.lock" "0" "$(grep -c 'instances start' "$LOG" || true)"
touch "$work/release"; wait "$holder" "$booter"
assert_has "boot-emulator starts VM once lock is released" "gcloud compute instances start $args" "$(cat "$LOG")"

# A closed chat can reclaim its lock and boot between passes without resetting the idle clock.
for outcome in success failure; do
  reset_case
  bash "$helpers/emulator-lock.sh" acquire >/dev/null
  echo "$(stat -c '%i-%.9W' "$turns/emulator.lock/owner") $(cat /proc/sys/kernel/random/boot_id) 4194305 1" \
    >"$turns/emulator.holder"
  idle_since '11 minutes ago'
  run_stop
  assert_eq "closed chat: stops once" "1" "$(stops)"
  : >"$LOG"
  out="$(bash "$helpers/emulator-lock.sh" acquire)"
  assert_has "returning chat keeps its lock" "already yours" "$out"
  assert_eq "stop is newer than the idle clock" "yes" "$([[ -f $idle && $stopped -nt $idle ]] && echo yes)"
  start_fail=0; expected=0
  if [[ $outcome == failure ]]; then start_fail=1; expected=3; fi
  st=0
  FAKE_START_FAIL=$start_fail bash "$helpers/boot-emulator.sh" >"$work/boot.out" 2>&1 || st=$?
  assert_has "kept lock: orders a start" "gcloud compute instances start $args" "$(cat "$LOG")"
  assert_eq "start $outcome: boot exit" "$expected" "$st"
  bash "$helpers/emulator-lock.sh" release >/dev/null
  run_stop
  assert_eq "start $outcome: next pass stops once" "1" "$(stops)"
done

# 9. A lock held past the wait is a VM being started: the pass is fine and stops nothing. Held for
# an hour of passes, it is trouble. Getting the lock once clears that clock.
reset_case; idle_since '1 day ago'; hold_lock
st=0; out="$(EMULATOR_VM_LOCK_WAIT=1 timeout 5 bash "$script" 2>&1)" || st=$?
assert_eq "stop lock timeout: exit 0" "0" "$st"
assert_has "stop lock timeout: mentions lock" "emulator-vm.lock" "$out"
touch -d '59 minutes ago' "$lock.busy"
st=0; EMULATOR_VM_LOCK_WAIT=1 timeout 5 bash "$script" >/dev/null 2>&1 || st=$?
assert_eq "lock busy for 59 minutes: exit 0" "0" "$st"
touch -d '61 minutes ago' "$lock.busy"
st=0; out="$(EMULATOR_VM_LOCK_WAIT=1 timeout 5 bash "$script" 2>&1)" || st=$?
assert_eq "lock busy for an hour: exit 1" "1" "$st"
assert_has "lock busy for an hour: says since when" "emulator-vm.lock has been held since" "$out"
assert_eq "stop lock timeout: no stop" "0" "$(grep -c 'instances stop' "$LOG" || true)"
rm -f "$HOME/tunnel" "$HOME/connected"; : >"$LOG"
bash "$helpers/emulator-lock.sh" acquire >/dev/null
st=0; out="$(EMULATOR_VM_LOCK_WAIT=1 timeout 5 bash "$helpers/boot-emulator.sh" 2>&1)" || st=$?
assert_eq "boot lock timeout: exit 1" "1" "$st"
assert_has "boot lock timeout: mentions lock" "emulator-vm.lock" "$out"
assert_eq "boot lock timeout: no start" "0" "$(grep -c 'instances start' "$LOG" || true)"
touch "$work/release"; wait "$holder"
run_stop
assert_eq "lock free again: exit 0" "0" "$st"
assert_eq "lock free again: the busy clock is cleared" "0" "$([[ -e $lock.busy ]] && echo 1 || echo 0)"
assert_eq "claude was never asked" "" "$(cat "$CLAUDE_LOG" 2>/dev/null)"

if ((failures > 0)); then
  printf '%d check(s) failed\n' "$failures"
  exit 1
fi
echo "all checks passed"
