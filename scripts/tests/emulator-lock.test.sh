#!/usr/bin/env bash
# Tests whose turn it is on the shared emulator: emulator-lock.sh, the helpers that refuse a chat
# without the lock, and stop-idle-vm.sh. A "chat" here is a copy of bash named claude.
# Run: scripts/tests/emulator-lock.test.sh
# The chats run '...' scripts that expand their own $1 and $HOME.
# shellcheck disable=SC2016
set -euo pipefail

repo="$(cd "$(dirname "$0")/../.." && pwd)"
helpers="$repo/.agents/skills/verify-ricknotes/helpers"
lock="$helpers/emulator-lock.sh"
work="$(mktemp -d)"
chats=()
cleanup() {
  touch "$work/stop"
  ((${#chats[@]} == 0)) || wait "${chats[@]}" 2>/dev/null || true
  rm -rf "$work"
}
trap cleanup EXIT

export HOME="$work/home" AFTER_MERGE_STATE="$work/state" LOG="$work/log" TMPDIR="$work"
export PATH="$work/bin:$PATH" ANDROID_HOME="$work/sdk" EMU_LOCK_STATE="$work/turns" EMU_LOCK_POLL=0.1
export RICKNOTES_BOOT_TIMEOUT=3
unset EMULATOR_LOCK_NAME
mkdir -p "$work/bin" "$work/chat" "$HOME/.config/ai-projects" "$ANDROID_HOME"
cp "$(command -v bash)" "$work/chat/claude"
owner="$EMU_LOCK_STATE/emulator.lock/owner"

failures=0
ok() { printf 'ok   %s\n' "$1"; }
fail() { printf 'FAIL %s\n     %s\n' "$1" "$2"; failures=$((failures + 1)); }
assert_eq() { if [[ $3 == "$2" ]]; then ok "$1"; else fail "$1" "expected '$2', got '$3'"; fi; }
assert_has() { if [[ $3 == *"$2"* ]]; then ok "$1"; else fail "$1" "expected '$2' in: $3"; fi; }
run() { st=0; out="$("$@" 2>&1)" || st=$?; }
wait_for() { # FILE [TEXT]
  local _
  for _ in {1..100}; do
    if [[ -e $1 ]] && grep -q -- "${2:-}" "$1"; then return 0; fi
    sleep 0.05
  done
  fail "waited for $1" "${2:-to exist}: $(cat "$1" 2>/dev/null || true)"
}
reset() { rm -rf "$EMU_LOCK_STATE" "$work/stop" "$work"/*.out; }

# A chat asks for the lock, then stays open until its stop file (or $work/stop) appears.
chat() { # NAME [WAIT_S]
  "$work/chat/claude" -c 'bash "$1" acquire "$2" "$3" >"$4/$2.out" 2>&1; echo "asked $?" >>"$4/$2.out"
    while [[ ! -e $4/stop ]]; do sleep 0.05; done' _ "$lock" "$1" "${2:-10}" "$work" &
  chat_pid=$!
  chats+=("$chat_pid")
}
close_chat() { kill -9 "$1"; wait "$1" 2>/dev/null || true; }
# What the script the lock grew from writes: a folder and a name, no process.
old_lock() { mkdir -p "$EMU_LOCK_STATE/emulator.lock"; echo "$1" >"$owner"; }

# 1. Two chats ask: one waits, then gets it.
reset
chat one
wait_for "$work/one.out" "asked 0"
chat two
sleep 0.4
run bash "$lock" who
assert_has "who: names the holder" "one, since " "$out"
assert_has "who: says how long" "(0 min)" "$out"
assert_has "who: shows the line" "in line: two" "$out"
assert_eq "the second chat waits" "" "$(cat "$work/two.out")"
run bash "$lock" release two
assert_eq "a waiter can't release the holder's lock" "1" "$st"
run bash "$lock" release one
assert_eq "release: exit 0" "0" "$st"
wait_for "$work/two.out" "asked 0"
assert_has "the second chat gets it" "acquired by two" "$(cat "$work/two.out")"
assert_has "the log keeps the turns" "released by one" "$(cat "$EMU_LOCK_STATE/emulator.log")"

# 2. A live holder is never cleared, however long it is quiet.
touch -d '3 days ago' "$owner"
run bash "$lock" acquire three 0
assert_eq "quiet live holder: the next one waits" "1" "$st"
assert_has "quiet live holder: names it" "ricknotes-tablet: two, since" "$out"

# 3. A holder whose chat closed is cleared, and the log says from whom.
reset
chat gone
gone=$chat_pid
wait_for "$work/gone.out" "asked 0"
close_chat "$gone"
run bash "$lock" who
assert_has "who: says the holder's chat is gone" "its chat is closed" "$out"
run bash "$lock" acquire next 2
assert_eq "closed holder: the next one gets it" "0" "$st"
assert_has "closed holder: says from whom" "cleared gone" "$out"
assert_has "closed holder: logged" "cleared gone" "$(cat "$EMU_LOCK_STATE/emulator.log")"

# 4. Several waiters see the same closed holder: exactly one gets the lock.
reset
chat gone
gone=$chat_pid
wait_for "$work/gone.out" "asked 0"
for n in a b c d; do chat "$n" 2; done
sleep 0.3
close_chat "$gone"
for n in a b c d; do wait_for "$work/$n.out" asked; done
assert_eq "one closed holder, four waiters: one winner" "1" "$(cat "$work"/[abcd].out | grep -c '^acquired by')"
assert_eq "one closed holder, four waiters: cleared once" "1" "$(cat "$work"/[abcd].out | grep -c '^cleared gone')"

# 5. A reused PID isn't taken for the holder: same PID, another start time.
reset
chat reused
wait_for "$work/reused.out" "asked 0"
sed -i -E 's/[0-9]+$/1/' "$EMU_LOCK_STATE/emulator.holder"
run bash "$lock" acquire next 2
assert_has "reused PID: cleared" "cleared reused" "$out"

# 6. The same chat after a restart gets its lock back, with its new process.
reset
chat again
first=$chat_pid
wait_for "$work/again.out" "asked 0"
touch -d '10 minutes ago' "$owner"
sleep 0.1
before="$(cat "$EMU_LOCK_STATE/emulator.holder")"
close_chat "$first"
rm "$work/again.out"
chat again
wait_for "$work/again.out" "asked 0"
assert_has "restarted chat: keeps the lock" "already yours" "$(cat "$work/again.out")"
if [[ $(cat "$EMU_LOCK_STATE/emulator.holder") != "$before" ]]; then ok "restarted chat: record renewed"; else fail "restarted chat: record renewed" "$before"; fi
run bash "$lock" acquire other 0
assert_eq "restarted chat: not cleared any more" "1" "$st"
run bash "$lock" who
assert_has "restarted chat: start time kept" "(10 min)" "$out"

# 7. A lock the old script wrote has no process: it counts as alive.
reset
old_lock ricknotes-old
touch -d '2 hours ago' "$owner"
run bash "$lock" acquire next 0
assert_eq "old lock: respected" "1" "$st"
assert_eq "old lock: still there" "ricknotes-old" "$(cat "$owner")"
run bash "$lock" who
assert_has "who: a holder with no chat to watch" "release it by hand" "$out"
# A record left behind by an earlier lock says nothing about this one.
reset
chat mixed
wait_for "$work/mixed.out" "asked 0"
close_chat "$chat_pid"
rm "$owner"; rmdir "$EMU_LOCK_STATE/emulator.lock" # the old script's release
sleep 0.05
old_lock mixed
run bash "$lock" acquire next 0
assert_eq "old lock over a stale record: respected" "1" "$st"
# The old script's queue file at the front of the line goes first.
reset
mkdir -p "$EMU_LOCK_STATE/emulator.queue"
touch "$EMU_LOCK_STATE/emulator.queue/1000000000000000000.ricknotes-old"
run bash "$lock" acquire next 0
assert_eq "old waiter ahead: next waits" "1" "$st"
touch -d '1 minute ago' "$EMU_LOCK_STATE/emulator.queue/1000000000000000000.ricknotes-old"
run bash "$lock" acquire next 0
assert_eq "old waiter stopped looking: passed over" "0" "$st"

# A second settings file is a second lock: the third chat waits, and each release frees its own.
reset
for n in "" -2; do
  printf 'EMULATOR_VM_INSTANCE=fixture\nEMULATOR_VM_ZONE=test-zone\nEMULATOR_VM_PROJECT=test-project\n' \
    >"$HOME/.config/ai-projects/emulator-vm$n.env"
done
run bash "$lock" acquire one 0
assert_has "two tablets: the first free one" "acquired by one: ricknotes-tablet" "$out"
run bash "$lock" acquire two 0
assert_has "two tablets: then the other" "acquired by two: ricknotes-tablet-2" "$out"
run bash "$lock" acquire three 0
assert_eq "two tablets: the third chat waits" "1" "$st"
run bash "$lock" release two
run bash "$lock" who
assert_has "two tablets: who lists each" "ricknotes-tablet: one, since" "$out"
assert_has "two tablets: only the released one is free" "ricknotes-tablet-2: free" "$out"
rm "$HOME/.config/ai-projects/"emulator-vm{,-2}.env

# 8. Names.
for bad in 'a b' 'a.b' '../x' '*'; do
  run bash "$lock" acquire "$bad" 0
  assert_eq "bad name '$bad': refused" "2" "$st"
done
run bash "$lock"
assert_eq "no command: usage" "2" "$st"
run bash "$lock" acquire next soon
assert_eq "bad wait: refused" "2" "$st"
reset
run bash "$lock" acquire
assert_eq "the name defaults to the worktree folder" "$(basename "$repo" | tr -c 'A-Za-z0-9_\n-' '-')" "$(cat "$owner")"

# --- helpers that change the emulator ---
cat >"$work/bin/adb" <<'STUB'
#!/usr/bin/env bash
if [[ $* == devices ]]; then
  echo "List of devices attached"
  printf 'emulator-5554\tdevice\n'
  exit
fi
echo "adb $*" >>"$LOG"
case "$*" in
  *"cat /sdcard/ui.xml") echo '<h><node text="Go" content-desc="" bounds="[0,0][10,10]"/></h>' ;;
  *"screencap -p") printf '\x89PNG\r\n\x1a\n' ;;
esac
STUB
for tool in gcloud tmux; do printf '#!/usr/bin/env bash\necho "%s $*" >>"$LOG"\n' "$tool" >"$work/bin/$tool"; done
cat >"$work/bin/ss" <<'STUB'
#!/usr/bin/env bash
echo 'LISTEN 0 128 localhost:5555 *:* users:(("ssh",pid=1,fd=4))'
STUB
printf '#!/usr/bin/env bash\necho "[]"\n' >"$work/bin/claude"
chmod +x "$work/bin/"*
printf 'EMULATOR_VM_INSTANCE=fixture\nEMULATOR_VM_ZONE=test-zone\nEMULATOR_VM_PROJECT=test-project\n' \
  >"$HOME/.config/ai-projects/emulator-vm.env"
touch "$work/app.apk"

drive() { # the five helpers that change the emulator
  case $1 in
    boot) run bash "$helpers/boot-emulator.sh" ;;
    install) run bash "$helpers/install-and-start.sh" "$work/app.apk" ;;
    tap) run bash "$helpers/tap-text.sh" Go ;;
    push) run bash "$helpers/push-test-pdf.sh" ;;
    shutdown) run bash "$helpers/shutdown.sh" ;;
  esac
}
export EMULATOR_LOCK_NAME=mine
reset
old_lock ricknotes-85
for helper in boot install tap push shutdown; do
  : >"$LOG"
  drive "$helper"
  assert_eq "$helper without the lock: refused" "1" "$st"
  assert_has "$helper without the lock: names the holder" "ricknotes-85, since" "$out"
  assert_has "$helper without the lock: says how to get in line" "emulator-lock.sh acquire mine" "$out"
  assert_eq "$helper without the lock: nothing touched" "" "$(cat "$LOG")"
done
run bash "$helpers/screenshot.sh" "$work/s.png"
assert_eq "screenshot without the lock: allowed" "0" "$st"
run bash "$helpers/dump-ui.sh"
assert_eq "dump-ui without the lock: allowed" "0" "$st"
run bash "$helpers/logcat.sh" "$work/l.txt"
assert_eq "logcat without the lock: allowed" "0" "$st"
run env -u EMULATOR_LOCK_NAME bash "$helpers/tap-text.sh" Go
assert_has "a helper's name defaults to its worktree folder" "acquire $(basename "$repo" | tr -c 'A-Za-z0-9_\n-' '-')" "$out"
reset
drive tap
assert_eq "nobody holds it: still refused" "1" "$st"
assert_has "nobody holds it: says so" "ricknotes-tablet: free" "$out"
bash "$lock" acquire mine 0 >/dev/null
for helper in boot install tap push shutdown; do
  drive "$helper"
  assert_eq "$helper with the lock: runs" "0" "$st"
done
# A chat that restarted mid-check and goes straight on is the holder again, so nobody takes its turn.
reset
chat mine
wait_for "$work/mine.out" "asked 0"
close_chat "$chat_pid"
"$work/chat/claude" -c 'bash "$1" Go >/dev/null; echo "tapped $?" >"$2/tap.out"
  while [[ ! -e $2/stop ]]; do sleep 0.05; done' _ "$helpers/tap-text.sh" "$work" &
chats+=("$!")
wait_for "$work/tap.out" "tapped 0"
run bash "$lock" acquire other 0
assert_eq "restarted chat that taps: keeps its turn" "1" "$st"

# --- the timer's idle stop ---
reset
old_lock somebody
: >"$LOG"
run bash "$repo/scripts/stop-idle-vm.sh"
assert_eq "idle stop, holder with no process: exit 0" "0" "$st"
assert_has "idle stop, holder with no process: says who" "somebody" "$out"
assert_eq "idle stop, holder with no process: VM stays" "" "$(cat "$LOG")"
reset
chat keeper
keeper=$chat_pid
wait_for "$work/keeper.out" "asked 0"
: >"$LOG"
run bash "$repo/scripts/stop-idle-vm.sh"
assert_eq "idle stop, live holder: VM stays" "" "$(cat "$LOG")"
close_chat "$keeper"
touch -d '11 minutes ago' "$EMU_LOCK_STATE/emulator.idle"
run bash "$repo/scripts/stop-idle-vm.sh"
assert_has "idle stop, closed holder: VM stops" "instances stop" "$(cat "$LOG")"

# --- no VM config: the emulator is this machine's own, nobody to share it with ---
mv "$HOME/.config/ai-projects/emulator-vm.env" "$work/unused.env"
reset
drive tap
assert_eq "local emulator: no lock needed" "0" "$st"

if ((failures > 0)); then
  printf '%d check(s) failed\n' "$failures"
  exit 1
fi
echo "all checks passed"
