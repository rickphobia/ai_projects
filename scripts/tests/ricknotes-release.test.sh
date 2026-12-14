#!/usr/bin/env bash
# Tests RickNotes' main-branch release publish step in .github/workflows/ci.yml and its helper
# .github/scripts/ricknotes-release.sh with a stateful stubbed gh:
# - ricknotes-release has a shared per-branch concurrency group with cancel-in-progress: false
# - finish orders 1002 -> 1003 and 1003 -> 1002 both leave ricknotes-v1003 as Latest
# - first release ever, non-number tags, zero-padded/huge tags, re-runs, gh release list failure,
#   and odd inputs (malformed values, paths, symlinks, spaces, newlines, CDPATH/GIT_DIR/GIT_WORK_TREE).
# Run: scripts/tests/ricknotes-release.test.sh
set -euo pipefail

root="$(CDPATH='' cd -- "$(dirname "$0")/../.." && pwd)"
workflow="$root/.github/workflows/ci.yml"
script="$root/.github/scripts/ricknotes-release.sh"
work="$(mktemp -d)"
cleanup() {
  chmod -R u+rwx "$work" 2>/dev/null || true
  rm -rf "$work"
}
trap cleanup EXIT
failures=0

pass() { printf 'ok   %s\n' "$1"; }
fail() {
  printf 'FAIL %s\n     %s\n' "$1" "$2"
  failures=$((failures + 1))
}

# Inspect .github/workflows/ci.yml and extract the ricknotes-release run step into $work/step.sh.
mapfile -t facts < <(python3 -I - "$workflow" "$work/step.sh" <<'PY'
import sys, yaml

data = yaml.safe_load(open(sys.argv[1]))
jobs = data["jobs"]
rel = jobs["ricknotes-release"]
conc = rel.get("concurrency") or {}
group = conc.get("group", "") if isinstance(conc, dict) else str(conc)
cancel = conc.get("cancel-in-progress", "") if isinstance(conc, dict) else ""
other_conc = sorted(name for name, job in jobs.items() if name != "ricknotes-release" and "concurrency" in job)

has_checkout = any(
    isinstance(step.get("uses"), str)
    and step["uses"].startswith("actions/checkout@")
    and ".github/scripts" in str((step.get("with") or {}).get("sparse-checkout", ""))
    for step in rel["steps"]
)
runs = [step["run"] for step in rel["steps"] if "run" in step]
open(sys.argv[2], "w").write(runs[0] if len(runs) == 1 else "echo 'expected one run step'; exit 99\n")

repo_runs = "\n".join(step.get("run", "") for step in jobs["repo"]["steps"])
checks_gh_scripts = ".github/scripts/*.sh" in repo_runs

for value in (group, str(cancel), ",".join(other_conc), str(has_checkout), str(checks_gh_scripts)):
    print(value)
PY
)
conc_group="${facts[0]:-}"
conc_cancel="${facts[1]:-}"
other_conc="${facts[2]:-}"
has_checkout="${facts[3]:-}"
checks_gh_scripts="${facts[4]:-}"

if [[ $conc_group == *'github.ref'* && $conc_group != *'github.sha'* && $conc_cancel == "False" ]]; then
  pass "ricknotes-release has shared per-branch concurrency with cancel-in-progress: false"
else
  fail "ricknotes-release has shared per-branch concurrency with cancel-in-progress: false" \
    "group=${conc_group:-<none>} cancel-in-progress=${conc_cancel:-<none>}"
fi
if [[ -z $other_conc ]]; then
  pass "only ricknotes-release sets job-level concurrency"
else
  fail "only ricknotes-release sets job-level concurrency" "also set on: $other_conc"
fi
if [[ $has_checkout == "True" ]]; then
  pass "ricknotes-release checks out .github/scripts"
else
  fail "ricknotes-release checks out .github/scripts" "missing sparse-checkout of .github/scripts"
fi
if [[ $checks_gh_scripts == "True" ]]; then
  pass "repo job shellchecks .github/scripts/*.sh"
else
  fail "repo job shellchecks .github/scripts/*.sh" "shellcheck step does not cover .github/scripts/*.sh"
fi

# Stateful stubbed gh on PATH. Stores tags in $STATE/releases, the Latest tag in $STATE/latest,
# and every invocation in $STATE/log.
mkdir "$work/bin"
cat >"$work/bin/gh" <<'GH'
#!/usr/bin/env bash
set -euo pipefail
printf 'gh %s\n' "$*" >>"$STATE/log"

case "${1:-} ${2:-}" in
  "release view")
    tag="${3:-}"
    if [[ -f "$STATE/releases" ]] && grep -Fxq -- "$tag" "$STATE/releases"; then
      exit 0
    fi
    exit 1
    ;;
  "release list")
    if [[ -n ${FAKE_LIST_FAILS:-} ]]; then
      echo "fake gh: release list failed (HTTP 500)" >&2
      exit 1
    fi
    if [[ -f "$STATE/releases" ]]; then
      cat "$STATE/releases"
    fi
    ;;
  "release upload")
    tag="${3:-}"
    apk="${4:-}"
    if [[ ! -f "$STATE/releases" ]] || ! grep -Fxq -- "$tag" "$STATE/releases"; then
      echo "fake gh: release $tag does not exist" >&2
      exit 1
    fi
    if [[ ! -f $apk || ! -r $apk ]]; then
      echo "fake gh: cannot read asset $apk" >&2
      exit 1
    fi
    ;;
  "release create")
    tag="${3:-}"
    apk="${4:-}"
    shift 4
    if [[ -f "$STATE/releases" ]] && grep -Fxq -- "$tag" "$STATE/releases"; then
      echo "fake gh: release $tag already exists" >&2
      exit 1
    fi
    if [[ ! -f $apk || ! -r $apk ]]; then
      echo "fake gh: cannot read asset $apk" >&2
      exit 1
    fi
    # Match GitHub's behavior: --latest or omitted (legacy) marks Latest; --latest=false leaves it.
    mark_latest=1
    while (($# > 0)); do
      case "$1" in
        --latest) mark_latest=1; shift ;;
        --latest=true) mark_latest=1; shift ;;
        --latest=false) mark_latest=0; shift ;;
        --title|--target|--notes) shift 2 ;;
        *) shift ;;
      esac
    done
    printf '%s\n' "$tag" >>"$STATE/releases"
    if ((mark_latest == 1)); then
      printf '%s\n' "$tag" >"$STATE/latest"
    fi
    ;;
  *)
    echo "fake gh: unexpected command: $*" >&2
    exit 1
    ;;
esac
GH
chmod +x "$work/bin/gh"

state_dir=""
reset_state() {
  state_dir="$(mktemp -d "$work/state.XXXXXX")"
  : >"$state_dir/releases"
  : >"$state_dir/latest"
  : >"$state_dir/log"
}

seed_releases() {
  local t
  for t in "$@"; do
    printf '%s\n' "$t" >>"$state_dir/releases"
  done
}

# Run the extracted workflow step from ci.yml (inside $root, as GitHub Actions does).
run_step() { # run_step <build-number> <sha> <commit-message>
  local build=$1 sha=$2 msg=$3 runner_tmp
  runner_tmp="$(mktemp -d "$work/runner.XXXXXX")"
  mkdir -p "$runner_tmp/apk"
  printf 'apk-%s' "$build" >"$runner_tmp/apk/ricknotes-$build.apk"
  (
    cd "$root"
    PATH="$work/bin:$PATH" \
    STATE="$state_dir" \
    RUNNER_TEMP="$runner_tmp" \
    GITHUB_SHA="$sha" \
    RICKNOTES_BUILD_NUMBER="$build" \
    COMMIT_MESSAGE="$msg" \
    bash -euo pipefail "$work/step.sh"
  )
}

expect_eq() { # expect_eq <description> <expected> <actual>
  if [[ $3 == "$2" ]]; then
    pass "$1"
  else
    fail "$1" "expected: $2 | got: $3"
  fi
}

# 1. Normal in-order push: 1002 then 1003 -> ricknotes-v1003 is Latest.
reset_state
run_step 1002 sha1002 "First release" >/dev/null 2>&1 || true
run_step 1003 sha1003 "Second release" >/dev/null 2>&1 || true
expect_eq "in-order 1002 -> 1003 leaves ricknotes-v1003 Latest" "ricknotes-v1003" "$(cat "$state_dir/latest")"
if grep -q -- "release create ricknotes-v1003 .* --latest " "$state_dir/log"; then
  pass "in-order 1003 passes --latest"
else
  fail "in-order 1003 passes --latest" "log: $(cat "$state_dir/log")"
fi

# 2. Out-of-order finish (checker's scenario): 1003 then 1002 -> ricknotes-v1003 stays Latest.
reset_state
run_step 1003 sha1003 "Newer release" >/dev/null 2>&1 || true
run_step 1002 sha1002 "Older release finishing late" >/dev/null 2>&1 || true
expect_eq "out-of-order 1003 -> 1002 leaves ricknotes-v1003 Latest" "ricknotes-v1003" "$(cat "$state_dir/latest")"
if grep -q -- "release create ricknotes-v1002 .* --latest=false" "$state_dir/log"; then
  pass "late-finishing 1002 passes --latest=false"
else
  fail "late-finishing 1002 passes --latest=false" "log: $(cat "$state_dir/log")"
fi
if grep -Fxq "ricknotes-v1002" "$state_dir/releases" && grep -Fxq "ricknotes-v1003" "$state_dir/releases"; then
  pass "out-of-order 1003 -> 1002 still creates both releases"
else
  fail "out-of-order 1003 -> 1002 still creates both releases" "releases: $(cat "$state_dir/releases")"
fi

# 3. First release ever (no existing releases).
reset_state
code=0
run_step 1001 sha1001 "Initial build" >/dev/null 2>&1 || code=$?
expect_eq "first release ever exits 0" "0" "$code"
expect_eq "first release ever marks ricknotes-v1001 Latest" "ricknotes-v1001" "$(cat "$state_dir/latest")"

# 4. Non-number tags in the list (other projects, PR previews, non-numeric ricknotes-v*).
reset_state
seed_releases "gloss-v0.1.0" "duit-log-v1.2.3" "ricknotes-pr-373" "ricknotes-vbeta" "ricknotes-v1.0.0" "ricknotes-v" "ricknotes-v1002"
printf 'ricknotes-v1002\n' >"$state_dir/latest"
code=0
run_step 1003 sha1003 "Higher than 1002 with non-number tags present" >/dev/null 2>&1 || code=$?
expect_eq "non-number tags do not break a newer build (exit 0)" "0" "$code"
expect_eq "non-number tags let ricknotes-v1003 become Latest" "ricknotes-v1003" "$(cat "$state_dir/latest")"

code=0
run_step 1001 sha1001 "Older than 1003 with non-number tags present" >/dev/null 2>&1 || code=$?
expect_eq "non-number tags still block older 1001 from taking Latest" "ricknotes-v1003" "$(cat "$state_dir/latest")"

# 5. Zero-padded numeric tag and >64-bit tag (no octal crash, no 64-bit overflow).
reset_state
seed_releases "ricknotes-v01005"
printf 'ricknotes-v01005\n' >"$state_dir/latest"
code=0
run_step 1003 sha1003 "Compare against 01005" >/dev/null 2>&1 || code=$?
expect_eq "zero-padded ricknotes-v01005 does not crash (exit 0)" "0" "$code"
expect_eq "zero-padded ricknotes-v01005 keeps Latest over 1003" "ricknotes-v01005" "$(cat "$state_dir/latest")"

reset_state
seed_releases "ricknotes-v99999999999999999999"
printf 'ricknotes-v99999999999999999999\n' >"$state_dir/latest"
code=0
run_step 1003 sha1003 "Compare against huge tag" >/dev/null 2>&1 || code=$?
expect_eq "huge >64-bit tag does not overflow (exit 0)" "0" "$code"
expect_eq "huge >64-bit tag keeps Latest over 1003" "ricknotes-v99999999999999999999" "$(cat "$state_dir/latest")"

# 6. gh release list failing -> fail loudly, do not create release or mark Latest.
reset_state
seed_releases "ricknotes-v1003"
printf 'ricknotes-v1003\n' >"$state_dir/latest"
code=0
err="$(FAKE_LIST_FAILS=1 run_step 1002 sha1002 "Should fail" 2>&1)" || code=$?
if [[ $code != 0 && -n $err ]]; then
  pass "gh release list failure exits non-zero and prints an error"
else
  fail "gh release list failure exits non-zero and prints an error" "code=$code err=$err"
fi
expect_eq "gh release list failure keeps existing Latest untouched" "ricknotes-v1003" "$(cat "$state_dir/latest")"
if grep -q "release create" "$state_dir/log"; then
  fail "gh release list failure never calls gh release create" "log: $(cat "$state_dir/log")"
else
  pass "gh release list failure never calls gh release create"
fi

# 7. Re-run of an existing tag uploads APK with --clobber and leaves Latest unchanged.
reset_state
seed_releases "ricknotes-v1002" "ricknotes-v1003"
printf 'ricknotes-v1003\n' >"$state_dir/latest"
code=0
run_step 1002 sha1002 "Re-run of 1002" >/dev/null 2>&1 || code=$?
expect_eq "re-run of existing tag exits 0" "0" "$code"
expect_eq "re-run of 1002 leaves ricknotes-v1003 Latest" "ricknotes-v1003" "$(cat "$state_dir/latest")"
if grep -q -- "release upload ricknotes-v1002 .* --clobber" "$state_dir/log" && ! grep -q "release create" "$state_dir/log"; then
  pass "re-run calls gh release upload --clobber and not release create"
else
  fail "re-run calls gh release upload --clobber and not release create" "log: $(cat "$state_dir/log")"
fi

# 8. Commit message formatting: multi-line keeps only subject; empty message works (same as main).
reset_state
code=0
run_step 1004 sha1004 $'Subject line\n\nBody line' >/dev/null 2>&1 || code=$?
expect_eq "multi-line commit message exits 0" "0" "$code"
if grep -Fq -- "RickNotes build 1004, from sha1004: Subject line" "$state_dir/log" && ! grep -Fq "Body line" "$state_dir/log"; then
  pass "multi-line commit message puts only the first line in notes"
else
  fail "multi-line commit message puts only the first line in notes" "log: $(cat "$state_dir/log")"
fi

reset_state
code=0
run_step 1005 sha1005 "" >/dev/null 2>&1 || code=$?
expect_eq "empty commit message exits 0 (matches main)" "0" "$code"

# 8b. Workflow step refuses 0 APKs or 2 APKs in $RUNNER_TEMP/apk without calling gh.
reset_state
empty_runner="$(mktemp -d "$work/runner.XXXXXX")"
mkdir -p "$empty_runner/apk"
code=0
(cd "$root" && PATH="$work/bin:$PATH" STATE="$state_dir" RUNNER_TEMP="$empty_runner" \
  GITHUB_SHA=sha1006 RICKNOTES_BUILD_NUMBER=1006 COMMIT_MESSAGE="none" \
  bash -euo pipefail "$work/step.sh") >/dev/null 2>&1 || code=$?
if [[ $code != 0 && ! -s "$state_dir/log" ]]; then
  pass "workflow step refuses 0 APKs without calling gh"
else
  fail "workflow step refuses 0 APKs without calling gh" "code=$code log=$(cat "$state_dir/log")"
fi

reset_state
two_runner="$(mktemp -d "$work/runner.XXXXXX")"
mkdir -p "$two_runner/apk"
printf 'a' >"$two_runner/apk/a.apk"
printf 'b' >"$two_runner/apk/b.apk"
code=0
(cd "$root" && PATH="$work/bin:$PATH" STATE="$state_dir" RUNNER_TEMP="$two_runner" \
  GITHUB_SHA=sha1006 RICKNOTES_BUILD_NUMBER=1006 COMMIT_MESSAGE="two" \
  bash -euo pipefail "$work/step.sh") >/dev/null 2>&1 || code=$?
if [[ $code != 0 && ! -s "$state_dir/log" ]]; then
  pass "workflow step refuses 2 APKs without calling gh"
else
  fail "workflow step refuses 2 APKs without calling gh" "code=$code log=$(cat "$state_dir/log")"
fi

# 9. Direct odd-input tests against .github/scripts/ricknotes-release.sh.
if [[ ! -f $script ]]; then
  fail "helper script exists" "missing: $script"
else
  pass "helper script exists"

  good_apk="$work/good.apk"
  printf 'apk' >"$good_apk"

  expect_refused() { # expect_refused <description> <args...>
    local desc=$1 code=0
    shift
    reset_state
    PATH="$work/bin:$PATH" STATE="$state_dir" bash "$script" "$@" >/dev/null 2>&1 || code=$?
    if [[ $code != 0 ]] && [[ ! -s "$state_dir/log" ]]; then
      pass "refused: $desc"
    else
      fail "refused: $desc" "code=$code log=$(cat "$state_dir/log")"
    fi
  }

  expect_refused "no arguments"
  expect_refused "too few arguments" 1003 "$good_apk" sha1003
  expect_refused "too many arguments" 1003 "$good_apk" sha1003 msg extra

  # Malformed / empty / whitespace / trailing-newline build numbers.
  expect_refused "empty build number" "" "$good_apk" sha1003 msg
  expect_refused "whitespace build number" "   " "$good_apk" sha1003 msg
  expect_refused "zero build number" "0" "$good_apk" sha1003 msg
  expect_refused "negative build number" "-5" "$good_apk" sha1003 msg
  expect_refused "leading-zero build number" "01003" "$good_apk" sha1003 msg
  expect_refused "non-numeric build number" "abc" "$good_apk" sha1003 msg
  expect_refused "build number with suffix" "1003a" "$good_apk" sha1003 msg
  expect_refused "build number with trailing newline" $'1003\n' "$good_apk" sha1003 msg

  # Malformed / empty / whitespace / trailing-newline SHAs.
  expect_refused "empty SHA" 1003 "$good_apk" "" msg
  expect_refused "whitespace SHA" 1003 "$good_apk" "   " msg
  expect_refused "flag-like SHA" 1003 "$good_apk" "--latest" msg
  expect_refused "SHA with spaces" 1003 "$good_apk" "abc 123" msg
  expect_refused "SHA with trailing newline" 1003 "$good_apk" $'sha1003\n' msg

  # APK path edge cases (refused).
  expect_refused "empty APK path" 1003 "" sha1003 msg
  expect_refused "whitespace APK path" 1003 "   " sha1003 msg
  expect_refused "nonexistent APK path" 1003 "$work/does-not-exist.apk" sha1003 msg
  tilde='~'
  expect_refused "literal tilde APK path" 1003 "$tilde/ricknotes-1003.apk" sha1003 msg
  ln -s "$work/missing-target.apk" "$work/broken-link.apk"
  expect_refused "broken symlink APK path" 1003 "$work/broken-link.apk" sha1003 msg
  mkdir -p "$work/dir-as-apk"
  expect_refused "directory as APK path" 1003 "$work/dir-as-apk" sha1003 msg
  printf 'apk' >"$work/unreadable.apk"
  chmod 000 "$work/unreadable.apk"
  if [[ -r "$work/unreadable.apk" ]]; then
    pass "skipped unreadable APK test (running with override read permissions)"
  else
    expect_refused "unreadable APK file" 1003 "$work/unreadable.apk" sha1003 msg
  fi
  chmod 600 "$work/unreadable.apk"
  expect_refused "APK path with trailing newline" 1003 "${good_apk}"$'\n' sha1003 msg

  # APK path edge cases (accepted, matching main).
  mkdir -p "$work/paths/sub" "$work/paths/dir with spaces"
  printf 'apk' >"$work/paths/parent.apk"
  printf 'apk' >"$work/paths/sub/rel.apk"
  printf 'apk' >"$work/paths/dir with spaces/ricknotes 1003.apk"
  printf 'apk' >"$work/paths/-leading-dash.apk"
  ln -s "$work/paths/sub/rel.apk" "$work/paths/link.apk"
  ln -s "$work/paths/sub" "$work/paths/link-to-sub"

  # Relative path.
  reset_state
  code=0
  (cd "$work/paths" && PATH="$work/bin:$PATH" STATE="$state_dir" bash "$script" 1003 "sub/rel.apk" sha1003 "msg") >/dev/null 2>&1 || code=$?
  expect_eq "relative APK path succeeds" "0" "$code"

  # Valid symlink.
  reset_state
  code=0
  PATH="$work/bin:$PATH" STATE="$state_dir" bash "$script" 1003 "$work/paths/link.apk" sha1003 "msg" >/dev/null 2>&1 || code=$?
  expect_eq "symlink to valid APK succeeds" "0" "$code"

  # .. after a symlink (existing target and missing target).
  reset_state
  code=0
  PATH="$work/bin:$PATH" STATE="$state_dir" bash "$script" 1003 "$work/paths/link-to-sub/../parent.apk" sha1003 "msg" >/dev/null 2>&1 || code=$?
  expect_eq ".. after symlink to existing APK succeeds" "0" "$code"
  expect_refused ".. after symlink to missing APK" 1003 "$work/paths/link-to-sub/../missing.apk" sha1003 "msg"

  # Spaces in directory and filename.
  reset_state
  code=0
  PATH="$work/bin:$PATH" STATE="$state_dir" bash "$script" 1003 "$work/paths/dir with spaces/ricknotes 1003.apk" sha1003 "msg" >/dev/null 2>&1 || code=$?
  expect_eq "APK path with spaces succeeds" "0" "$code"

  # Relative filename starting with '-'.
  reset_state
  code=0
  (cd "$work/paths" && PATH="$work/bin:$PATH" STATE="$state_dir" bash "$script" 1003 "-leading-dash.apk" sha1003 "msg") >/dev/null 2>&1 || code=$?
  expect_eq "relative APK path starting with '-' succeeds" "0" "$code"
  if grep -Fq -- "./-leading-dash.apk" "$state_dir/log"; then
    pass "relative APK path starting with '-' is prefixed with ./"
  else
    fail "relative APK path starting with '-' is prefixed with ./" "log: $(cat "$state_dir/log")"
  fi

  # Inherited environment variables: CDPATH, GIT_DIR, GIT_WORK_TREE.
  reset_state
  code=0
  CDPATH="/tmp" GIT_DIR="/nonexistent/git" GIT_WORK_TREE="/nonexistent/work" \
    PATH="$work/bin:$PATH" STATE="$state_dir" \
    bash "$script" 1003 "$good_apk" sha1003 "env test" >/dev/null 2>&1 || code=$?
  expect_eq "CDPATH, GIT_DIR and GIT_WORK_TREE do not break release" "0" "$code"
  expect_eq "release with CDPATH/GIT_DIR/GIT_WORK_TREE marks Latest" "ricknotes-v1003" "$(cat "$state_dir/latest")"
fi

if ((failures > 0)); then
  echo "$failures failed"
  exit 1
fi
echo "all passed"
