#!/usr/bin/env bash
# Tests scripts/auto-merge.sh with gh replaced by a stub that prints a canned PR list and file
# lists and logs merges, and pr-alerts.sh by one that logs what it would send, so nothing reaches
# GitHub or ntfy. Run: scripts/tests/auto-merge.test.sh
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

# sha <number>: the head commit of that PR, 40 characters like a real one.
sha() { printf 'a%039d' "$1"; }

# pr <number> <branch> <gate status> <gate conclusion> <mergeable> <draft>: a PR opened by
# owner-login from a branch of this repo, changing one file inside its branch's project.
pr() {
  jq -n --argjson n "$1" --arg sha "$(sha "$1")" --arg b "$2" --arg s "$3" --arg c "$4" --arg m "$5" --argjson d "$6" '{
    number: $n, title: "PR \($n)", url: "https://example/pr/\($n)", headRefName: $b,
    headRefOid: $sha, isDraft: $d, labels: [{name:"app-tested"}], mergeable: $m,
    isCrossRepository: false, author: {login: "owner-login", is_bot: false},
    files: [{path: "projects/\($b | split("/")[0])/notes.md"}], changedFiles: 1,
    statusCheckRollup: [{name: "alpha", status: "COMPLETED", conclusion: "SUCCESS"},
                        {name: "ci-gate", status: $s, conclusion: $c}]}'
}
ready() { pr "$1" "$2" COMPLETED SUCCESS MERGEABLE false; } # ready <number> <branch>

# rest_files <number> <json>: what GitHub's REST file list gives for the PR (old paths of renames
# included). A PR without one makes the stub fail, as when GitHub can't be reached.
rest_files() { printf '%s\n' "$2" >"$work/files/$1.json"; }

mkdir -p "$work/bin" "$work/files"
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
  ready 10 alpha/10-fork | jq '.isCrossRepository = true'
  ready 11 alpha/11-stranger | jq '.author.login = "stranger"'
  ready 12 alpha/12-scripts | jq '.files += [{path: "scripts/after-merge.sh"}] | .changedFiles = 2'
  ready 13 alpha/13-no-author | jq '.author = null'
  ready 14 alpha/14-no-fork-field | jq 'del(.isCrossRepository)'
  ready 15 alpha/15-cut-short | jq '.files = [range(100) | {path: "projects/alpha/f\(.).md"}] | .changedFiles = 150'
  ready 16 alpha/16-at-cap | jq '.files = [range(100) | {path: "projects/alpha/f\(.).md"}] | .changedFiles = 100'
  ready 17 alpha/17-dot-dot | jq '.files = [{path: "projects/alpha/../../scripts/x.sh"}]'
  ready 18 alpha/18-no-files | jq '.files = [] | .changedFiles = 0'
  ready 19 alpha/19-moved-in
  ready 20 alpha/20-files-unreadable
  ready 21 alpha/21-similar-name | jq '.files = [{path: "projects/alpha-two/notes.md"}]'
  ready 22 alpha/22-rename-no-old-path
  ready 23 alpha/23-author-not-object | jq '.author = []'
  ready 24 alpha/24-no-status
  ready 25 alpha/25-unknown-status
  ready 26 alpha/26-empty-file-entry | jq '.files = [[]]'
  ready 27 alpha/27-fewer-rows | jq '.files += [{path: "projects/alpha/more.md"}] | .changedFiles = 2'
  ready 28 alpha/28-non-object-row
  ready 29 alpha/29-check-on-device | jq '.labels += [{name:"bug"}, {name:"needs-owner"}]'
  ready 30 alpha/30-no-label-data | jq 'del(.labels)'
  ready 31 alpha/31-no-draft-data | jq 'del(.isDraft)'
  ready 32 alpha/32-pushed-after-testing
  ready 33 alpha/33-never-tested | jq '.labels = []'
  ready 34 alpha/34-same-second
  ready 35 alpha/35-missing-events
  ready 36 alpha/36-missing-date
  ready 37 alpha/37-retested
  ready 38 alpha/38-old-commit-late-push
  ready 39 alpha/39-label-after-suite
  ready 40 alpha/40-no-suites
  ready 41 alpha/41-ci-rerun
  ready 42 alpha/42-suite-api-error
  ready 43 alpha/43-bad-suite-time
  ready 44 alpha/44-impossible-label-date
  ready 45 alpha/45-malformed-suite-list
} | jq -s . >"$work/prs.json"
rest_files 1 '[{"filename": "projects/alpha/notes.md", "status": "modified"}]'
for n in 4 29 30 31 32 33 34 35 36 37 38 39 40 41 42 43 44 45; do
  rest_files "$n" '[{"filename": "projects/alpha/notes.md", "status": "modified"}]'
done
rest_files 9 '[{"filename": "projects/gamma/notes.md", "status": "modified"}]'
rest_files 22 '[{"filename": "projects/alpha/notes.md", "status": "renamed"}]'
rest_files 23 '[{"filename": "projects/alpha/notes.md", "status": "modified"}]'
rest_files 24 '[{"filename": "projects/alpha/notes.md"}]'
rest_files 25 '[{"filename": "projects/alpha/notes.md", "status": "moved"}]'
rest_files 26 '[{"filename": "projects/alpha/notes.md", "status": "modified"}]'
rest_files 27 '[{"filename": "projects/alpha/notes.md", "status": "modified"}]'
rest_files 28 '[{"filename": "projects/alpha/notes.md", "status": "modified"}, []]'
rest_files 19 '[{"filename": "projects/alpha/notes.md", "status": "renamed", "previous_filename": "scripts/after-merge.sh"}]'

# The stubs' own $* and variables must stay unexpanded here. `gh api user` answers with $GH_LOGIN,
# or fails when it is empty, as when gh is signed out or GitHub can't be reached. `gh repo view`
# does the same with $GH_REPO_NAME. A merge must have exactly the form a guard on the home server
# allows, repo name and full commit included: any other is refused there, so it is here.
cat >"$work/bin/gh" <<'STUB'
#!/usr/bin/env bash
echo "gh $*" >>"$LOG"
merge_form='^pr merge [0-9]+ -R owner/repo --merge --match-head-commit [0-9a-f]{40}$'
# The cases below name a commit by its PR: sha36 is PR 36's.
if [[ ${3:-} =~ ^(.*/commits/)a0*([0-9]+)(.*)$ ]]; then
  set -- "$1" "$2" "${BASH_REMATCH[1]}sha${BASH_REMATCH[2]}${BASH_REMATCH[3]}"
fi
case "$1 $2" in
  "pr list") cat "$PRS" ;;
  "api user") [[ -n $GH_LOGIN ]] && echo "$GH_LOGIN" ;;
  "api repos/{owner}/{repo}/commits/sha"*)
    # Labels are on Jan 3. An old commit can be pushed on Jan 4, and a
    # future-dated commit can already be on GitHub on Jan 2.
    case $2 in
      */sha36) exit 1 ;;
      */sha39|*/sha41) echo '{"commit":{"committer":{"date":"2026-01-05T00:00:00Z"}}}'; exit ;;
    esac
    echo '{"commit":{"committer":{"date":"2026-01-02T00:00:00Z"}}}' ;;
  "api --paginate")
    case $3 in
      */commits/sha*/check-suites*)
        case $3 in
          */sha36/*) echo '{"check_suites":[{"created_at":null}]}'; exit ;;
          */sha38/*) echo '{"check_suites":[{"created_at":"2026-01-04T00:00:00Z"}]}'; exit ;;
          */sha40/*) echo '{"check_suites":[]}'; exit ;;
          */sha41/*) echo '{"check_suites":[{"created_at":"2026-01-04T00:00:00Z"}]}' ;;
          */sha42/*) exit 1 ;;
          */sha45/*) echo '{"check_suites":{"unexpected":{"created_at":"2026-01-02T00:00:00Z"}}}'; exit ;;
          */sha43/*) echo '{"check_suites":[{"created_at":"bad-time"}]}'; exit ;;
        esac
        echo '{"check_suites":[{"created_at":"2026-01-02T00:00:00Z"}]}' ;;
      */issues/*/events*)
        case $3 in
          */35/*) exit 1 ;;
          */44/*) echo '[{"event":"labeled","label":{"name":"app-tested"},"created_at":"2026-02-31T00:00:00Z"}]'; exit ;;
          */32/*) day=01 ;;
          */34/*) day=02 ;;
          *) day=03 ;;
        esac
        echo '[{"event":"labeled","label":{"name":"app-tested"},"created_at":"2026-01-01T00:00:00Z"}]'
        jq -cn --arg day "$day" '[
          {event:"labeled",label:{name:"app-tested"},created_at:("2026-01-" + $day + "T00:00:00Z")},
          {event:"labeled",label:{name:"bug"},created_at:"2026-01-04T00:00:00Z"}]' ;;
      */pulls/*/files*) n=${3#*/pulls/}; cat "$FILES/${n%%/*}.json" 2>/dev/null ;;
      *) exit 1 ;;
    esac ;;
  "repo view") [[ -n $GH_REPO_NAME ]] && echo "$GH_REPO_NAME" ;;
  "pr merge") [[ $* =~ $merge_form && $3 != 9 ]] ;;
  *) exit 1 ;;
esac
STUB
# shellcheck disable=SC2016
printf '%s\n' '#!/usr/bin/env bash' 'echo "alert $*" >>"$LOG"' >"$work/alerts.sh"
chmod +x "$work/bin/gh" "$work/alerts.sh"
export PATH="$work/bin:$PATH" PRS="$work/prs.json" FILES="$work/files" LOG="$work/log" AUTO_MERGE_ALERTS="$work/alerts.sh" GH_REPO_NAME=owner/repo

# run <ALLOWED_PR_AUTHORS, or - for unset> <gh login> <project>...: one pass; sets $out, $status and $log.
run() {
  rm -f "$work/log"
  touch "$work/log"
  status=0
  out="$(
    if [[ $1 == - ]]; then unset ALLOWED_PR_AUTHORS; else export ALLOWED_PR_AUTHORS=$1; fi
    GH_LOGIN="$2" "$script" "${@:3}" 2>&1
  )" || status=$?
  log="$(cat "$work/log")"
}

# With no allow list set, the account gh is signed in as is the one allowed author.
run - owner-login alpha gamma
check "a ready ticket PR is merged at the commit its checks ran on" "gh pr merge 1 -R owner/repo --merge --match-head-commit $(sha 1)" "$log"
refute "a label before the head commit cannot authorize a merge" "merge 32 " "$log"
refute "a missing label cannot authorize a merge" "merge 33 " "$log"
refute "the label must be strictly later" "merge 34 " "$log"
refute "unreadable events block merging" "merge 35 " "$log"
refute "an unreadable suite creation date blocks merging" "merge 36 " "$log"
check "the label applied after the new commit allows that head" "merge 37 -R owner/repo --merge --match-head-commit $(sha 37)" "$log"
refute "old commit pushed after the label cannot merge" "merge 38 " "$log"
check "label after the suite permits a future-dated head" "merge 39 -R owner/repo --merge --match-head-commit $(sha 39)" "$log"
refute "no suite yet blocks merging" "merge 40 " "$log"
check "no suite is diagnosed" "$(sha 40): no check suites" "$out"
check "a later CI rerun keeps the earliest suite across pages" "merge 41 -R owner/repo --merge --match-head-commit $(sha 41)" "$log"
refute "a suite API error blocks merging" "merge 42 " "$log"
check "a suite API error is diagnosed" "$(sha 42): check suites API failed" "$out"
refute "an invalid suite time blocks merging" "merge 43 " "$log"
refute "a nonexistent calendar date cannot prove testing" "merge 44 " "$log"
refute "an object in place of a suite list fails closed" "merge 45 " "$log"
check "invalid time is diagnosed" "$(sha 43): invalid check suite time" "$out"
check "the head push time comes from the exact SHA" "commits/$(sha 37)/check-suites" "$log"
check "the timer requests all label events" "--paginate repos/{owner}/{repo}/issues/37/events" "$log"
check "the merge is sent to the phone" "alert send PR #1 merged by itself PR 1 https://example/pr/1" "$log"
check "the merge is reported" "merged #1" "$out"
check "PRs are listed past gh's default of 30" "--limit 200" "$log"
refute "a PR still running CI is left" "merge 2 " "$log"
refute "a PR with a merge conflict is left" "merge 3 " "$log"
check "gh is asked for labels" "labels" "$log"
refute "a green needs-owner PR waits for the owner" "merge 29 " "$log"
refute "unreadable labels cannot authorize a merge" "merge 30 " "$log"
refute "unknown draft state cannot authorize a merge" "merge 31 " "$log"
refute "a draft PR is left" "merge 4 " "$log"
refute "a project not switched on is left" "merge 5 " "$log"
refute "a branch that isn't a ticket's is left" "merge 6 " "$log"
refute "a PR whose ci-gate failed is left" "merge 7 " "$log"
refute "a PR whose merge state GitHub hasn't worked out is left" "merge 8 " "$log"
for n in 2 3 4 5 6 7 8; do
  refute "PR #$n stays silent" "left #$n " "$out"
done
check "a merge GitHub refuses is reported" "couldn't merge #9" "$out"
refute "a refused merge sends no alert" "PR #9" "$log"
check "a refused merge fails the run" "1" "$status"
refute "a PR from a fork is left" "merge 10 " "$log"
refute "a PR by an author not on the list is left" "merge 11 " "$log"
refute "a PR that also edits scripts/ is left" "merge 12 " "$log"
check "the log names the outside script" 'left #12 (PR 12): it also changes "scripts/after-merge.sh", outside projects/alpha/' "$out"
refute "a PR GitHub gives no author for is left" "merge 13 " "$log"
refute "a PR GitHub doesn't say is or isn't from a fork is left" "merge 14 " "$log"
refute "a PR whose file list GitHub cut short is left" "merge 15 " "$log"
refute "a PR with as many files as GitHub lists at most is left" "merge 16 " "$log"
refute "a PR with a '..' in a path is left" "merge 17 " "$log"
refute "a PR with no files listed is left" "merge 18 " "$log"
refute "a PR that moves a file in from scripts/ is left" "merge 19 " "$log"
check "a PR that moves a file in from outside is reported" "left #19" "$out"
refute "a PR whose full file list can't be read is left" "merge 20 " "$log"
refute "a PR in a project whose name only starts the same is left" "merge 21 " "$log"
refute "a renamed file GitHub gives no old path for is left" "merge 22 " "$log"
refute "a PR whose author isn't an account object is left" "merge 23 " "$log"
refute "a file GitHub gives no status for is left" "merge 24 " "$log"
refute "a file with a status GitHub doesn't document is left" "merge 25 " "$log"
refute "a PR whose gh file list holds an empty entry is left" "merge 26 " "$log"
refute "a PR whose REST list has fewer rows than changed files is left" "merge 27 " "$log"
refute "a PR whose REST list holds an entry that isn't a file is left" "merge 28 " "$log"

run "someone-else, Owner-Login" "" alpha
check "the allow list names the authors, in any case, without asking gh who it is" "merge 1 " "$log"
refute "the allow list is read instead of gh's account" "api user" "$log"

run "someone-else" owner-login alpha
refute "with an allow list set, gh's own account isn't allowed unless listed" "merge 1 " "$log"

run - "" alpha
check "when nobody can be allowed, it says why" "merging nothing: ALLOWED_PR_AUTHORS is not set and gh could not say" "$out"
refute "when nobody can be allowed, no PR is merged" "pr merge" "$log"
check "when nobody can be allowed, the run fails" "1" "$status"

run ", ," owner-login alpha
check "an allow list that is set but names no login says why" "merging nothing: ALLOWED_PR_AUTHORS is set but names no login" "$out"
refute "... without falling back to gh's account" "api user" "$log"
refute "... and merges nothing" "pr merge" "$log"

run "owner-login stranger/x" owner-login alpha
check "a malformed allow list says why" "not a GitHub login: 'stranger/x'" "$out"
refute "a malformed allow list merges nothing" "pr merge" "$log"

check "the repo's name is read once a run" "1" "$(run - owner-login alpha gamma; grep -c 'repo view' "$work/log")"
for name in "" "repo" "owner/repo/extra" "owner/repo --admin" "-R/x y"; do
  GH_REPO_NAME=$name run - owner-login alpha
  check "with the repo's name read as '$name', it says why" "merging nothing: gh could not name this repo" "$out"
  refute "... and merges nothing" "pr merge" "$log"
  check "... and the run fails" "1" "$status"
done

check "no project given is a usage error" "Usage" "$("$script" 2>&1 || true)"

if ((failures > 0)); then
  echo "$failures check(s) failed"
  exit 1
fi
echo "all checks passed"
