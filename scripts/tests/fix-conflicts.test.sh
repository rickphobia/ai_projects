#!/usr/bin/env bash
# Tests scripts/fix-conflicts.sh with gh replaced by a stub that prints a canned PR list and claude
# by one that lists canned sessions and logs stops and starts, so nothing reaches GitHub and no
# session starts.
# Run: scripts/tests/fix-conflicts.test.sh
set -euo pipefail

script="$(cd "$(dirname "$0")/.." && pwd)/fix-conflicts.sh"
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

# pr <number> <branch> <mergeable> <draft>
pr() {
  jq -n --argjson n "$1" --arg b "$2" --arg m "$3" --argjson d "$4" \
    '{number: $n, headRefName: $b, headRefOid: "sha\($n)", isDraft: $d, mergeable: $m,
      isCrossRepository: false, author: {login:"owner-login"}}'
}

mkdir -p "$work/bin"
{
  pr 1 alpha/03-free CONFLICTING false
  pr 2 alpha/04-working CONFLICTING false
  pr 3 alpha/05-blocked CONFLICTING false
  pr 4 beta/02-other-project CONFLICTING false
  pr 5 alpha/06-clean MERGEABLE false
  pr 6 alpha/07-draft CONFLICTING true
  pr 7 alpha/night-spec CONFLICTING false
  pr 8 alpha/100-hundredth CONFLICTING false
  pr 10 alpha/10-fork CONFLICTING true | jq '.isCrossRepository = true'
  pr 11 alpha/11-outsider CONFLICTING true | jq '.author.login = "outsider"'
  pr 12 alpha/12-missing CONFLICTING false | jq 'del(.author)'
} | jq -s . >"$work/prs.json"
echo '[{"kind":"background","id":"w4","name":"alpha-04","state":"working"},
       {"kind":"background","id":"b5","name":"alpha-05","state":"blocked"},
       {"kind":"interactive","id":"i1","name":"alpha-03","state":null}]' >"$work/sessions.json"

# The stubs' own $* and variables must stay unexpanded here.
# shellcheck disable=SC2016
printf '%s\n' '#!/usr/bin/env bash' 'echo "$*" >>"$GH_LOG"' 'cat "$PRS"' >"$work/bin/gh"
# shellcheck disable=SC2016
printf '%s\n' '#!/usr/bin/env bash' \
  'case $1 in' \
  '  agents) cat "$SESSIONS" ;;' \
  '  stop) echo "stop $2" >>"$LOG" ;;' \
  '  *) echo "start effort-env:${CLAUDE_CODE_EFFORT_LEVEL:-}${CLAUDE_EFFORT:-} $*" >>"$LOG" ;;' \
  'esac' >"$work/bin/claude"
printf '#!/usr/bin/env bash\nexit 0\n' >"$work/bin/git"
chmod +x "$work/bin/gh" "$work/bin/claude" "$work/bin/git"
export ALLOWED_PR_AUTHORS=owner-login PATH="$work/bin:$PATH" PRS="$work/prs.json" SESSIONS="$work/sessions.json" LOG="$work/log" \
  GH_LOG="$work/gh.log" FIX_CONFLICTS_STATE="$work/state" NEXT_TICKETS_OWN_SCOPE=0 NEXT_TICKETS_MAX_SESSIONS=10

out="$(CLAUDE_CODE_EFFORT_LEVEL=high "$script" alpha)"
log="$(cat "$work/log")"
check "a conflicting ticket PR gets a session under the ticket's name" "start effort-env: --bg --name alpha-03 --model claude-opus-5-6 --effort medium --permission-mode auto" "$log"
check "the session is told to merge main into the PR's branch" "PR #1 (branch alpha/03-free" "$log"
check "conflict fixes return to draft before pushing" "gh pr ready 1 --undo" "$log"
refute "a fork draft cannot start a fix" "--name alpha-10 " "$log"
refute "an unapproved draft author cannot start a fix" "--name alpha-11 " "$log"
refute "missing author data blocks a fix" "--name alpha-12 " "$log"
check "remove stale evidence before conflict pushes" "remove any app-tested label before pushing" "$log"
check "conflict fixes repeat the app checks" "step 7 of /implement" "$log"
check "the session is told not to merge the PR itself" "Don't open a PR and don't merge it" "$log"
check "the start is reported" "started alpha-03 to merge main into #1" "$out"
refute "a ticket session still working on its PR is left alone" "--name alpha-04" "$log"
check "and the run says so" "#2 left to alpha-04, which is still working" "$out"
check "a blocked ticket session is stopped first" "stop b5" "$log"
check "then a fix session takes its name" "--name alpha-05" "$log"
refute "a project not listed is left" "--name beta-02" "$log"
refute "a PR without a conflict is left" "alpha-06" "$log"
check "a conflicted draft gets a fix session" "--name alpha-07" "$log"
check "a draft stays in draft before the fix push" "if already a draft" "$log"

refute "a branch that isn't a ticket's is left" "night-spec" "$log"
refute "the caller's effort variables don't reach the session" "effort-env:high" "$log"

: >"$work/log"
out="$("$script" alpha)"
refute "each PR head commit gets one try" "start" "$(cat "$work/log")"
check "a second pass says it needs the owner" "#1 already tried at this commit; it needs the owner" "$out"

rm -rf "$work/state"
: >"$work/log"
out="$(NEXT_TICKETS_MAX_SESSIONS=2 "$script" alpha)"
check "the session limit holds a fix back" "#1 waits: 2 ticket sessions already running" "$out"
refute "nothing starts over the limit" "start" "$(cat "$work/log")"
: >"$work/log"
NEXT_TICKETS_MAX_SESSIONS=10 "$script" alpha >/dev/null
check "a PR held back by the limit is tried on a later pass" "--name alpha-03" "$(cat "$work/log")"

check "no project given is a usage error" "Usage" "$("$script" 2>&1 || true)"
check "a conflicting 3-digit ticket PR (100) gets a session" "--name alpha-100" "$log"
check "gh pr list passes --limit 200" "--limit 200" "$(cat "$work/gh.log")"

# A 3-digit live session counts toward NEXT_TICKETS_MAX_SESSIONS.
rm -rf "$work/state"
: >"$work/log"
echo '[{"kind":"background","id":"w100","name":"beta-100","state":"working"}]' >"$work/sessions.json"
out100="$(NEXT_TICKETS_MAX_SESSIONS=1 "$script" alpha)"
check "a 3-digit live session counts toward the session limit" "#1 waits: 1 ticket sessions already running" "$out100"

pr 9 alpha/09-in-progress CONFLICTING true | jq -s . >"$PRS"
echo '[{"kind":"background","id":"w9","name":"alpha-09","state":"working"}]' >"$SESSIONS"
: >"$LOG"
out=$("$script" alpha)
check "a draft in progress keeps its working session" "#9 left to alpha-09" "$out"
refute "a draft with a working session is left alone" "--name alpha-09" "$(cat "$LOG")"

help_out="$("$script" --help)"
check "--help prints Usage:" "Usage: scripts/fix-conflicts.sh <project>..." "$help_out"

if ((failures > 0)); then
  echo "$failures check(s) failed"
  exit 1
fi
echo "all checks passed"
