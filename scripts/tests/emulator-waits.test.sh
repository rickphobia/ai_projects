#!/usr/bin/env bash
# Tests how emulator-lock.sh logs and sums up how long chats waited for a test tablet and held it.
# Run: scripts/tests/emulator-waits.test.sh
set -euo pipefail

repo="$(cd "$(dirname "$0")/../.." && pwd)"
lock="$repo/.agents/skills/verify-ricknotes/helpers/emulator-lock.sh"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
export HOME="$work/home" EMU_LOCK_STATE="$work/turns" EMU_LOCK_POLL=0.1

failures=0
ok() { printf 'ok   %s\n' "$1"; }
fail() { printf 'FAIL %s\n     %s\n' "$1" "$2"; failures=$((failures + 1)); }
assert_eq() { if [[ $3 == "$2" ]]; then ok "$1"; else fail "$1" "expected '$2', got '$3'"; fi; }
assert_has() { if [[ $3 == *"$2"* ]]; then ok "$1"; else fail "$1" "expected '$2' in: $3"; fi; }
run() { out="$("$@" 2>&1)" || true; }

run bash "$lock" waits
assert_eq "waits: nothing logged yet" "no turns yet" "$out"
mkdir -p "$EMU_LOCK_STATE"
cat >"$EMU_LOCK_STATE/emulator.log" <<'TURNS'
2026-01-02 09:00:00 acquired by old: ricknotes-tablet
2026-01-03 09:00:00 acquired by a: ricknotes-tablet (waited 0 s)
2026-01-03 09:30:00 released by a: ricknotes-tablet (held 1800 s)
2026-01-03 09:30:01 acquired by b: ricknotes-tablet (waited 1200 s)
2026-01-03 09:40:01 released by b: ricknotes-tablet (held 600 s)
2026-01-04 09:00:00 acquired by c: ricknotes-tablet (waited 180 s)
TURNS
run bash "$lock" waits
assert_eq "waits: a line for each day measured" \
  "2026-01-03: 2 turns; waited 10 min on average, 20 at most; held 20 min on average, 30 at most
2026-01-04: 1 turns; waited 3 min on average, 3 at most; held ? min on average, 0 at most" "$out"
rm -rf "$EMU_LOCK_STATE"
run bash "$lock" acquire one 0
touch -d '5 minutes ago' "$EMU_LOCK_STATE/emulator.lock/owner"
mkdir -p "$EMU_LOCK_STATE/emulator.queue"
touch "$EMU_LOCK_STATE/emulator.queue/$((($(date +%s) - 120) * 1000000000)).two"
run bash "$lock" release one
assert_has "a release logs how long it was held" "(held 30" "$out"
run bash "$lock" acquire two 0
assert_has "a turn logs the wait since the chat first asked" "(waited 12" "$out"

if ((failures > 0)); then
  printf '%d check(s) failed\n' "$failures"
  exit 1
fi
echo "all checks passed"
