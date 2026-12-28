#!/usr/bin/env bash
# Tests .github/scripts/ricknotes-device-tests.py, which runs RickNotes' device tests at night, with a
# fake adb: every test runs once over the three machines, a failure stays a failure, a test that passes
# on the second try is named, and a test that never ran is no pass. Then the workflow's own step that makes
# the tablet, with a fake installer: it tries a failed download again.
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

tablet_action_check="$work/check-tablet-action.py"
cat >"$tablet_action_check" <<'PY'
import sys
from pathlib import Path
import yaml

root, wf_path, job_name, mode = Path(sys.argv[1]), Path(sys.argv[2]), sys.argv[3], sys.argv[4]
out_path = Path(sys.argv[5]) if len(sys.argv) > 5 else None
wanted = "./.github/actions/ricknotes-test-tablet"
steps = yaml.safe_load(wf_path.read_text(encoding="utf-8"))["jobs"][job_name]["steps"]
try:
    tablet_idx = next(i for i, step in enumerate(steps) if step.get("uses") == wanted)
except StopIteration:
    raise SystemExit(f"{wf_path} jobs.{job_name}.steps does not use {wanted}")
if mode == "nightly":
    pred = lambda step: "ricknotes-device-tests.py run" in step.get("run", "")
    desc = "ricknotes-device-tests.py run"
else:
    pred = lambda step: step.get("uses") == "./.github/actions/ricknotes-drive-turn"
    desc = "the first drive turn"
try:
    target_idx = next(i for i, step in enumerate(steps) if pred(step))
except StopIteration:
    raise SystemExit(f"{wf_path} jobs.{job_name}.steps has no step for {desc}")
if tablet_idx >= target_idx:
    raise SystemExit(f"{wf_path} jobs.{job_name}.steps must use {wanted} before {desc}")
action_file = root / steps[tablet_idx]["uses"].removeprefix("./") / "action.yml"
action_steps = yaml.safe_load(action_file.read_text(encoding="utf-8"))["runs"]["steps"]
make_tablet = next(step["run"] for step in action_steps if step.get("name") == "Make the tablet")
if out_path is not None:
    out_path.write_text(make_tablet, encoding="utf-8")
PY

python3 "$tablet_action_check" "$root" "$root/.github/workflows/ricknotes-device-tests.yml" tests nightly "$work/tablet.sh"
ok "nightly workflow uses ./.github/actions/ricknotes-test-tablet in tests before ricknotes-device-tests.py run"
python3 "$tablet_action_check" "$root" "$root/.github/workflows/ricknotes-drive.yml" tablet drive
ok "drive workflow uses ./.github/actions/ricknotes-test-tablet in tablet before the first turn"

python3 - "$root/.github/workflows/ricknotes-device-tests.yml" "$work/moved.yml" <<'PY'
import sys, yaml
data = yaml.safe_load(open(sys.argv[1], encoding="utf-8"))
wanted = "./.github/actions/ricknotes-test-tablet"
tests_steps = data["jobs"]["tests"]["steps"]
step = next(s for s in tests_steps if s.get("uses") == wanted)
tests_steps.remove(step)
data["jobs"]["build"]["steps"].append(step)
with open(sys.argv[2], "w", encoding="utf-8") as fh:
    yaml.safe_dump(data, fh)
PY
moved_st=0
moved_err="$(python3 "$tablet_action_check" "$root" "$work/moved.yml" tests nightly 2>&1)" || moved_st=$?
if ((moved_st != 0)); then
  ok "nightly workflow with tablet step moved to build fails"
else
  fail "nightly workflow with tablet step moved to build fails" "expected non-zero exit"
fi
assert_has "moved tablet step failure names tests job" "jobs.tests.steps does not use ./.github/actions/ricknotes-test-tablet" "$moved_err"

tablet() { # FAILURES: runs that step with an installer that fails so often first; sets st and tries
  local sdk="$work/tablet/sdk"
  rm -rf "$work/tablet"; mkdir -p "$sdk/cmdline-tools/latest/bin" "$sdk/emulator" "$work/tablet/bin" "$work/tablet/home"
  cat >"$sdk/cmdline-tools/latest/bin/sdkmanager" <<'STUB'
#!/usr/bin/env bash
echo x >>"$TRIES"
(($(wc -l <"$TRIES") > FAILURES))
STUB
  printf '#!/usr/bin/env bash\n' | tee "$sdk/cmdline-tools/latest/bin/avdmanager" >"$work/tablet/bin/sleep"
  printf '#!/usr/bin/env bash\necho ricknotes-tablet\n' >"$sdk/emulator/emulator"
  chmod +x "$sdk"/cmdline-tools/latest/bin/* "$sdk/emulator/emulator" "$work/tablet/bin/sleep"
  st=0; env TRIES="$work/tablet/tries" FAILURES="$1" HOME="$work/tablet/home" ANDROID_HOME="$sdk" PATH="$work/tablet/bin:$PATH" GITHUB_ENV=/dev/null GITHUB_PATH=/dev/null \
    bash --noprofile --norc -eo pipefail "$work/tablet.sh" >/dev/null 2>&1 || st=$?
  tries="$(wc -l <"$work/tablet/tries")"
}
tablet 0
assert_eq "the tablet's download works: one try" "0 after 1" "$st after $tries"
tablet 2
assert_eq "the tablet's download fails twice: the third try makes the tablet" "0 after 3" "$st after $tries"
tablet 9
assert_eq "the tablet's download keeps failing: red after three tries" "1 after 3" "$st after $tries"

if ((failures > 0)); then
  printf '%d check(s) failed\n' "$failures"
  exit 1
fi
echo "all checks passed"
