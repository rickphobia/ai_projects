#!/usr/bin/env bash
# Tests .github/scripts/ricknotes-device-tests.py, which runs RickNotes' device tests at night, with a
# fake adb: every test runs once over the three machines, a failure stays a failure, a test that passes
# on the second try is named, and a test that never ran is no pass.
# Run: scripts/tests/ricknotes-device-tests.test.sh
set -euo pipefail

root="$(CDPATH='' cd -- "$(dirname "$0")/../.." && pwd)"
script="$root/.github/scripts/ricknotes-device-tests.py"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
export PATH="$work/bin:$PATH" RUNS="$work/runs" SOURCE="$root/projects/ricknotes/app/src/androidTest/kotlin"
mkdir -p "$work/bin" "$RUNS"
touch "$work/app.apk" "$work/tests.apk"

# Answers as `am instrument -r` does. FAKE_FAIL names a test that always fails, FAKE_FLAKY one that fails
# only the first time, FAKE_CRASH one whose process dies in it.
cat >"$work/bin/adb" <<'STUB'
#!/usr/bin/env bash
[[ $* == *"am instrument"* ]] || exit 0
[[ $* =~ class\ ([A-Za-z.]+) ]] && class=${BASH_REMATCH[1]}
echo x >>"$RUNS/$class"
for test in $(sed -nE 's/^ *fun (test[A-Za-z0-9_]+)\(.*/\1/p' "$SOURCE/${class//.//}.kt"); do
  echo "INSTRUMENTATION_STATUS: test=$test"
  echo "INSTRUMENTATION_STATUS_CODE: 1"
  [[ $test != "${FAKE_CRASH:-}" ]] || { echo "INSTRUMENTATION_RESULT: shortMsg=Process crashed."; exit 0; }
  code=0
  [[ $test != "${FAKE_FAIL:-}" ]] || code=-2
  [[ $test != "${FAKE_FLAKY:-}" || $(wc -l <"$RUNS/$class") -gt 1 ]] || code=-2
  echo "INSTRUMENTATION_STATUS: test=$test"
  echo "INSTRUMENTATION_STATUS_CODE: $code"
done
STUB
chmod +x "$work/bin/adb"

failures=0
ok() { printf 'ok   %s\n' "$1"; }
fail() { printf 'FAIL %s\n     %s\n' "$1" "$2"; failures=$((failures + 1)); }
assert_eq() { if [[ $3 == "$2" ]]; then ok "$1"; else fail "$1" "expected '$2', got '$3'"; fi; }
assert_has() { if [[ $3 == *"$2"* ]]; then ok "$1"; else fail "$1" "expected '$2' in: ${3:0:600}"; fi; }

night() { # [PARTS]: runs the machines named (default all three), then the report
  local part
  rm -rf "$work/results" "$RUNS"; mkdir -p "$RUNS"
  for part in ${1:-1 2 3}; do
    python3 "$script" run --app "$work/app.apk" --tests "$work/tests.apk" --part "$part/3" --out "$work/results/$part" \
      >"$work/log.$part"
  done
  st=0; out="$(python3 "$script" report "$work/results" --summary "$work/results/page.md")" || st=$?
}

all="$(grep -rhoE '^ *fun test[A-Za-z0-9_]+\(' "$SOURCE" | wc -l)"
night
assert_eq "a good night: exit 0" "0" "$st"
assert_has "a good night: every test in the source has a result" "all $all passed" "$out"
assert_eq "a good night: every class runs once" "" "$(find "$RUNS" -type f -size +2c)"

FAKE_FAIL=testASidewaysSwipeTurnsTheQuestionNope night
assert_eq "a name no test has changes nothing" "0" "$st"
one="$(grep -hoE 'fun test[A-Za-z0-9_]+' "$SOURCE/com/rickphobia/ricknotes/ink/PenUpTest.kt" | head -1)"; one=${one#fun }
FAKE_FAIL=$one night
assert_eq "a broken test: exit 1" "1" "$st"
assert_has "a broken test: named" "ink.PenUpTest.$one\`: FAILED" "$out"
# In GitHub's log it once came before the table, too far from the end for the reader of the task card.
assert_eq "a broken test: the last line names it for the home server's task card" "FAILED ink.PenUpTest::$one" "$(tail -1 <<<"$out")"
assert_eq "the run's page: all but that line" "$(head -n -1 <<<"$out")" "$(cat "$work/results/page.md")"
FAKE_FLAKY=$one night
assert_eq "a test that passes on the second try: exit 0" "0" "$st"
assert_has "a test that passes on the second try: named" "ink.PenUpTest.$one\`: second try" "$out"
FAKE_CRASH=$one night
assert_eq "a crash: exit 1" "1" "$st"
assert_has "a crash: the test it died in never ended" "ink.PenUpTest.$one\`: MISSING" "$out"
night "1 2"
assert_eq "a machine that never reported: exit 1" "1" "$st"
assert_has "a machine that never reported: its tests are missing" "MISSING" "$out"

if ((failures > 0)); then
  printf '%d check(s) failed\n' "$failures"
  exit 1
fi
echo "all checks passed"
