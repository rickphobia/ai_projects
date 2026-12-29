#!/usr/bin/env bash
# Tests scripts/pr-alerts.sh with gh and claude replaced by stubs that print a canned PR list and
# session list, and curl by one that logs what it would send, so nothing reaches GitHub or ntfy.
# Run: scripts/tests/pr-alerts.test.sh
set -euo pipefail

script="$(cd "$(dirname "$0")/.." && pwd)/pr-alerts.sh"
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

mkdir -p "$work/bin"
cat >"$work/bin/gh" <<'STUB'
#!/usr/bin/env bash
echo "$*" >>"$GH_LOG"
case "$1 $2" in
  "pr list") cat "$GH_PRS" ;;
  "api repos/{owner}/{repo}/commits/"*)
    case $2 in
      */backdated|*/absent) date=2026-01-02T00:00:00Z ;;
      */ggg) date=$(date -u -d '1 hour ago' +%FT%TZ) ;;
      *) date=$(date -u -d "3 hours ago" +%FT%TZ) ;;
    esac
    jq -n --arg date "$date" '{commit:{committer:{date:$date}}}' ;;
  "api --paginate")
    case $3 in
      */commits/backdated/check-suites*) echo '{"check_suites":[{"created_at":"2026-01-04T00:00:00Z"}]}'; exit ;;
      */commits/absent/check-suites*) echo '{"check_suites":[]}'; exit ;;
      */commits/*/check-suites*) echo '{"check_suites":[{"created_at":"2026-01-02T00:00:00Z"}]}'; exit ;;
      */issues/14/events*|*/issues/15/events*) date=2026-01-03T00:00:00Z ;;
      */issues/10/events*) date=${TESTED_AT:-2025-12-31T00:00:00Z} ;;
      */issues/*/events*) date=$(date -u +%FT%TZ) ;;
      *) exit 1 ;;
    esac
    jq -cn --arg date "$date" '[{event:"labeled", label:{name:"app-tested"},created_at:$date}]' ;;
  *) exit 1 ;;
esac
STUB
# shellcheck disable=SC2016
printf '#!/usr/bin/env bash\nprintf "%%s " "$@" >>"$CURL_LOG"\necho >>"$CURL_LOG"\n' >"$work/bin/curl"
# shellcheck disable=SC2016
printf '#!/usr/bin/env bash\n[[ $* == "agents --json" ]] && cat "$AGENTS"\n' >"$work/bin/claude"
chmod +x "$work/bin/gh" "$work/bin/curl" "$work/bin/claude"
export AGENTS="$work/agents.json"
session() { printf '{"kind": "%s", "name": "%s", "state": "%s"}' "$1" "$2" "$3"; } # session <kind> <name> <state>
echo "[$(session background alpha-10 working), $(session background alpha-11 blocked), $(session interactive alpha-03 working), {\"kind\": \"interactive\"}]" >"$AGENTS"
export PATH="$work/bin:$PATH" GH_PRS="$work/prs.json" GH_LOG="$work/gh.log" CURL_LOG="$work/curl.log" \
  PR_ALERTS_STATE="$work/state" PR_ALERTS_NTFY_URL="https://ntfy.example/topic-abc" HOME="$work/home"

# A real repo with its origin. PR 16's head and main have two merge bases and merge cleanly; PR
# 17's really conflicts. PR 4's head is a commit that isn't there, so it can't be tried.
git init -q --bare -b main "$work/origin.git"
git clone -q "$work/origin.git" "$work/repo" 2>/dev/null
cd "$work/repo"
git config user.name t
git config user.email t@t
put() { echo "$2" >"$1" && git add "$1" && git commit -qm "$1: $2"; } # put <file> <text>
git checkout -qb main
put base 1
git checkout -qb one
put first 1
git checkout -qb two main
put second 1
one=$(git rev-parse one) two=$(git rev-parse two)
git merge -q --no-edit "$one"
crossed=$(git rev-parse HEAD)
git checkout -q main
git merge -q --no-ff --no-edit "$two"
git merge -q --no-ff --no-edit "$one"
git checkout -qb clash "$one"
put second other
clash=$(git rev-parse HEAD)
git push -q origin main "$crossed:refs/pull/16/head" "$clash:refs/pull/17/head" "$one:refs/pull/4/head"
[[ $(git merge-base --all main "$crossed" | wc -l) == 2 ]] || { echo "FAIL the scratch repo needs two merge bases"; exit 1; }

gate() { # gate <status> <conclusion>
  printf '{"name": "check", "status": "COMPLETED", "conclusion": "FAILURE"}, {"name": "ci-gate", "status": "%s", "conclusion": "%s"}' "$1" "$2"
}
pr() { # pr <number> <branch> <sha> <mergeable> <checks json>
  printf '{"number": %s, "title": "ricknotes: Thing %s", "url": "https://gh/pr/%s", "headRefName": "%s", "headRefOid": "%s", "mergeable": "%s", "isDraft": false, "labels": [{"name":"app-tested"}], "statusCheckRollup": [%s], "body": "Ticket: x\\n▶ Try this version: [Build 9 (APK)](https://dl/%s.apk)\\n"}' \
    "$1" "$1" "$1" "$2" "$3" "$4" "$5" "$1"
}

cat >"$GH_PRS" <<EOF
[
  $(pr 1 ricknotes/46-send-both-panes aaa MERGEABLE "$(gate COMPLETED SUCCESS)"),
  $(pr 2 ricknotes/47-later bbb MERGEABLE "$(gate IN_PROGRESS "")"),
  $(pr 3 rss-news/12-feeds ccc MERGEABLE "$(gate COMPLETED FAILURE)"),
  $(pr 4 gloss/03-context ddd CONFLICTING "$(gate COMPLETED SUCCESS)"),
  $(pr 16 gloss/04-two-bases "$crossed" CONFLICTING "$(gate COMPLETED SUCCESS)"),
  $(pr 17 gloss/05-clash "$clash" CONFLICTING "$(gate COMPLETED SUCCESS)"),
  $(pr 5 ricknotes/fix-send-to-crash eee MERGEABLE "$(gate COMPLETED SUCCESS)"),
  $(pr 6 ricknotes/48-unknown fff UNKNOWN "$(gate COMPLETED SUCCESS)"),
  $(pr 7 alpha/01-draft ggg MERGEABLE "$(gate COMPLETED SUCCESS)" | jq '.isDraft = true'),
  $(pr 10 alpha/04-pushed later MERGEABLE "$(gate COMPLETED SUCCESS)"),
  $(pr 11 alpha/05-untested none MERGEABLE "$(gate COMPLETED SUCCESS)" | jq '.labels = []'),
  $(pr 14 alpha/08-old-commit backdated MERGEABLE "$(gate COMPLETED SUCCESS)"),
  $(pr 15 alpha/09-no-suite absent MERGEABLE "$(gate COMPLETED SUCCESS)"),
  $(pr 13 alpha/07-truncated cut MERGEABLE "$(gate COMPLETED SUCCESS)" |
    jq '.labels += [range(99) | {name:"label-\(.)"}]'),
  $(pr 12 alpha/06-device pending MERGEABLE "$(gate COMPLETED SUCCESS)" |
    jq '.isDraft = true | .labels = [{name:"needs-owner"}] | .body += "Needs owner: Test the pen"'),
  $(pr 18 alpha/10-busy busy MERGEABLE "$(gate COMPLETED SUCCESS)" | jq '.isDraft = true'),
  $(pr 19 alpha/11-asking asking MERGEABLE "$(gate COMPLETED SUCCESS)" | jq '.isDraft = true'),
  $(pr 9 alpha/03-stale old MERGEABLE "$(gate COMPLETED SUCCESS)" | jq '.isDraft = true'),
  $(pr 8 alpha/02-device hhh MERGEABLE "$(gate COMPLETED SUCCESS)" |
    jq '.labels = [{name:"bug"}, {name:"needs-owner"}] | .body += "Needs owner: Pair the pen — requires Bluetooth hardware.\r\nOther text"')
]
EOF

out="$("$script" 2>"$work/err")"
sent="$(cat "$work/curl.log")"
check "a green, mergeable ticket PR is sent as ready" "PR #1 tested" "$out"
check "the ready alert explains who lands it" "ricknotes: Thing 1. Nothing for you to do: the merge timer or the lead session lands it. Try it if you like." "$sent"
refute "alerts never promise who lands it" "lands without you" "$sent"
refute "alerts never promise an automatic merge" "by itself" "$sent"
refute "green drafts get no ready alert" "PR #7" "$out"
check "a green draft older than two hours alerts" "PR #9 stuck as a draft" "$out"
refute "a draft its own chat still works on is not stuck" "PR #18" "$out"
check "a draft whose chat waits for an answer is stuck" "PR #19 stuck as a draft" "$out"
check "the draft age uses its head commit" "commits/old" "$(cat "$GH_LOG")"
check "the alert asks for the owner's check" "PR #8 needs a step from you" "$out"
check "an owner step still flags missing app checks" "PR #8 not tested yet" "$out"
check "truncated labels never signal readiness" "PR #13 not tested yet" "$out"
check "an old label needs a fresh check" "PR #10 not tested yet" "$out"
check "no label needs a check" "PR #11 not tested yet" "$out"
check "a stuck draft with an owner step still alerts" "PR #12 stuck as a draft" "$out"
check "a draft can request owner help immediately" "PR #12 needs a step from you" "$out"
check "old commit pushed after testing needs a fresh check" "PR #14 not tested yet" "$out"
refute "a later push cannot be reported as ready" "PR #14 tested" "$out"
check "missing suite needs a fresh check" "PR #15 not tested yet" "$out"
refute "a missing suite cannot be reported as ready" "PR #15 tested" "$out"
check "the owner sees the step and reason" "Pair the pen — requires Bluetooth hardware." "$sent"
refute "unrelated PR text stays out of the alert" "Other text" "$sent"
check "the owner can still try the build" "https://dl/8.apk" "$sent"
check "gh is asked for draft state" "isDraft" "$(cat "$GH_LOG")"
check "gh is asked for labels" "labels" "$(cat "$GH_LOG")"
check "the ready alert carries the Try this version link" "https://dl/1.apk" "$sent"
check "it is sent to the topic's server with the topic in the body" '"topic":"topic-abc"' "$(tr -d ' \n' <"$work/curl.log")"
check "it goes to the server, not the topic URL" "https://ntfy.example" "$sent"
refute "a PR still running CI is not sent" "PR #2" "$out"
check "a failed ci-gate is sent" "PR #3: CI failed" "$out"
check "a merge conflict is sent" "PR #17 has a merge conflict" "$out"
refute "a conflict git doesn't find sends no alert" "PR #16" "$out"
check "the log names it and says where to read on" "#16: GitHub reports a conflict, git finds none. See 'A conflict only GitHub sees'" "$out"
check "the section the log names exists" "**A conflict only GitHub sees.**" "$(cat "$(dirname "$script")/../docs/workflow.md")"
check "a head git can't read counts as a conflict" "PR #4 has a merge conflict" "$out"
check "and the log says why" "#4: counted as a conflict, could not read main or ddd" "$(cat "$work/err")"
refute "a real conflict is no failed try" "#17" "$(cat "$work/err")"
for n in 1 3 4 9 10 17; do
  check "the alert for #$n says he has nothing to do" "Nothing for you to do" "$(tr -d '\n' <"$work/curl.log" | grep -o "PR #${n}[: ][^}]*" || true)"
done
refute "an owner step doesn't say there is nothing to do" "hardware. Nothing for you" "$sent"
refute "a PR that isn't a ticket PR is not sent" "PR #5" "$out"
refute "a PR whose merge state is unknown yet is not sent" "PR #6" "$out"

: >"$work/curl.log"
out="$("$script")"
refute "nothing is sent twice for the same commit" "PR #" "$out"
check "no second push either" "0" "$(grep -c . "$work/curl.log" || true)"

echo '[]' >"$AGENTS"
check "once its chat is gone, the same draft alerts" "PR #18 stuck as a draft" "$("$script")"
rm "$AGENTS"
sed -i 's/"headRefOid": "busy"/"headRefOid": "busy2"/' "$GH_PRS"
out="$("$script" 2>&1)"
check "without a session list the draft still alerts" "PR #18 stuck as a draft" "$out"
check "and the log says why" "could not list sessions" "$out"
echo '[]' >"$AGENTS"

git remote set-url origin "$work/gone.git"
out="$("$script" 2>&1)"
check "a failed fetch counts as a conflict" "PR #16 has a merge conflict" "$out"
check "and the log says the fetch failed" "#16: counted as a conflict, could not fetch it" "$out"
git remote set-url origin "$work/origin.git"
check "once it can be tried again, the log corrects it" "#16: GitHub reports a conflict, git finds none" "$("$script" 2>/dev/null)"

sed -i 's/"headRefOid": "aaa"/"headRefOid": "aa2"/' "$GH_PRS"
sed -i 's/"headRefOid": "old"/"headRefOid": "old2"/' "$GH_PRS"
out="$("$script")"
check "another stuck draft head alerts once again" "PR #9 stuck as a draft" "$out"
check "a new commit that is green again is sent again" "PR #1 tested" "$out"

jq 'map(if .number == 7 then .isDraft = false else . end)' "$GH_PRS" >"$work/ready"
mv "$work/ready" "$GH_PRS"
check "leaving draft alerts even without another push" "PR #7 tested" "$("$script")"

export TESTED_AT
TESTED_AT=$(date -u +%FT%TZ)
check "retesting the same head clears the check alert" "PR #10 tested" "$("$script")"

unset PR_ALERTS_NTFY_URL
rm -rf "$work/state"
: >"$work/curl.log"
out="$("$script")"
check "without a topic it says what it didn't send" "no ntfy topic" "$out"
check "a log-only owner alert also names the step" "Pair the pen — requires Bluetooth hardware." "$out"
check "without a topic nothing is sent" "0" "$(grep -c . "$work/curl.log" || true)"

out="$("$script" setup)"
check "setup makes a topic" "Topic: ai-projects-" "$out"
check "setup keeps the topic private to the user" "600" "$(stat -c %a "$work/home/.config/ai-projects/ntfy-url")"
topic="$(cat "$work/home/.config/ai-projects/ntfy-url")"
"$script" setup >/dev/null
check "setup keeps an existing topic" "$topic" "$(cat "$work/home/.config/ai-projects/ntfy-url")"
check "gh pr list passes --limit 200" "--limit 200" "$(cat "$work/gh.log")"

help_out="$("$script" --help)"
check "--help prints Usage:" "Usage: scripts/pr-alerts.sh" "$help_out"
check "--help includes setup" "setup" "$help_out"
check "--help includes test" "test" "$help_out"
check "--help includes send" "send <title>" "$help_out"

if ((failures > 0)); then
  echo "$failures check(s) failed"
  exit 1
fi
echo "all checks passed"
