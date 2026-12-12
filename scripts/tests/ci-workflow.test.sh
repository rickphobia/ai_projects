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

# Prints "<other jobs>\t<needs>\t<if>" and writes the gate's one run script to $work/gate.sh.
facts="$(python3 -I - "$workflow" "$work/gate.sh" <<'PY'
import sys, yaml
jobs = yaml.safe_load(open(sys.argv[1]))["jobs"]
gate = jobs["ci-gate"]
needs = gate.get("needs", [])
needs = [needs] if isinstance(needs, str) else needs
runs = [step["run"] for step in gate["steps"] if "run" in step]
open(sys.argv[2], "w").write(runs[0] if len(runs) == 1 else "echo 'ci-gate must have one run step'; exit 99\n")
others = sorted(name for name in jobs if name != "ci-gate")
print(" ".join(others), " ".join(sorted(needs)), gate.get("if", ""), sep="\t")
PY
)"
IFS=$'\t' read -r others needs condition <<<"$facts"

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

fail "deliberate failure to test ci-gate (do not merge)" "AI-09 test PR"

if ((failures > 0)); then
  echo "$failures failed"
  exit 1
fi
echo "all passed"
