#!/usr/bin/env bash
# Tests the workflow secret-scanning step in .github/workflows/ci.yml and its helper
# .github/scripts/gitleaks-scan.sh with stubbed git/gitleaks and a real temporary git repo:
# - ci.yml wires zizmor 1.33.1, actionlint 1.7.12 and the secrets (gitleaks 8.30.1) job safely
# - PR range (origin/<base>..HEAD), push range (<before>..<sha>), all-zero before (-n 1 <sha>)
# - missing base ref / missing commits fail loudly and never invoke gitleaks
# - odd inputs (malformed values, empty/whitespace, paths, symlinks, spaces, newlines,
#   damaged files, inherited CDPATH/GIT_DIR/GIT_WORK_TREE).
# Run: scripts/tests/gitleaks-scan.test.sh
set -euo pipefail

root="$(CDPATH='' cd -- "$(dirname "$0")/../.." && pwd)"
workflow="$root/.github/workflows/ci.yml"
script="$root/.github/scripts/gitleaks-scan.sh"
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

expect_eq() {
  local desc=$1 want=$2 got=$3
  if [[ $got == "$want" ]]; then
    pass "$desc"
  else
    fail "$desc" "wanted: $want | got: $got"
  fi
}

# 1. Inspect .github/workflows/ci.yml and extract the secrets job's gitleaks run step.
mapfile -t facts < <(python3 -I - "$workflow" "$work/step.sh" <<'PY'
import sys, yaml

data = yaml.safe_load(open(sys.argv[1]))
jobs = data["jobs"]

gate_needs = jobs["ci-gate"].get("needs", [])
gate_needs = [gate_needs] if isinstance(gate_needs, str) else gate_needs
gate_has_secrets = "secrets" in gate_needs

repo_steps = jobs["repo"]["steps"]
repo_runs = "\n".join(step.get("run", "") for step in repo_steps)
has_zizmor = any(
    "pipx run --spec zizmor==1.33.1 zizmor --offline --min-severity high .github/workflows/"
    in step.get("run", "")
    for step in repo_steps
)
has_actionlint = any(
    "actionlint_1.7.12_linux_amd64.tar.gz" in step.get("run", "")
    and "sha256sum -c" in step.get("run", "")
    for step in repo_steps
)
checks_gh_scripts = ".github/scripts/*.sh" in repo_runs

sec = jobs["secrets"]
sec_if = sec.get("if", "")
checkout = next(
    (s for s in sec["steps"] if isinstance(s.get("uses"), str) and s["uses"].startswith("actions/checkout@")),
    {},
)
checkout_with = checkout.get("with") or {}
checkout_pinned = len(checkout.get("uses", "").split("@")[-1]) == 40
checkout_depth_zero = checkout_with.get("fetch-depth") == 0
checkout_no_creds = checkout_with.get("persist-credentials") is False

gitleaks_step = next((s for s in sec["steps"] if "run" in s), {})
env = gitleaks_step.get("env") or {}
gitleaks_sha = env.get("GITLEAKS_SHA256", "")
env_ok = (
    env.get("EVENT_NAME") == "${{ github.event_name }}"
    and env.get("BASE_REF") == "${{ github.base_ref }}"
    and env.get("BEFORE_SHA") == "${{ github.event.before }}"
    and env.get("HEAD_SHA") == "${{ github.sha }}"
)
step_run = gitleaks_step.get("run", "")
no_expr_in_run = "${{" not in step_run and not any("${{" in s.get("run", "") for s in repo_steps)
open(sys.argv[2], "w").write(step_run + "\n")

for value in (
    str(gate_has_secrets),
    str(has_zizmor),
    str(has_actionlint),
    str(checks_gh_scripts),
    sec_if,
    str(checkout_pinned),
    str(checkout_depth_zero),
    str(checkout_no_creds),
    gitleaks_sha,
    str(env_ok),
    str(no_expr_in_run),
):
    print(value)
PY
)

expect_eq "ci-gate needs secrets job" "True" "${facts[0]:-}"
expect_eq "repo job runs zizmor 1.33.1 offline at high severity" "True" "${facts[1]:-}"
expect_eq "repo job keeps actionlint 1.7.12 with sha256sum check" "True" "${facts[2]:-}"
expect_eq "repo job shellchecks .github/scripts/*.sh" "True" "${facts[3]:-}"
expect_eq "secrets job skips closed events and rebuilds" "github.event.action != 'closed' && github.event_name != 'workflow_dispatch'" "${facts[4]:-}"
expect_eq "secrets job pins actions/checkout by 40-char SHA" "True" "${facts[5]:-}"
expect_eq "secrets job checks out with fetch-depth: 0" "True" "${facts[6]:-}"
expect_eq "secrets job sets persist-credentials: false" "True" "${facts[7]:-}"
expect_eq "secrets job pins gitleaks 8.30.1 SHA256" \
  "551f6fc83ea457d62a0d98237cbad105af8d557003051f41f3e7ca7b3f2470eb" "${facts[8]:-}"
expect_eq "secrets job passes event fields through env:" "True" "${facts[9]:-}"
expect_eq "repo and secrets jobs have no expressions inside run:" "True" "${facts[10]:-}"

# 2. Stubbed git and gitleaks binaries on PATH.
mkdir -p "$work/bin" "$work/state"
state_dir="$work/state"
reset_state() {
  rm -rf "$state_dir"
  mkdir -p "$state_dir"
  : >"$state_dir/git.log"
  : >"$state_dir/gitleaks.log"
}

cat >"$work/bin/git" <<'GIT'
#!/usr/bin/env bash
set -euo pipefail
printf 'git %s\n' "$*" >>"$STATE/git.log"
if [[ ${1:-} == "rev-parse" && ${2:-} == "--verify" && ${3:-} == "--quiet" ]]; then
  ref="${4:-}"
  if [[ -f "$STATE/refs" ]] && grep -Fxq -- "$ref" "$STATE/refs"; then
    echo "deadbeefdeadbeefdeadbeefdeadbeefdeadbeef"
    exit 0
  fi
  exit 1
fi
echo "unexpected git call: $*" >&2
exit 99
GIT
chmod +x "$work/bin/git"

cat >"$work/bin/gitleaks" <<'GITLEAKS'
#!/usr/bin/env bash
set -euo pipefail
printf '%s\n' "$*" >>"$STATE/gitleaks.log"
exit "${FAKE_GITLEAKS_EXIT:-0}"
GITLEAKS
chmod +x "$work/bin/gitleaks"

sha_a="1111111111111111111111111111111111111111"
sha_b="2222222222222222222222222222222222222222"
zero40="0000000000000000000000000000000000000000"
sha256_a="1111111111111111111111111111111111111111111111111111111111111111"
sha256_b="2222222222222222222222222222222222222222222222222222222222222222"
zero64="0000000000000000000000000000000000000000000000000000000000000000"

run_scan() {
  local code=0
  PATH="$work/bin:$PATH" STATE="$state_dir" bash "$script" "$@" >/dev/null 2>&1 || code=$?
  echo "$code"
}

# 3. Core range selection tests with stubbed git and gitleaks.
# PR range.
reset_state
printf '%s\n' 'refs/remotes/origin/main^{commit}' 'HEAD^{commit}' >"$state_dir/refs"
code="$(EVENT_NAME=pull_request BASE_REF=main BEFORE_SHA="" HEAD_SHA="$sha_b" run_scan "$work/bin/gitleaks")"
expect_eq "PR range exits 0" "0" "$code"
expect_eq "PR range invokes gitleaks with origin/main..HEAD" \
  "git --redact --no-banner --log-opts=origin/main..HEAD ." "$(cat "$state_dir/gitleaks.log")"

# PR range with slashed base branch.
reset_state
printf '%s\n' 'refs/remotes/origin/release/v1.0^{commit}' 'HEAD^{commit}' >"$state_dir/refs"
code="$(EVENT_NAME=pull_request BASE_REF="release/v1.0" BEFORE_SHA="" HEAD_SHA="$sha_b" run_scan "$work/bin/gitleaks")"
expect_eq "PR range with slashed base branch exits 0" "0" "$code"
expect_eq "PR range uses origin/release/v1.0..HEAD" \
  "git --redact --no-banner --log-opts=origin/release/v1.0..HEAD ." "$(cat "$state_dir/gitleaks.log")"

# Push range.
reset_state
printf '%s\n' "${sha_a}^{commit}" "${sha_b}^{commit}" >"$state_dir/refs"
code="$(EVENT_NAME=push BASE_REF="" BEFORE_SHA="$sha_a" HEAD_SHA="$sha_b" run_scan "$work/bin/gitleaks")"
expect_eq "push range exits 0" "0" "$code"
expect_eq "push range invokes gitleaks with before..head" \
  "git --redact --no-banner --log-opts=${sha_a}..${sha_b} ." "$(cat "$state_dir/gitleaks.log")"

# Push with all-zero before scans just HEAD_SHA.
reset_state
printf '%s\n' "${sha_b}^{commit}" >"$state_dir/refs"
code="$(EVENT_NAME=push BASE_REF="" BEFORE_SHA="$zero40" HEAD_SHA="$sha_b" run_scan "$work/bin/gitleaks")"
expect_eq "push with all-zero before exits 0" "0" "$code"
expect_eq "push with all-zero before scans only head commit" \
  "git --redact --no-banner --log-opts=-n 1 ${sha_b} ." "$(cat "$state_dir/gitleaks.log")"

# Push with 64-char SHA-256 commits (range and all-zero before).
reset_state
printf '%s\n' "${sha256_a}^{commit}" "${sha256_b}^{commit}" >"$state_dir/refs"
code="$(EVENT_NAME=push BASE_REF="" BEFORE_SHA="$sha256_a" HEAD_SHA="$sha256_b" run_scan "$work/bin/gitleaks")"
expect_eq "push with 64-char SHA range exits 0" "0" "$code"
expect_eq "push with 64-char SHA range passes before..head" \
  "git --redact --no-banner --log-opts=${sha256_a}..${sha256_b} ." "$(cat "$state_dir/gitleaks.log")"

reset_state
printf '%s\n' "${sha256_b}^{commit}" >"$state_dir/refs"
code="$(EVENT_NAME=push BASE_REF="" BEFORE_SHA="$zero64" HEAD_SHA="$sha256_b" run_scan "$work/bin/gitleaks")"
expect_eq "push with 64-char all-zero before exits 0" "0" "$code"
expect_eq "push with 64-char all-zero before scans only head commit" \
  "git --redact --no-banner --log-opts=-n 1 ${sha256_b} ." "$(cat "$state_dir/gitleaks.log")"

# Missing refs fail loudly and NEVER invoke gitleaks.
expect_fail_no_scan() {
  local desc=$1
  shift
  local code=0
  PATH="$work/bin:$PATH" STATE="$state_dir" "$@" bash "$script" "$work/bin/gitleaks" >/dev/null 2>&1 || code=$?
  if [[ $code != 0 && ! -s "$state_dir/gitleaks.log" ]]; then
    pass "$desc"
  else
    fail "$desc" "code=$code gitleaks.log=$(cat "$state_dir/gitleaks.log")"
  fi
}

reset_state
printf '%s\n' 'HEAD^{commit}' >"$state_dir/refs"
expect_fail_no_scan "missing PR base ref fails without running gitleaks" \
  env EVENT_NAME=pull_request BASE_REF=main BEFORE_SHA="" HEAD_SHA="$sha_b"

reset_state
printf '%s\n' 'refs/remotes/origin/main^{commit}' >"$state_dir/refs"
expect_fail_no_scan "missing PR HEAD commit fails without running gitleaks" \
  env EVENT_NAME=pull_request BASE_REF=main BEFORE_SHA="" HEAD_SHA="$sha_b"

reset_state
printf '%s\n' "${sha_b}^{commit}" >"$state_dir/refs"
expect_fail_no_scan "missing push before commit fails without running gitleaks" \
  env EVENT_NAME=push BASE_REF="" BEFORE_SHA="$sha_a" HEAD_SHA="$sha_b"

reset_state
printf '%s\n' "${sha_a}^{commit}" >"$state_dir/refs"
expect_fail_no_scan "missing push head commit fails without running gitleaks" \
  env EVENT_NAME=push BASE_REF="" BEFORE_SHA="$sha_a" HEAD_SHA="$sha_b"

# Gitleaks non-zero exit (secret found) propagates.
reset_state
printf '%s\n' 'refs/remotes/origin/main^{commit}' 'HEAD^{commit}' >"$state_dir/refs"
code="$(FAKE_GITLEAKS_EXIT=1 EVENT_NAME=pull_request BASE_REF=main BEFORE_SHA="" HEAD_SHA="$sha_b" run_scan "$work/bin/gitleaks")"
expect_eq "gitleaks secret-found exit code propagates" "1" "$code"

# 4. Run the extracted workflow step from ci.yml with stubbed curl/tar/git/gitleaks.
mkdir -p "$work/step-bin" "$work/step-runner-temp" "$work/tarball-src"
cp "$work/bin/gitleaks" "$work/tarball-src/gitleaks"
tar -czf "$work/fake-gitleaks.tar.gz" -C "$work/tarball-src" gitleaks
fake_sha="$(sha256sum "$work/fake-gitleaks.tar.gz" | awk '{print $1}')"

cat >"$work/step-bin/curl" <<'CURL'
#!/usr/bin/env bash
set -euo pipefail
out=""
while (($# > 0)); do
  if [[ $1 == "-o" ]]; then
    out=$2
    shift 2
  else
    shift
  fi
done
cp "$FAKE_TARBALL" "$out"
CURL
chmod +x "$work/step-bin/curl"

reset_state
printf '%s\n' 'refs/remotes/origin/main^{commit}' 'HEAD^{commit}' >"$state_dir/refs"
code=0
(
  cd "$root" || exit 1
  PATH="$work/step-bin:$work/bin:$PATH" STATE="$state_dir" \
    FAKE_TARBALL="$work/fake-gitleaks.tar.gz" \
    RUNNER_TEMP="$work/step-runner-temp" \
    GITLEAKS_SHA256="$fake_sha" \
    EVENT_NAME=pull_request BASE_REF=main BEFORE_SHA="" HEAD_SHA="$sha_b" \
    bash -euo pipefail "$work/step.sh"
) >/dev/null 2>&1 || code=$?
expect_eq "extracted workflow step succeeds for PR" "0" "$code"
expect_eq "extracted workflow step scans origin/main..HEAD" \
  "git --redact --no-banner --log-opts=origin/main..HEAD ." "$(cat "$state_dir/gitleaks.log")"

# Bad checksum in extracted workflow step must fail before invoking gitleaks.
reset_state
rm -rf "$work/step-runner-temp"
mkdir -p "$work/step-runner-temp"
code=0
(
  cd "$root" || exit 1
  PATH="$work/step-bin:$work/bin:$PATH" STATE="$state_dir" \
    FAKE_TARBALL="$work/fake-gitleaks.tar.gz" \
    RUNNER_TEMP="$work/step-runner-temp" \
    GITLEAKS_SHA256="0000000000000000000000000000000000000000000000000000000000000000" \
    EVENT_NAME=pull_request BASE_REF=main BEFORE_SHA="" HEAD_SHA="$sha_b" \
    bash -euo pipefail "$work/step.sh"
) >/dev/null 2>&1 || code=$?
if [[ $code != 0 && ! -s "$state_dir/gitleaks.log" ]]; then
  pass "extracted workflow step fails on checksum mismatch without running gitleaks"
else
  fail "extracted workflow step fails on checksum mismatch without running gitleaks" \
    "code=$code log=$(cat "$state_dir/gitleaks.log")"
fi

# 5. Real temporary git repo integration tests (proves real git rev-parse and --log-opts work).
real_repo="$work/real-repo"
mkdir -p "$real_repo"
(
  cd "$real_repo" || exit 1
  git init -b main >/dev/null 2>&1
  git config user.name "Test"
  git config user.email "test@example.invalid"
  echo "root" >file.txt
  git add file.txt
  git commit -m "root commit" >/dev/null 2>&1
  git update-ref refs/remotes/origin/main HEAD
  echo "pr" >>file.txt
  git add file.txt
  git commit -m "pr commit" >/dev/null 2>&1
)
root_sha="$(git -C "$real_repo" rev-parse HEAD~1)"
tip_sha="$(git -C "$real_repo" rev-parse HEAD)"

# Real-git gitleaks stub that also runs `git log --format=%H <log-opts>` to prove the range is valid.
cat >"$work/real-gitleaks" <<'RG'
#!/usr/bin/env bash
set -euo pipefail
printf '%s\n' "$*" >>"$STATE/gitleaks.log"
log_opts=""
for arg in "$@"; do
  if [[ $arg == --log-opts=* ]]; then
    log_opts="${arg#--log-opts=}"
  fi
done
read -r -a opts <<<"$log_opts"
git log --format=%H "${opts[@]}" >"$STATE/commits.log"
RG
chmod +x "$work/real-gitleaks"

reset_state
code=0
(cd "$real_repo" && STATE="$state_dir" EVENT_NAME=pull_request BASE_REF=main \
  bash "$script" "$work/real-gitleaks") >/dev/null 2>&1 || code=$?
expect_eq "real git repo: PR range succeeds" "0" "$code"
expect_eq "real git repo: PR range resolves to only the PR commit" "$tip_sha" "$(cat "$state_dir/commits.log")"

reset_state
code=0
(cd "$real_repo" && STATE="$state_dir" EVENT_NAME=push BEFORE_SHA="$root_sha" HEAD_SHA="$tip_sha" \
  bash "$script" "$work/real-gitleaks") >/dev/null 2>&1 || code=$?
expect_eq "real git repo: push range succeeds" "0" "$code"
expect_eq "real git repo: push range resolves to pushed commit" "$tip_sha" "$(cat "$state_dir/commits.log")"

reset_state
code=0
(cd "$real_repo" && STATE="$state_dir" EVENT_NAME=push BEFORE_SHA="$zero40" HEAD_SHA="$root_sha" \
  bash "$script" "$work/real-gitleaks") >/dev/null 2>&1 || code=$?
expect_eq "real git repo: all-zero before on root commit succeeds" "0" "$code"
expect_eq "real git repo: all-zero before resolves to only root commit" "$root_sha" "$(cat "$state_dir/commits.log")"

reset_state
code=0
(cd "$real_repo" && STATE="$state_dir" EVENT_NAME=pull_request BASE_REF=nonexistent \
  bash "$script" "$work/real-gitleaks") >/dev/null 2>&1 || code=$?
if [[ $code != 0 && ! -s "$state_dir/gitleaks.log" ]]; then
  pass "real git repo: missing base ref fails without running gitleaks"
else
  fail "real git repo: missing base ref fails without running gitleaks" "code=$code log=$(cat "$state_dir/gitleaks.log")"
fi

# Inherited environment variables: CDPATH, GIT_DIR, GIT_WORK_TREE against real git repo.
reset_state
code=0
(cd "$real_repo" && CDPATH="/tmp" GIT_DIR="/nonexistent/git" GIT_WORK_TREE="/nonexistent/work" \
  STATE="$state_dir" EVENT_NAME=pull_request BASE_REF=main \
  bash "$script" "$work/real-gitleaks") >/dev/null 2>&1 || code=$?
expect_eq "real git repo: inherited CDPATH/GIT_DIR/GIT_WORK_TREE do not break scan" "0" "$code"
expect_eq "real git repo: inherited env still scans CWD repo commit" "$tip_sha" "$(cat "$state_dir/commits.log")"

# Damaged .git directory fails loudly without calling gitleaks.
damaged_repo="$work/damaged-repo"
mkdir -p "$damaged_repo/.git"
printf 'corrupt' >"$damaged_repo/.git/HEAD"
reset_state
code=0
(cd "$damaged_repo" && STATE="$state_dir" EVENT_NAME=pull_request BASE_REF=main \
  bash "$script" "$work/real-gitleaks") >/dev/null 2>&1 || code=$?
if [[ $code != 0 && ! -s "$state_dir/gitleaks.log" ]]; then
  pass "damaged git repo fails loudly without running gitleaks"
else
  fail "damaged git repo fails loudly without running gitleaks" "code=$code log=$(cat "$state_dir/gitleaks.log")"
fi

# 6. Direct odd-input tests against .github/scripts/gitleaks-scan.sh.
expect_refused_args() {
  local desc=$1 code=0
  shift
  reset_state
  printf '%s\n' 'refs/remotes/origin/main^{commit}' 'HEAD^{commit}' >"$state_dir/refs"
  PATH="$work/bin:$PATH" STATE="$state_dir" EVENT_NAME=pull_request BASE_REF=main \
    bash "$script" "$@" >/dev/null 2>&1 || code=$?
  if [[ $code != 0 && ! -s "$state_dir/git.log" && ! -s "$state_dir/gitleaks.log" ]]; then
    pass "refused: $desc"
  else
    fail "refused: $desc" "code=$code git=$(cat "$state_dir/git.log") gitleaks=$(cat "$state_dir/gitleaks.log")"
  fi
}

expect_refused_env() {
  local desc=$1 code=0
  shift
  reset_state
  printf '%s\n' 'refs/remotes/origin/main^{commit}' 'HEAD^{commit}' "${sha_a}^{commit}" "${sha_b}^{commit}" >"$state_dir/refs"
  PATH="$work/bin:$PATH" STATE="$state_dir" env "$@" \
    bash "$script" "$work/bin/gitleaks" >/dev/null 2>&1 || code=$?
  if [[ $code != 0 && ! -s "$state_dir/git.log" && ! -s "$state_dir/gitleaks.log" ]]; then
    pass "refused: $desc"
  else
    fail "refused: $desc" "code=$code git=$(cat "$state_dir/git.log") gitleaks=$(cat "$state_dir/gitleaks.log")"
  fi
}

# Argument count.
expect_refused_args "no arguments"
expect_refused_args "too many arguments" "$work/bin/gitleaks" extra

# EVENT_NAME odd inputs.
expect_refused_env "empty EVENT_NAME" EVENT_NAME="" BASE_REF=main
expect_refused_env "whitespace EVENT_NAME" EVENT_NAME="   " BASE_REF=main
expect_refused_env "unsupported EVENT_NAME (workflow_dispatch)" EVENT_NAME=workflow_dispatch BASE_REF=main
expect_refused_env "EVENT_NAME with trailing newline" EVENT_NAME=$'pull_request\n' BASE_REF=main
expect_refused_env "push EVENT_NAME with trailing newline" EVENT_NAME=$'push\n' BEFORE_SHA="$sha_a" HEAD_SHA="$sha_b"

# BASE_REF odd inputs.
expect_refused_env "empty BASE_REF" EVENT_NAME=pull_request BASE_REF=""
expect_refused_env "whitespace BASE_REF" EVENT_NAME=pull_request BASE_REF="   "
expect_refused_env "flag-like BASE_REF (-n)" EVENT_NAME=pull_request BASE_REF="-n"
expect_refused_env "flag-like BASE_REF (--all)" EVENT_NAME=pull_request BASE_REF="--all"
expect_refused_env "range in BASE_REF (main..HEAD)" EVENT_NAME=pull_request BASE_REF="main..HEAD"
expect_refused_env "caret in BASE_REF" EVENT_NAME=pull_request BASE_REF="main^"
expect_refused_env "tilde in BASE_REF" EVENT_NAME=pull_request BASE_REF="main~1"
expect_refused_env "reflog in BASE_REF" EVENT_NAME=pull_request BASE_REF="main@{0}"
expect_refused_env "space in BASE_REF" EVENT_NAME=pull_request BASE_REF="my branch"
expect_refused_env "trailing newline in BASE_REF" EVENT_NAME=pull_request BASE_REF=$'main\n'
expect_refused_env "leading slash in BASE_REF" EVENT_NAME=pull_request BASE_REF="/main"
expect_refused_env "trailing slash in BASE_REF" EVENT_NAME=pull_request BASE_REF="main/"
expect_refused_env "dotdot path in BASE_REF" EVENT_NAME=pull_request BASE_REF="../main"
expect_refused_env "hidden segment in BASE_REF" EVENT_NAME=pull_request BASE_REF=".hidden"
expect_refused_env "trailing .lock in BASE_REF" EVENT_NAME=pull_request BASE_REF="main.lock"
expect_refused_env ".lock segment in BASE_REF" EVENT_NAME=pull_request BASE_REF="main.lock/sub"

# BEFORE_SHA / HEAD_SHA odd inputs.
expect_refused_env "empty HEAD_SHA" EVENT_NAME=push BEFORE_SHA="$sha_a" HEAD_SHA=""
expect_refused_env "whitespace HEAD_SHA" EVENT_NAME=push BEFORE_SHA="$sha_a" HEAD_SHA="   "
expect_refused_env "malformed HEAD_SHA" EVENT_NAME=push BEFORE_SHA="$sha_a" HEAD_SHA="not-a-sha"
expect_refused_env "all-zero HEAD_SHA" EVENT_NAME=push BEFORE_SHA="$sha_a" HEAD_SHA="$zero40"
expect_refused_env "flag-like HEAD_SHA" EVENT_NAME=push BEFORE_SHA="$sha_a" HEAD_SHA="--all"
expect_refused_env "trailing newline HEAD_SHA" EVENT_NAME=push BEFORE_SHA="$sha_a" HEAD_SHA="${sha_b}"$'\n'
expect_refused_env "empty BEFORE_SHA" EVENT_NAME=push BEFORE_SHA="" HEAD_SHA="$sha_b"
expect_refused_env "whitespace BEFORE_SHA" EVENT_NAME=push BEFORE_SHA="   " HEAD_SHA="$sha_b"
expect_refused_env "short BEFORE_SHA" EVENT_NAME=push BEFORE_SHA="1111111" HEAD_SHA="$sha_b"
expect_refused_env "range BEFORE_SHA" EVENT_NAME=push BEFORE_SHA="${sha_a}..${sha_b}" HEAD_SHA="$sha_b"
expect_refused_env "space in BEFORE_SHA" EVENT_NAME=push BEFORE_SHA="1111 2222" HEAD_SHA="$sha_b"
expect_refused_env "trailing newline BEFORE_SHA" EVENT_NAME=push BEFORE_SHA="${sha_a}"$'\n' HEAD_SHA="$sha_b"
expect_refused_env "mismatched SHA lengths (40 vs 64)" EVENT_NAME=push BEFORE_SHA="$sha_a" HEAD_SHA="$sha256_b"

# Binary path odd inputs (refused).
expect_refused_args "empty binary path" ""
expect_refused_args "whitespace binary path" "   "
expect_refused_args "nonexistent binary path" "$work/does-not-exist"
tilde='~'
expect_refused_args "literal tilde binary path" "$tilde/gitleaks"
ln -s "$work/missing-gitleaks" "$work/broken-link"
expect_refused_args "broken symlink binary path" "$work/broken-link"
mkdir -p "$work/dir-as-bin"
expect_refused_args "directory as binary path" "$work/dir-as-bin"
cp "$work/bin/gitleaks" "$work/non-exec"
chmod 644 "$work/non-exec"
expect_refused_args "non-executable binary file" "$work/non-exec"
cp "$work/bin/gitleaks" "$work/unreadable"
chmod 000 "$work/unreadable"
if [[ -x "$work/unreadable" ]]; then
  pass "skipped unreadable binary test (running with override execute permissions)"
else
  expect_refused_args "unreadable binary file" "$work/unreadable"
fi
chmod 600 "$work/unreadable"
: >"$work/empty-exec"
chmod +x "$work/empty-exec"
expect_refused_args "damaged 0-byte executable file" "$work/empty-exec"
expect_refused_args "binary path with trailing newline" "$work/bin/gitleaks"$'\n'

# Damaged non-empty executable file fails non-zero when executed.
printf '#!/nonexistent/interpreter\n' >"$work/corrupt-exec"
chmod +x "$work/corrupt-exec"
reset_state
printf '%s\n' 'refs/remotes/origin/main^{commit}' 'HEAD^{commit}' >"$state_dir/refs"
code="$(EVENT_NAME=pull_request BASE_REF=main run_scan "$work/corrupt-exec")"
if [[ $code != 0 ]]; then
  pass "damaged executable binary exits non-zero"
else
  fail "damaged executable binary exits non-zero" "exited 0"
fi

# Binary path edge cases (accepted).
mkdir -p "$work/paths/sub" "$work/paths/dir with spaces"
cp "$work/bin/gitleaks" "$work/paths/parent-gitleaks"
cp "$work/bin/gitleaks" "$work/paths/sub/rel-gitleaks"
cp "$work/bin/gitleaks" "$work/paths/gitleaks"
cp "$work/bin/gitleaks" "$work/paths/-leading-dash"
cp "$work/bin/gitleaks" "$work/paths/dir with spaces/git leaks"
ln -s "$work/paths/sub/rel-gitleaks" "$work/paths/link-gitleaks"
ln -s "$work/paths/sub" "$work/paths/link-to-sub"

# Relative path.
reset_state
printf '%s\n' 'refs/remotes/origin/main^{commit}' 'HEAD^{commit}' >"$state_dir/refs"
code=0
(cd "$work/paths" && PATH="$work/bin:$PATH" STATE="$state_dir" EVENT_NAME=pull_request BASE_REF=main \
  bash "$script" "sub/rel-gitleaks") >/dev/null 2>&1 || code=$?
expect_eq "relative binary path succeeds" "0" "$code"

# Bare filename in CWD (runs ./gitleaks).
reset_state
printf '%s\n' 'refs/remotes/origin/main^{commit}' 'HEAD^{commit}' >"$state_dir/refs"
code=0
(cd "$work/paths" && PATH="$work/bin:$PATH" STATE="$state_dir" EVENT_NAME=pull_request BASE_REF=main \
  bash "$script" "gitleaks") >/dev/null 2>&1 || code=$?
expect_eq "bare filename binary in CWD succeeds" "0" "$code"

# Bare filename starting with '-'.
reset_state
printf '%s\n' 'refs/remotes/origin/main^{commit}' 'HEAD^{commit}' >"$state_dir/refs"
code=0
(cd "$work/paths" && PATH="$work/bin:$PATH" STATE="$state_dir" EVENT_NAME=pull_request BASE_REF=main \
  bash "$script" "-leading-dash") >/dev/null 2>&1 || code=$?
expect_eq "bare filename starting with '-' succeeds" "0" "$code"

# Valid symlink.
reset_state
printf '%s\n' 'refs/remotes/origin/main^{commit}' 'HEAD^{commit}' >"$state_dir/refs"
code="$(EVENT_NAME=pull_request BASE_REF=main run_scan "$work/paths/link-gitleaks")"
expect_eq "symlink to valid binary succeeds" "0" "$code"

# .. after a symlink (existing target succeeds, missing target refused).
reset_state
printf '%s\n' 'refs/remotes/origin/main^{commit}' 'HEAD^{commit}' >"$state_dir/refs"
code="$(EVENT_NAME=pull_request BASE_REF=main run_scan "$work/paths/link-to-sub/../parent-gitleaks")"
expect_eq ".. after symlink to existing binary succeeds" "0" "$code"
expect_refused_args ".. after symlink to missing binary" "$work/paths/link-to-sub/../missing-gitleaks"

# Spaces in directory and filename.
reset_state
printf '%s\n' 'refs/remotes/origin/main^{commit}' 'HEAD^{commit}' >"$state_dir/refs"
code="$(EVENT_NAME=pull_request BASE_REF=main run_scan "$work/paths/dir with spaces/git leaks")"
expect_eq "binary path with spaces succeeds" "0" "$code"

if ((failures > 0)); then
  echo "$failures failed"
  exit 1
fi
echo "all passed"
