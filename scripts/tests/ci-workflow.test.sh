#!/usr/bin/env bash
# Tests .github/workflows/ci.yml's last job, `ci-gate`, the one check `main` requires: it needs
# every other job (a job left out could fail and the gate still pass), runs with `if: always()`,
# and its script fails unless each needed job's result is success or skipped. The script is
# taken from the workflow and run on sample `needs` results. Needs python3 with PyYAML.
# Run: scripts/tests/ci-workflow.test.sh
set -euo pipefail

root="$(cd "$(dirname "$0")/../.." && pwd)"
workflow="$root/.github/workflows/ci.yml"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
failures=0

pass() { printf 'ok   %s\n' "$1"; }
fail() {
  printf 'FAIL %s\n     %s\n' "$1" "$2"
  failures=$((failures + 1))
}

# Prints "<other jobs>\t<needs>\t<if>\t<repo_checks>\t<lint_ratchet>\t<secrets_checks>\t<no_expr_in_run>"
# and writes the gate's one run script to $work/gate.sh.
facts="$(python3 -I - "$workflow" "$work/gate.sh" <<'PY'
import sys, yaml
jobs = yaml.safe_load(open(sys.argv[1]))["jobs"]
gate = jobs["ci-gate"]
needs = gate.get("needs", [])
needs = [needs] if isinstance(needs, str) else needs
runs = [step["run"] for step in gate["steps"] if "run" in step]
open(sys.argv[2], "w").write(runs[0] if len(runs) == 1 else "echo 'ci-gate must have one run step'; exit 99\n")
others = sorted(name for name in jobs if name != "ci-gate")

repo_runs = "\n".join(step.get("run", "") for step in jobs.get("repo", {}).get("steps", []))
has_repo_checks = (
    "actionlint" in repo_runs
    and "zizmor --offline --min-severity high .github/workflows/" in repo_runs
)
has_lint_ratchet = "python3 scripts/lint-ratchet.py" in repo_runs

secrets = jobs.get("secrets", {})
secrets_steps = secrets.get("steps", [])
secrets_runs = "\n".join(step.get("run", "") for step in secrets_steps)
has_full_checkout = any(
    isinstance(step.get("uses"), str)
    and step["uses"].startswith("actions/checkout@")
    and (step.get("with") or {}).get("fetch-depth") == 0
    for step in secrets_steps
)
has_secrets_checks = (
    secrets.get("if") == "github.event.action != 'closed'"
    and has_full_checkout
    and ".github/scripts/gitleaks-scan.sh" in secrets_runs
)

expr_in_run = any(
    "${{" in step.get("run", "")
    for name in ("repo", "secrets")
    for step in jobs.get(name, {}).get("steps", [])
)

print(
    " ".join(others),
    " ".join(sorted(needs)),
    gate.get("if", ""),
    str(has_repo_checks),
    str(has_lint_ratchet),
    str(has_secrets_checks),
    str(not expr_in_run),
    sep="\t",
)
PY
)"
IFS=$'\t' read -r others needs condition has_repo_checks has_lint_ratchet has_secrets_checks no_expr_in_run <<<"$facts"

if [[ $others == "$needs" ]]; then
  pass "ci-gate needs every other job ($needs)"
else
  fail "ci-gate needs every other job" "jobs: $others; needs: $needs"
fi
if [[ $condition == "always()" ]]; then
  pass "ci-gate runs with if: always()"
else
  fail "ci-gate runs with if: always()" "if: ${condition:-<none>}"
fi
if [[ $has_repo_checks == "True" ]]; then
  pass "repo job runs actionlint and zizmor over .github/workflows/"
else
  fail "repo job runs actionlint and zizmor over .github/workflows/" "missing actionlint or zizmor step in repo job"
fi
if [[ $has_lint_ratchet == "True" ]]; then
  pass "repo job runs scripts/lint-ratchet.py"
else
  fail "repo job runs scripts/lint-ratchet.py" "missing lint ratchet step in repo job"
fi
if [[ $has_secrets_checks == "True" ]]; then
  pass "secrets job checks out full history and runs gitleaks-scan.sh"
else
  fail "secrets job checks out full history and runs gitleaks-scan.sh" "missing secrets job wiring"
fi
if [[ $no_expr_in_run == "True" ]]; then
  pass "repo and secrets jobs never interpolate expressions inside run:"
else
  fail "repo and secrets jobs never interpolate expressions inside run:" "found expression inside run:"
fi

# A PR that changes only a file the merge rule's lock reads must still run the lock, so the
# `repo` filter has to match each one. Prints the files it misses.
lock_files="$("$root/scripts/tests/merge-rule.test.sh" --list-files)"
missed="$(python3 -I - "$workflow" "$lock_files" <<'PY'
import sys, yaml
jobs = yaml.safe_load(open(sys.argv[1]))["jobs"]
steps = jobs["changes"]["steps"]
filters = next(step["with"]["filters"] for step in steps if step.get("id") == "filter")
globs = yaml.safe_load(filters)["repo"]
# Only the two forms the filter uses: an exact path and "<folder>/**".
def covered(path):
    return any(path.startswith(g[:-2]) if g.endswith("/**") else path == g for g in globs)
files = sys.argv[2].split("\n")
print("\n".join(f for f in files if not covered(f)) if len(files) >= 10 else f"only {len(files)} files listed")
PY
)"
if [[ -z $missed ]]; then
  pass "the repo filter matches every file merge-rule.test.sh reads"
else
  fail "the repo filter matches every file merge-rule.test.sh reads" "missing from ci.yml's repo filter: $missed"
fi

# RickNotes' job downloads in each of these steps. One left bare fails the run on a passing fault.
bare="$(python3 -I - "$workflow" <<'PY'
import re, sys, yaml
steps = yaml.safe_load(open(sys.argv[1]))["jobs"]["ricknotes"]["steps"]
lines = [line.strip() for step in steps for line in step.get("run", "").splitlines()]
calls = [line for line in lines if re.search(r"setup-android-sdk\.sh|\./gradlew", line)]
bare = [line for line in calls if not line.startswith("scripts/retry-on-download-error.sh ")]
print("\n".join(bare) if len(calls) >= 3 else f"only {len(calls)} downloading steps found")
PY
)"
if [[ -z $bare ]]; then
  pass "every downloading step of RickNotes' job retries a download error"
else
  fail "every downloading step of RickNotes' job retries a download error" "not retried: $bare"
fi

gate() { # gate <needs JSON>: prints the gate's exit code
  local code=0
  NEEDS="$1" bash -eo pipefail "$work/gate.sh" >/dev/null 2>&1 || code=$?
  echo "$code"
}
results() { # results <result>...: a needs JSON with one job per result
  local json="{" i=0 result
  for result in "$@"; do
    json+="\"job$i\": {\"result\": \"$result\", \"outputs\": {}},"
    i=$((i + 1))
  done
  echo "${json%,}}"
}

expect_gate() { # expect_gate <description> pass|fail <result>...
  local description=$1 want=$2 code
  shift 2
  code="$(gate "$(results "$@")")"
  if [[ ($want == pass && $code == 0) || ($want == fail && $code != 0) ]]; then
    pass "$description"
  else
    fail "$description" "wanted the gate to $want; it exited $code"
  fi
}

expect_gate "passed and skipped jobs pass" pass success skipped success
expect_gate "a failed job fails the gate" fail success failure skipped
expect_gate "a cancelled job fails the gate" fail success cancelled skipped

if ((failures > 0)); then
  echo "$failures failed"
  exit 1
fi
echo "all passed"
