#!/usr/bin/env bash
# Tests how scripts/previews.sh writes a preview link into a PR body and which PRs a sync builds.
# It sources the script, so no command runs and nothing touches GitHub or systemd.
# Run: scripts/tests/previews.test.sh
set -euo pipefail

here="$(cd "$(dirname "$0")/.." && pwd)"
# shellcheck source=scripts/previews.sh
source "$here/previews.sh"
failures=0
url="https://box.tailnet.ts.net:9088/"
link="▶ Try this version: $url"

check() { # check <description> <expected> <actual>
  if [[ $3 == "$2" ]]; then
    printf 'ok   %s\n' "$1"
  else
    printf 'FAIL %s\n--- expected\n%s\n--- got\n%s\n' "$1" "$2" "$3"
    failures=$((failures + 1))
  fi
}

contains() { # contains <description> <expected substring> <actual>
  if [[ $3 == *"$2"* ]]; then
    printf 'ok   %s\n' "$1"
  else
    printf 'FAIL %s\n--- expected to find\n%s\n--- got\n%s\n' "$1" "$2" "$3"
    failures=$((failures + 1))
  fi
}

check "replaces the session's placeholder line" \
  "$(printf 'Ticket: t.md\n%s\n\n## Summary' "$link")" \
  "$(printf 'Ticket: t.md\n▶ No Artifact preview (index.wasm is 39.5 MB): try it with scripts/try-pr.sh 88\n\n## Summary' | body_with_link "$url")"

check "replaces an older link" \
  "$(printf 'Ticket: t.md\n%s\n\nText' "$link")" \
  "$(printf 'Ticket: t.md\n▶ Try this version: https://old.example/\n\nText' | body_with_link "$url")"

check "goes after the Ticket line when there is no preview line" \
  "$(printf 'Ticket: t.md\n%s\n\n## Summary' "$link")" \
  "$(printf 'Ticket: t.md\n\n## Summary' | body_with_link "$url")"

check "goes at the top, followed by a blank line, when there is no Ticket line" \
  "$(printf '%s\n\n## Summary\nText' "$link")" \
  "$(printf '## Summary\nText' | body_with_link "$url")"

check "an empty body gets just the link" \
  "$link" \
  "$(printf '' | body_with_link "$url")"

check "running it twice changes nothing more" \
  "$(printf 'Ticket: t.md\n%s\n\n## Summary' "$link")" \
  "$(printf 'Ticket: t.md\n\n## Summary' | body_with_link "$url" | body_with_link "$url")"

check "only the first preview line is replaced" \
  "$(printf '%s\n\n▶ quoted later in the body' "$link")" \
  "$(printf '▶ No Artifact preview\n\n▶ quoted later in the body' | body_with_link "$url")"

# A fake gh that behaves like gh 2.45 on the home server: `gh pr edit` fails on the Projects (classic)
# sunset, `gh api` works. It records the body the PR would get in a file: link_preview pipes into
# gh, so gh runs in a subshell.
sent=$(mktemp)
trap 'rm -f "$sent"' EXIT
gh() {
  case "$1 $2" in
    "pr view") echo "Ticket: t.md" ;;
    "pr edit") echo "GraphQL: Projects (classic) is being deprecated" >&2; return 1 ;;
    "api -X") [[ $3 == PATCH && $4 == "repos/{owner}/{repo}/pulls/88" && $5 == -F && $6 == body=@- ]] || return 1
      cat >"$sent" ;;
    *) return 1 ;;
  esac
}
link_preview 88 "$url" >/dev/null 2>&1 || true
check "writes the link through the REST API, which old gh versions can still edit" \
  "$(printf 'Ticket: t.md\n%s' "$link")" \
  "$(cat "$sent")"
unset -f gh

# A fake curl that answers from try number $answer_from on, counting tries in a file (curl runs
# in the subshells the checks capture), and a fake systemctl reporting the preview's state.
tries=$(mktemp)
trap 'rm -f "$sent" "$tries"' EXIT
curl() {
  local n
  n=$(($(cat "$tries") + 1))
  echo "$n" >"$tries"
  ((n >= answer_from))
}
# shellcheck disable=SC2317 # called by unit_state in the sourced script
ctl() { echo "$preview_state"; }
poll_seconds=0
waited() { # waited <N> <seconds>: runs wait_for_preview and says how it ended
  echo 0 >"$tries"
  if wait_for_preview "$1" "$2"; then echo "ready after $(cat "$tries") tries"; else echo "gave up after $(cat "$tries") tries"; fi
}

preview_state=active answer_from=3
check "waits for a just-started preview until it answers" "ready after 3 tries" "$(waited 88 60)"
preview_state=active answer_from=999
check "gives up once the wait is over, so the next sync tries again" "gave up after 1 tries" "$(waited 88 0)"
preview_state=failed answer_from=999
check "stops waiting as soon as the preview's build or server fails" "gave up after 1 tries" "$(waited 88 60)"
unset -f curl ctl waited

# A sync with fakes for gh, systemd and the build: a fake gh listing open PRs with a green ci-gate,
# a fake try-pr.sh that builds project alpha, a fake systemctl, and a systemd-run that only records
# what it would start. `gh api user` answers with $gh_login, or fails when it is empty, as when gh
# is signed out.
work=$(mktemp -d)
trap 'rm -f "$sent" "$tries"; rm -rf "$work"' EXIT
# head_of <N>: the made-up head commit of PR N, a full SHA (2121…21 for PR 21).
head_of() { local h; h=$(printf "$1%.0s" {1..20}); echo "${h:0:40}"; }
pr() { # pr <number> <author login> <changed file>: a PR from a branch of this repo
  jq -n --argjson n "$1" --arg a "$2" --arg f "$3" --arg h "$(head_of "$1")" '{
    number: $n, title: "PR \($n)", headRefOid: $h, isCrossRepository: false,
    author: {login: $a, is_bot: false}, files: [{path: $f}], changedFiles: 1,
    statusCheckRollup: [{name: "ci-gate", status: "COMPLETED", conclusion: "SUCCESS"}]}'
}
{
  pr 21 owner-login projects/alpha/main.ts
  pr 22 owner-login projects/alpha/main.ts | jq '.isCrossRepository = true'
  pr 23 stranger projects/alpha/main.ts
  pr 24 owner-login scripts/previews.sh
  pr 25 owner-login projects/alpha/main.ts | jq '.author = null'
  pr 26 owner-login projects/alpha/main.ts | jq 'del(.isCrossRepository)'
  pr 27 owner-login projects/alpha/main.ts | jq '.files += [{path: "scripts/previews.sh"}] | .changedFiles = 2'
  pr 29 owner-login projects/alpha/main.ts | jq '.files = [range(100) | {path: "projects/alpha/f\(.).ts"}] | .changedFiles = 150'
  pr 30 owner-login projects/alpha/main.ts | jq '.author = []'
  pr 31 owner-login projects/alpha/main.ts | jq '.files = [{path: "projects/alpha/../../scripts/x.sh"}]'
  pr 32 owner-login projects/alpha/main.ts | jq '.headRefOid = "sha32"'
} | jq -s . >"$work/prs.json"
mkdir -p "$work/state"
printf '#!/usr/bin/env bash\necho alpha\n' >"$work/state/try-pr.sh"
chmod +x "$work/state/try-pr.sh"
repo=$work state=$work/state
# shellcheck disable=SC2317 # called by the sourced script's functions
gh() {
  echo "gh $*" >>"$work/gh.log"
  case "$1 $2" in
    "pr list") cat "$work/prs.json" ;;
    "api user") [[ -n $gh_login ]] && echo "$gh_login" ;;
    *) return 1 ;;
  esac
}
# shellcheck disable=SC2317
refresh_scripts() { :; }
# Every try-pr unit was started for its PR's head commit and is in state $unit_active; the units
# that exist are those of the PRs in $units. It logs what it is asked to stop.
# shellcheck disable=SC2317
ctl() {
  local unit=${*: -1} n
  n=${unit#try-pr-}
  n=${n%.service}
  case "$1 ${2:-} ${3:-}" in
    "show -p ActiveState") echo "$unit_active" ;;
    "show -p Description") echo "try-pr $n $(head_of "$n")" ;;
    "stop "*) echo "stop $unit" >>"$work/ctl.log" ;;
    "list-units "*) for n in $units; do echo "try-pr-$n.service loaded active running try-pr $n"; done ;;
  esac
}
unit_active=inactive units=""
# shellcheck disable=SC2317
preview_host() { :; }
# shellcheck disable=SC2317
systemd-run() { printf '%s\n' "$@" >>"$work/run-args"; }
built() { # built <ALLOWED_PR_AUTHORS, or - for unset> <gh login>: runs a sync, prints the PRs it started
  rm -f "$work/run-args" "$work/gh.log" "$work/ctl.log"
  touch "$work/run-args" "$work/ctl.log"
  (
    if [[ $1 == - ]]; then unset ALLOWED_PR_AUTHORS; else export ALLOWED_PR_AUTHORS=$1; fi
    gh_login=$2 cmd_sync
  ) >"$work/out" 2>&1 || true
  sed -n -E 's/^try-pr-([0-9]+)$/#\1/p' "$work/run-args" | paste -sd ' '
}

check "a sync builds only its own PRs from this repo inside one project: not a fork's, a stranger's, one that also edits scripts/, or ones GitHub left facts out of" \
  "#21" "$(built - owner-login)"
contains "it starts try-pr.sh with the commit and project it approved, so try-pr.sh needn't ask GitHub" \
  "$(printf '%s\n' 21 --port 9021 --commit "$(head_of 21)" --project alpha)" "$(cat "$work/run-args")"
check "the PR's systemd unit gets no allow list: try-pr.sh needs none" "0" "$(grep -c ALLOWED_PR_AUTHORS "$work/run-args" || true)"
check "PRs are listed past gh's default of 30" "1" "$(grep -c -- '--limit 200' "$work/gh.log")"
check "the allow list names the authors, in any case, without asking gh who it is" \
  "#21" "$(built "someone-else, Owner-Login" "")"
check "with an allow list set, gh's own account isn't allowed unless listed" "" "$(built someone-else owner-login)"
check "when nobody can be allowed, nothing is built" "" "$(built - "")"
check "... and it says why" \
  "previews: building nothing: ALLOWED_PR_AUTHORS is not set and gh could not say which account it is signed in as" \
  "$(cat "$work/out")"

unit_active=failed
check "a preview whose build failed (with exit 75 or any other code) isn't started again for the same commit" \
  "" "$(built - owner-login)"
unit_active=active
check "a running preview for the PR's head commit is left running" "" "$(built - owner-login)"
unit_active=inactive

check "an allow list that is set but names no login builds nothing" "" "$(built ", ," owner-login)"
contains "... and says why, without falling back to gh's account" \
  "previews: building nothing: ALLOWED_PR_AUTHORS is set but names no login" "$(cat "$work/out")"

# A PR left out by the checks is only not started: its running preview and its state are kept.
units="21 23"
built - owner-login >/dev/null
check "a running preview of a PR the checks leave out isn't stopped by them" "" "$(grep 'try-pr-23' "$work/ctl.log" || true)"
head_of 21 >"$work/state/stopped-21"
built someone-else owner-login >/dev/null
check "a stop marker survives a sync that leaves the PR out" "$(head_of 21)" "$(cat "$work/state/stopped-21" 2>/dev/null)"
units=""
check "... so when the PR is checked in again on the same commit, it stays stopped" "" "$(built - owner-login)"
rm "$work/state/stopped-21"

listed=$( (unset ALLOWED_PR_AUTHORS; gh_login=owner-login cmd_list) 2>&1)
contains "list still shows a PR by an author not on the list, and why it isn't previewed" \
  "#23   success  PR 23
      not previewed: it was opened by stranger, who is not an allowed author" "$listed"
contains "list still shows a fork's PR, and why it isn't previewed" "not previewed: it comes from a fork" "$listed"
contains "list says when a PR changes files outside its project" \
  "#27   success  PR 27
      not previewed: it changes files outside projects/alpha/" "$listed"
contains "list says when GitHub's file list is cut short" "#29   success  PR 29
      not previewed: GitHub did not list all its files" "$listed"
contains "list says when the author isn't a GitHub account object" "#30   success  PR 30
      not previewed: GitHub did not say who opened it" "$listed"
contains "list says when a path has a '..'" "#31   success  PR 31
      not previewed: it changes files outside projects/alpha/" "$listed"
contains "list says when GitHub gives no head commit" "#32   success  PR 32
      not previewed: GitHub did not give its head commit" "$listed"
contains "list shows an allowed PR as usual" "#21   success  PR 21
      starts within a minute" "$listed"
unset -f gh refresh_scripts ctl preview_host systemd-run

help=$("$(cd "$(dirname "$0")/.." && pwd)/previews.sh" --help)
check "help starts at the usage line" "Usage: scripts/previews.sh <command>" "$(head -1 <<<"$help")"
check "help ends at the last command" "  stop N     stop PR N's preview until its next push" "$(tail -1 <<<"$help")"

# Its checkout: the main one of the repo it is in, also from a worktree; outside a repo, with
# PREVIEWS_REPO unset, a command stops with a clear message instead of guessing a folder.
git init -q -b main "$work/main"
git -C "$work/main" -c user.name=t -c user.email=t@t commit -q --allow-empty -m seed
git -C "$work/main" worktree add -q "$work/main-wt"
mkdir -p "$work/outside"
# Sourced with $0 inside the worktree, as if the script were run from there.
# shellcheck disable=SC2016 # $1 and $repo belong to the inner shell
check "from a worktree, the default checkout is the main one" "$work/main" \
  "$(env -u PREVIEWS_REPO bash -c 'source "$1" && echo "$repo"' "$work/main-wt/x" "$here/previews.sh")"
cp "$here/previews.sh" "$work/outside/previews.sh"
contains "outside a checkout with PREVIEWS_REPO unset, a command says what to set" "set PREVIEWS_REPO" \
  "$(env -u PREVIEWS_REPO "$work/outside/previews.sh" list 2>&1 || true)"

if ((failures > 0)); then
  printf '%d failed\n' "$failures"
  exit 1
fi
echo "all passed"
