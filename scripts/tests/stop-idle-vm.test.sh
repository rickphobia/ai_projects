#!/usr/bin/env bash
# Tests scripts/stop-idle-vm.sh and the shared emulator-vm.lock with fake claude, gcloud, tmux,
# ss and adb binaries and isolated HOME and AFTER_MERGE_STATE.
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
config="$HOME/.config/ai-projects/emulator-vm.env"
builders="$AFTER_MERGE_STATE/builders"
mkdir -p "$work/bin" "$work/no-claude" "$ANDROID_HOME/platforms"
for cmd in bash dirname pwd cat date flock grep jq kill mkdir mktemp rm sed sleep timeout tr; do
  if command -v "$cmd" >/dev/null 2>&1; then ln -sf "$(command -v "$cmd")" "$work/no-claude/$cmd"; fi
done

cat >"$work/bin/gcloud" <<'STUB'
#!/usr/bin/env bash
echo "gcloud $*" >>"$LOG"
if [[ $* == *"instances stop"* && ${FAKE_STOP_FAIL:-0} == 1 ]]; then
  echo "gcloud: stop failed" >&2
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
if [[ ${FAKE_CLAUDE_HANG:-0} == 1 ]]; then exec sleep 5; fi
if [[ ${FAKE_CLAUDE_FAIL:-0} == 1 ]]; then
  echo "claude: unavailable" >&2
  exit 1
fi
printf '%s\n' "${FAKE_CLAUDE_JSON-[]}"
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
  mkdir -p "$HOME"; : >"$LOG"; : >"$CLAUDE_LOG"; touch "$HOME/tunnel"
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
assert_eq "no config: no claude call" "" "$(cat "$CLAUDE_LOG")"
if [[ -e $AFTER_MERGE_STATE ]]; then fail "no config: state untouched" "created $AFTER_MERGE_STATE"; else ok "no config: state untouched"; fi

write_config

# 2. No sessions, no builders dir.
reset_case
run_stop
assert_eq "no sessions: exit 0" "0" "$st"
assert_has "no sessions: stops VM" "gcloud compute instances stop $args" "$(cat "$LOG")"
assert_has "no sessions: closes tunnel" "tmux kill-session -t =emu-tunnel" "$(cat "$LOG")"
if [[ -e $HOME/tunnel ]]; then fail "no sessions: tunnel removed" "still exists"; else ok "no sessions: tunnel removed"; fi

# 3. Unrelated projects' sessions, done/interactive RickNotes sessions, non-ticket names.
reset_case
mkdir -p "$builders"
FAKE_CLAUDE_JSON="$(cat <<'JSON'
[{"kind":"background","state":"working","name":"alpha-01"},
  {"kind":"background","state":"blocked","name":"beta-02"},
  {"kind":"background","state":"working","name":"ricknotes-helper"},
  {"kind":"background","state":"done","name":"ricknotes-60"},
  {"kind":"interactive","state":"working","name":"ricknotes-61"}]
JSON
)"
export FAKE_CLAUDE_JSON
run_stop
assert_eq "unrelated sessions: exit 0" "0" "$st"
assert_has "unrelated sessions: stops VM" "gcloud compute instances stop $args" "$(cat "$LOG")"
assert_has "unrelated sessions: closes tunnel" "tmux kill-session -t =emu-tunnel" "$(cat "$LOG")"

# 4. Working and blocked RickNotes ticket sessions keep VM running.
for state in working blocked; do
  reset_case
  export FAKE_CLAUDE_JSON="[{\"kind\":\"background\",\"state\":\"$state\",\"name\":\"ricknotes-60\"}]"
  run_stop
  assert_eq "ricknotes session ($state): exit 0" "0" "$st"
  assert_eq "ricknotes session ($state): no stop" "0" "$(grep -c 'instances stop' "$LOG" || true)"
  assert_eq "ricknotes session ($state): tunnel stays open" "1" "$([[ -f $HOME/tunnel ]] && echo 1 || echo 0)"
done
export FAKE_CLAUDE_JSON='[]'

# 5. Live awake builder (no .sleep file).
reset_case
mkdir -p "$builders"
printf '%s\n' "$$" >"$builders/one.pid"
run_stop
assert_eq "awake builder: exit 0" "0" "$st"
assert_eq "awake builder: no stop" "0" "$(grep -c 'instances stop' "$LOG" || true)"
assert_eq "awake builder: tunnel stays open" "1" "$([[ -f $HOME/tunnel ]] && echo 1 || echo 0)"

# 6. Mixed awake and sleeping builders.
reset_case
mkdir -p "$builders"
future=$(($(date +%s) + 3600))
printf '%s\n' "$$" >"$builders/sleeping.pid"
printf '%s\n' "$future" >"$builders/sleeping.sleep"
printf '%s\n' "$$" >"$builders/awake.pid"
run_stop
assert_eq "mixed builders: exit 0" "0" "$st"
assert_eq "mixed builders: no stop" "0" "$(grep -c 'instances stop' "$LOG" || true)"

# 7. Every builder sleeping (with valid future timestamps).
reset_case
mkdir -p "$builders"
printf '%s\n' "$$" >"$builders/one.pid"
printf '%s\n' "$future" >"$builders/one.sleep"
printf '%s\n' "$$" >"$builders/two.pid"
printf '%s\n' "$((future + 60))" >"$builders/two.sleep"
run_stop
assert_eq "all sleeping: exit 0" "0" "$st"
assert_has "all sleeping: stops VM" "gcloud compute instances stop $args" "$(cat "$LOG")"
assert_has "all sleeping: closes tunnel" "tmux kill-session -t =emu-tunnel" "$(cat "$LOG")"

# 8. Stale .pid (dead process) is treated as gone, even with malformed .sleep.
reset_case
mkdir -p "$builders"
sleep 0.1 & dead_pid=$!; wait "$dead_pid" || true
printf '%s\n' "$dead_pid" >"$builders/stale.pid"
printf 'not-a-number\n' >"$builders/stale.sleep"
printf '%s\n' "$future" >"$builders/orphan.sleep"
run_stop
assert_eq "stale pid and orphan sleep: exit 0" "0" "$st"
assert_has "stale pid and orphan sleep: stops VM" "gcloud compute instances stop $args" "$(cat "$LOG")"

# 9. Malformed/expired .sleep markers count as awake.
past=$(($(date +%s) - 10))
now=$(date +%s)
printf '%s\n' "$future" >"$work/target-sleep"
for bad in "empty|" "text|soon\n" "neg|-5\n" "float|123.5\n" "two-lines|$future\n$future\n" \
  "past|$past\n" "now|$now\n" "huge|99999999999999999999\n"; do
  label=${bad%%|*}; val=${bad#*|}
  reset_case; mkdir -p "$builders"
  printf '%s\n' "$$" >"$builders/b.pid"
  printf '%b' "$val" >"$builders/b.sleep"
  run_stop
  assert_eq "bad sleep ($label): no stop" "0" "$(grep -c 'instances stop' "$LOG" || true)"
done
reset_case; mkdir -p "$builders"
printf '%s\n' "$$" >"$builders/b.pid"
ln -s "$work/target-sleep" "$builders/b.sleep"
run_stop
assert_eq "bad sleep (symlink): no stop" "0" "$(grep -c 'instances stop' "$LOG" || true)"

# 10. Malformed .pid markers count as awake and warn.
for bad in "empty|" "text|abc\n" "zero|0\n" "two-lines|$$\n$$\n"; do
  label=${bad%%|*}; val=${bad#*|}
  reset_case; mkdir -p "$builders"
  printf '%b' "$val" >"$builders/b.pid"
  run_stop
  assert_eq "bad pid ($label): no stop" "0" "$(grep -c 'instances stop' "$LOG" || true)"
  assert_has "bad pid ($label): warns" "warning" "$out"
done
reset_case; mkdir -p "$builders"
ln -s "$work/missing-pid" "$builders/b.pid"
run_stop
assert_eq "bad pid (broken symlink): no stop" "0" "$(grep -c 'instances stop' "$LOG" || true)"

# 11. Failed or missing session inventory leaves VM running and exits non-zero.
for bad_json in 'not json' '{"kind":"background"}' '[] []' '[123]'; do
  reset_case; export FAKE_CLAUDE_JSON="$bad_json"
  run_stop
  assert_eq "bad inventory ($bad_json): exit 1" "1" "$st"
  assert_eq "bad inventory ($bad_json): no stop" "0" "$(grep -c 'instances stop' "$LOG" || true)"
  assert_has "bad inventory ($bad_json): explains why" "session inventory" "$out"
done
reset_case; export FAKE_CLAUDE_JSON='[]' FAKE_CLAUDE_FAIL=1
run_stop
assert_eq "claude failed: exit 1" "1" "$st"
assert_eq "claude failed: no stop" "0" "$(grep -c 'instances stop' "$LOG" || true)"
assert_has "claude failed: explains why" "claude agents" "$out"
unset FAKE_CLAUDE_FAIL

reset_case
st=0
out="$(PATH="$work/no-claude" bash "$script" 2>&1)" || st=$?
assert_eq "claude missing: exit 1" "1" "$st"
assert_eq "claude missing: no stop" "0" "$(grep -c 'instances stop' "$LOG" || true)"
assert_has "claude missing: explains why" "claude" "$out"

# 12. Failed gcloud stop exits non-zero.
reset_case
FAKE_STOP_FAIL=1 run_stop
assert_eq "gcloud stop failure: exit 1" "1" "$st"

# 13. Invalid config fails before calling claude or gcloud.
reset_case
echo 'EMULATOR_VM_INSTANCE=fixture' >"$config"
run_stop
assert_eq "invalid config: exit 1" "1" "$st"
assert_eq "invalid config: no claude" "" "$(cat "$CLAUDE_LOG")"
assert_eq "invalid config: no gcloud" "" "$(cat "$LOG")"

write_config

hold_lock() {
  mkdir -p "${lock%/*}"; rm -f "$work/locked" "$work/release"
  (flock -x 8; touch "$work/locked"; while [[ ! -f $work/release ]]; do sleep 0.05; done) 8>"$lock" &
  holder=$!
  while [[ ! -f $work/locked ]]; do kill -0 "$holder" 2>/dev/null || return 1; sleep 0.05; done
}

# 14. Shared flock: stop decides inside emulator-vm.lock after lock release.
reset_case; mkdir -p "$builders"
printf '%s\n' "$$" >"$builders/waking.pid"
printf '%s\n' "$future" >"$builders/waking.sleep"
lock="$AFTER_MERGE_STATE/emulator-vm.lock"
hold_lock
bash "$script" >"$work/race.out" 2>&1 &
stopper=$!; sleep 0.2
assert_eq "stop waits for emulator-vm.lock" "0" "$(grep -c 'instances stop' "$LOG" || true)"
rm "$builders/waking.sleep"; touch "$work/release"; wait "$holder" "$stopper"
assert_eq "stop re-checks wake state inside lock and skips stop" "0" "$(grep -c 'instances stop' "$LOG" || true)"

# 15. Shared flock: boot-emulator.sh also waits for emulator-vm.lock.
rm -f "$HOME/tunnel" "$HOME/connected"; : >"$LOG"
bash "$helpers/emulator-lock.sh" acquire >/dev/null # the chat's turn, which boot-emulator.sh asks for
hold_lock
bash "$helpers/boot-emulator.sh" >"$work/boot.out" 2>&1 &
booter=$!; sleep 0.2
assert_eq "boot-emulator waits for emulator-vm.lock" "0" "$(grep -c 'instances start' "$LOG" || true)"
touch "$work/release"; wait "$holder" "$booter"
assert_has "boot-emulator starts VM once lock is released" "gcloud compute instances start $args" "$(cat "$LOG")"

# 16. Bounded flock wait and claude inventory timeout fail closed without touching the VM.
reset_case; hold_lock
st=0; out="$(EMULATOR_VM_LOCK_WAIT=1 timeout 5 bash "$script" 2>&1)" || st=$?
assert_eq "stop lock timeout: exit 1" "1" "$st"
assert_has "stop lock timeout: mentions lock" "emulator-vm.lock" "$out"
assert_eq "stop lock timeout: no stop" "0" "$(grep -c 'instances stop' "$LOG" || true)"
rm -f "$HOME/tunnel" "$HOME/connected"; : >"$LOG"
bash "$helpers/emulator-lock.sh" acquire >/dev/null
st=0; out="$(EMULATOR_VM_LOCK_WAIT=1 timeout 5 bash "$helpers/boot-emulator.sh" 2>&1)" || st=$?
assert_eq "boot lock timeout: exit 1" "1" "$st"
assert_has "boot lock timeout: mentions lock" "emulator-vm.lock" "$out"
assert_eq "boot lock timeout: no start" "0" "$(grep -c 'instances start' "$LOG" || true)"
touch "$work/release"; wait "$holder"
reset_case
st=0; out="$(EMULATOR_VM_CLAUDE_TIMEOUT=1 FAKE_CLAUDE_HANG=1 timeout 5 bash "$script" 2>&1)" || st=$?
assert_eq "claude timeout: exit 1" "1" "$st"
assert_has "claude timeout: explains why" "session inventory" "$out"
assert_eq "claude timeout: no stop" "0" "$(grep -c 'instances stop' "$LOG" || true)"

if ((failures > 0)); then
  printf '%d check(s) failed\n' "$failures"
  exit 1
fi
echo "all checks passed"
