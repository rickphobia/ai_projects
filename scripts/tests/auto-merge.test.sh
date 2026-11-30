#!/usr/bin/env bash
# Tests scripts/auto-merge.sh with gh replaced by a stub that prints a canned PR list and logs
# merges, and pr-alerts.sh by one that logs what it would send, so nothing reaches GitHub or ntfy.
# Run: scripts/tests/auto-merge.test.sh
set -euo pipefail

script="$(cd "$(dirname "$0")/.." && pwd)/auto-merge.sh"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
failures=0

check() { # check <description> <expected substring> <actual text>
  if [[ $3 == *"$2"* ]]; then
    printf 'ok   %s\n' "$1"
  else
    printf 'FAIL %s\n     expected to find: %s\n     got: %s\n' "$1" "$2" "$3"
    failures=$((failures + 1))
  fi
}

refute() { # refute <description> <unexpected substring> <actual text>
  if [[ $3 == *"$2"* ]]; then
    printf 'FAIL %s\n     did not expect: %s\n     got: %s\n' "$1" "$2" "$3"
    failures=$((failures + 1))
  else
    printf 'ok   %s\n' "$1"
  fi
}

# pr <number> <branch> <gate status> <gate conclusion> <mergeable> <draft>
pr() {
  jq -n --argjson n "$1" --arg b "$2" --arg s "$3" --arg c "$4" --arg m "$5" --argjson d "$6" '{
    number: $n, title: "PR \($n)", url: "https://example/pr/\($n)", headRefName: $b,
    headRefOid: "sha\($n)", isDraft: $d, mergeable: $m,
    statusCheckRollup: [{name: "alpha", status: "COMPLETED", conclusion: "SUCCESS"},
                        {name: "ci-gate", status: $s, conclusion: $c}]}'
}

mkdir -p "$work/bin"
{
  pr 1 alpha/03-ready COMPLETED SUCCESS MERGEABLE false
  pr 2 alpha/04-running IN_PROGRESS "" MERGEABLE false
  pr 3 alpha/05-conflict COMPLETED SUCCESS CONFLICTING false
  pr 4 alpha/06-draft COMPLETED SUCCESS MERGEABLE true
  pr 5 beta/02-other-project COMPLETED SUCCESS MERGEABLE false
  pr 6 alpha/night-spec COMPLETED SUCCESS MERGEABLE false
  pr 7 alpha/07-failed COMPLETED FAILURE MERGEABLE false
  pr 8 alpha/08-unknown COMPLETED SUCCESS UNKNOWN false
  pr 9 gamma/01-merge-fails COMPLETED SUCCESS MERGEABLE false
} | jq -s . >"$work/prs.json"

# The stubs' own $* and variables must stay unexpanded here.
# shellcheck disable=SC2016
printf '%s\n' '#!/usr/bin/env bash' \
  'if [[ $1 == pr && $2 == list ]]; then cat "$PRS"; exit 0; fi' \
  'echo "gh $*" >>"$LOG"' \
  '[[ $3 != 9 ]]' >"$work/bin/gh"
# shellcheck disable=SC2016
printf '%s\n' '#!/usr/bin/env bash' 'echo "alert $*" >>"$LOG"' >"$work/alerts.sh"
chmod +x "$work/bin/gh" "$work/alerts.sh"
export PATH="$work/bin:$PATH" PRS="$work/prs.json" LOG="$work/log" AUTO_MERGE_ALERTS="$work/alerts.sh"

status=0
out="$("$script" alpha gamma)" || status=$?
log="$(cat "$work/log")"

check "a ready ticket PR is merged at the commit its checks ran on" "gh pr merge 1 --merge --match-head-commit sha1" "$log"
check "the merge is sent to the phone" "alert send PR #1 merged by itself PR 1 https://example/pr/1" "$log"
check "the merge is reported" "merged #1" "$out"
refute "a PR still running CI is left" "merge 2 " "$log"
refute "a PR with a merge conflict is left" "merge 3 " "$log"
refute "a draft PR is left" "merge 4 " "$log"
refute "a project not switched on is left" "merge 5 " "$log"
refute "a branch that isn't a ticket's is left" "merge 6 " "$log"
refute "a PR whose ci-gate failed is left" "merge 7 " "$log"
refute "a PR whose merge state GitHub hasn't worked out is left" "merge 8 " "$log"
check "a merge GitHub refuses is reported" "couldn't merge #9" "$out"
refute "a refused merge sends no alert" "PR #9" "$log"
check "a refused merge fails the run" "1" "$status"

check "no project given is a usage error" "Usage" "$("$script" 2>&1 || true)"

if ((failures > 0)); then
  echo "$failures check(s) failed"
  exit 1
fi
echo "all checks passed"
