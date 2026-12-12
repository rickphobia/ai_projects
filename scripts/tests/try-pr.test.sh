#!/usr/bin/env bash
# Tests that scripts/try-pr.sh checks a PR before fetching or building it, even when called by
# hand. gh is replaced by a stub that prints canned PRs, and git by a wrapper that logs and refuses
# every fetch, so nothing reaches GitHub and nothing is built. Run: scripts/tests/try-pr.test.sh
set -euo pipefail

script="$(cd "$(dirname "$0")/.." && pwd)/try-pr.sh"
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

# pr <number> <author login> [jq change]: a PR from a branch of this repo changing project alpha
pr() {
  jq -n --argjson n "$1" --arg a "$2" '{
    number: $n, isCrossRepository: false, author: {login: $a, is_bot: false},
    files: [{path: "projects/alpha/main.ts"}]}' | jq "${3:-.}" >"$work/prs/$1.json"
}

mkdir -p "$work/bin" "$work/prs"
git init -q "$work/repo"
pr 21 owner-login
pr 22 owner-login '.isCrossRepository = true'
pr 23 stranger
pr 25 owner-login '.author = null'
pr 26 owner-login 'del(.isCrossRepository)'

# The stubs' own $* and variables must stay unexpanded here. `gh api user` answers with $GH_LOGIN,
# or fails when it is empty, as when gh is signed out or GitHub can't be reached.
# shellcheck disable=SC2016
printf '%s\n' '#!/usr/bin/env bash' \
  'echo "gh $*" >>"$LOG"' \
  'case "$1 $2" in' \
  '  "pr view") cat "$PRS/$3.json" 2>/dev/null ;;' \
  '  "api user") [[ -n $GH_LOGIN ]] && echo "$GH_LOGIN" ;;' \
  '  *) exit 1 ;;' \
  'esac' >"$work/bin/gh"
# shellcheck disable=SC2016
printf '%s\n' '#!/usr/bin/env bash' \
  'if [[ $1 == fetch ]]; then echo "git $*" >>"$LOG"; exit 1; fi' \
  "exec $(printf %q "$(command -v git)") \"\$@\"" >"$work/bin/git"
chmod +x "$work/bin/gh" "$work/bin/git"
export PATH="$work/bin:$PATH" PRS="$work/prs" LOG="$work/log"

# run <ALLOWED_PR_AUTHORS> <gh login> <PR>: runs try-pr.sh in the test repo; sets $out and $log.
run() {
  rm -f "$work/log"
  touch "$work/log"
  out="$(cd "$work/repo" && ALLOWED_PR_AUTHORS="$1" GH_LOGIN="$2" "$script" "$3" 2>&1)" || true
  log="$(cat "$work/log")"
}

# With no allow list set, the account gh is signed in as is the one allowed author.
run "" owner-login 21
check "its own PR from this repo goes on to be fetched" "git fetch -q origin pull/21/head" "$log"

run "" owner-login 22
check "a PR from a fork is refused" "try-pr: refusing PR #22: it comes from a fork" "$out"
refute "a PR from a fork is never fetched" "fetch" "$log"

run "" owner-login 23
check "a PR by an author not on the list is refused" "refusing PR #23: it was opened by stranger, who is not an allowed author" "$out"
refute "a stranger's PR is never fetched" "fetch" "$log"

run "" owner-login 25
check "a PR GitHub gives no author for is refused" "refusing PR #25: GitHub did not say who opened it" "$out"
refute "a PR with no author is never fetched" "fetch" "$log"

run "" owner-login 26
check "a PR GitHub doesn't say is or isn't from a fork is refused" "refusing PR #26: GitHub did not say whether it comes from a fork" "$out"
refute "a PR with no fork field is never fetched" "fetch" "$log"

run "" owner-login 99
check "a PR that can't be read is refused" "could not read PR #99" "$out"
refute "a PR that can't be read is never fetched" "fetch" "$log"

run "someone-else, Owner-Login" "" 21
check "the allow list names the authors, in any case, without asking gh who it is" "fetch -q origin pull/21/head" "$log"

run "someone-else" owner-login 21
check "with an allow list set, gh's own account isn't allowed unless listed" "refusing PR #21: it was opened by owner-login" "$out"
refute "... and that PR is never fetched" "fetch" "$log"

run "" "" 21
check "when nobody can be allowed, it says why" \
  "refusing PR #21: ALLOWED_PR_AUTHORS is not set and gh could not say which account it is signed in as" "$out"
refute "when nobody can be allowed, nothing is fetched" "fetch" "$log"

if ((failures > 0)); then
  echo "$failures check(s) failed"
  exit 1
fi
echo "all checks passed"
