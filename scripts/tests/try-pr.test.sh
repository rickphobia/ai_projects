#!/usr/bin/env bash
# Tests scripts/try-pr.sh's two ways in: by hand, it reads the PR from GitHub and checks it before
# fetching; given a commit the preview timer approved, it reads nothing from GitHub. Either way it
# builds only if the fetched commit is the one checked. gh is replaced by a stub that prints canned PRs, and git by a wrapper that logs and refuses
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

mkdir -p "$work/bin" "$work/prs"
git init -q "$work/repo"
git -C "$work/repo" -c user.name=test -c user.email=test@example.invalid commit -q --allow-empty -m first
checked=$(git -C "$work/repo" rev-parse HEAD)
git -C "$work/repo" -c user.name=test -c user.email=test@example.invalid commit -q --allow-empty -m second
pushed_since=$(git -C "$work/repo" rev-parse HEAD)

# pr <number> <author login> [jq change]: a PR from a branch of this repo changing project alpha,
# whose head is $checked.
pr() {
  jq -n --argjson n "$1" --arg a "$2" --arg h "$checked" '{
    number: $n, isCrossRepository: false, author: {login: $a, is_bot: false},
    files: [{path: "projects/alpha/main.ts"}], changedFiles: 1, headRefOid: $h}' |
    jq "${3:-.}" >"$work/prs/$1.json"
}
pr 21 owner-login
pr 22 owner-login '.isCrossRepository = true'
pr 23 stranger
pr 25 owner-login '.author = null'
pr 26 owner-login 'del(.isCrossRepository)'
pr 27 owner-login '.files += [{path: "scripts/previews.sh"}] | .changedFiles = 2'
pr 29 owner-login '.files = [range(100) | {path: "projects/alpha/f\(.).ts"}] | .changedFiles = 150'
pr 30 owner-login '.author = []'
pr 32 owner-login '.files = [{path: "projects/alpha/../../scripts/x.sh"}]'
pr 33 owner-login 'del(.headRefOid)'
printf '' >"$work/prs/34.json"
printf '{"number": 35, "isCrossRepository": fal' >"$work/prs/35.json"

# The stubs' own $* and variables must stay unexpanded here. `gh pr view` prints the PR's file as
# it is (empty, broken or fine) and fails for a PR with none; `gh api user` answers with $GH_LOGIN
# or fails when it is empty. A fetch fails unless $FETCHED names the commit it brings in.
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
  'if [[ $1 == fetch ]]; then' \
  '  echo "git $*" >>"$LOG"' \
  '  [[ -n $FETCHED ]] || exit 1' \
  '  printf "%s\t\tpull\n" "$FETCHED" >"$("$REAL_GIT" rev-parse --git-dir)/FETCH_HEAD"' \
  '  exit 0' \
  'fi' \
  'exec "$REAL_GIT" "$@"' >"$work/bin/git"
chmod +x "$work/bin/gh" "$work/bin/git"
REAL_GIT=$(command -v git)
export PATH="$work/bin:$PATH" PRS="$work/prs" LOG="$work/log" REAL_GIT

# run <ALLOWED_PR_AUTHORS, or - for unset> <gh login> <fetched commit, or ""> <try-pr.sh args>...:
# runs try-pr.sh in the test repo; sets $out, $status and $log.
run() {
  rm -f "$work/log"
  touch "$work/log"
  status=0
  out="$(
    cd "$work/repo"
    if [[ $1 == - ]]; then unset ALLOWED_PR_AUTHORS; else export ALLOWED_PR_AUTHORS=$1; fi
    GH_LOGIN="$2" FETCHED="$3" "$script" "${@:4}" 2>&1
  )" || status=$?
  log="$(cat "$work/log")"
}

# By hand, with no allow list set: the account gh is signed in as is the one allowed author.
run - owner-login "$checked" 21
check "its own PR from this repo is fetched" "git fetch -q origin pull/21/head" "$log"
check "... and built, as the fetched commit is the one checked" "Building PR #21 (alpha, ${checked:0:7})" "$out"

run - owner-login "$pushed_since" 21
check "a fetched commit other than the one checked is refused" \
  "refusing PR #21: GitHub now has ${pushed_since:0:7} for it, not the checked ${checked:0:7}" "$out"
check "... with exit 1" "1" "$status"
refute "... and isn't built" "Building" "$out"

run - owner-login "" 21
check "a fetch that fails is reported" "could not fetch PR #21" "$out"
check "... with exit 1, as on main" "1" "$status"

run - owner-login "" 22
check "a PR from a fork is refused" "try-pr: refusing PR #22: it comes from a fork" "$out"
check "... with exit 1" "1" "$status"
refute "a PR from a fork is never fetched" "fetch" "$log"

run - owner-login "" 23
check "a PR by an author not on the list is refused" "refusing PR #23: it was opened by stranger, who is not an allowed author" "$out"
refute "a stranger's PR is never fetched" "fetch" "$log"

run - owner-login "" 25
check "a PR GitHub gives no author for is refused" "refusing PR #25: GitHub did not say who opened it" "$out"
refute "a PR with no author is never fetched" "fetch" "$log"

run - owner-login "" 26
check "a PR GitHub doesn't say is or isn't from a fork is refused" "refusing PR #26: GitHub did not say whether it comes from a fork" "$out"
refute "a PR with no fork field is never fetched" "fetch" "$log"

run - owner-login "" 27
check "a PR that also edits scripts/ is refused" "refusing PR #27: it changes files outside projects/alpha/" "$out"
check "... with exit 1" "1" "$status"
refute "a PR that also edits scripts/ is never fetched" "fetch" "$log"

run - owner-login "" 29
check "a PR whose file list GitHub cut short is refused" "refusing PR #29: GitHub did not list all its files" "$out"
refute "a PR with a cut-short file list is never fetched" "fetch" "$log"

run - owner-login "" 30
check "a PR whose author isn't an account object is refused" "refusing PR #30: GitHub did not say who opened it" "$out"
refute "a PR with a malformed author is never fetched" "fetch" "$log"

run - owner-login "" 32
check "a PR with a '..' in a path is refused" "refusing PR #32: it changes files outside projects/alpha/" "$out"
refute "a PR with a '..' path is never fetched" "fetch" "$log"

run - owner-login "$checked" 33
check "a PR GitHub gives no head commit for is refused" "refusing PR #33: GitHub did not give its head commit" "$out"
refute "a PR with no head commit is never fetched" "fetch" "$log"

run - owner-login "$checked" 34
check "an empty answer from gh is refused" "refusing PR #34: GitHub's answer could not be read" "$out"
check "... with exit 1" "1" "$status"
refute "an empty answer is never fetched" "fetch" "$log"

run - owner-login "$checked" 35
check "an answer that isn't JSON is refused" "refusing PR #35: GitHub's answer could not be read" "$out"
refute "a broken answer is never fetched" "fetch" "$log"

run - owner-login "$checked" 99
check "a PR gh can't read is refused" "could not read PR #99" "$out"
check "... with exit 1" "1" "$status"
refute "a PR gh can't read is never fetched" "fetch" "$log"

run "someone-else, Owner-Login" "" "" 21
check "the allow list names the authors, in any case, without asking gh who it is" "fetch -q origin pull/21/head" "$log"
refute "... and gh isn't asked who it is" "api user" "$log"

run someone-else owner-login "" 21
check "with an allow list set, gh's own account isn't allowed unless listed" "refusing PR #21: it was opened by owner-login" "$out"
refute "... and that PR is never fetched" "fetch" "$log"

run ", ," owner-login "" 21
check "an allow list that is set but names no login refuses" "refusing PR #21: ALLOWED_PR_AUTHORS is set but names no login" "$out"
refute "... without falling back to gh's account" "api user" "$log"
refute "... and nothing is fetched" "fetch" "$log"

run - "" "" 21
check "when nobody can be allowed, it says why" \
  "refusing PR #21: ALLOWED_PR_AUTHORS is not set and gh could not say which account it is signed in as" "$out"
check "... with exit 1" "1" "$status"
refute "when nobody can be allowed, nothing is fetched" "fetch" "$log"

run "owner-login stranger/x" owner-login "" 21
check "a malformed allow list is refused" "not a GitHub login: 'stranger/x'" "$out"

# From the preview timer: it approved this commit of this project, so try-pr.sh asks GitHub nothing.
# The list of web projects is empty while they are all parked; the build path is tested with one.
export TRY_PR_WEB_PROJECTS=pawn-swarm
run - "" "$checked" 21 --commit "$checked" --project pawn-swarm --port 9021
check "with an approved commit it is fetched" "git fetch -q origin pull/21/head" "$log"
refute "... with no gh call at all" "gh " "$log"
check "... and built, as the fetched commit is the approved one" "Building PR #21 (pawn-swarm, ${checked:0:7})" "$out"

run - "" "$pushed_since" 21 --commit "$checked" --project pawn-swarm
check "a fetched commit other than the approved one is refused" \
  "refusing PR #21: GitHub now has ${pushed_since:0:7} for it, not the checked ${checked:0:7}" "$out"
check "... with exit 1" "1" "$status"
refute "... and isn't built" "Building" "$out"

run - "" "$checked" 21 --commit "${checked:0:12}" --project pawn-swarm
check "an approved commit that isn't a full SHA is refused" "not a full commit SHA: ${checked:0:12}" "$out"
refute "... before fetching" "fetch" "$log"

run - "" "$checked" 21 --commit "$checked" --project alpha
check "an approved project it can't build is refused" "can't build project 'alpha'" "$out"
refute "... before fetching" "fetch" "$log"

run - "" "$checked" 21 --commit "$checked"
check "an approved commit needs its project" "--commit and --project go together" "$out"
refute "... before fetching" "fetch" "$log"

unset TRY_PR_WEB_PROJECTS
out="$("$script" --projects 2>&1)"
[[ -z $out ]] || { echo "FAIL --projects printed: $out"; failures=$((failures + 1)); }
run - "" "$checked" 21 --commit "$checked" --project pawn-swarm
check "a parked project is refused" "can't build project 'pawn-swarm'" "$out"

if ((failures > 0)); then
  echo "$failures check(s) failed"
  exit 1
fi
echo "all checks passed"
