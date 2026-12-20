#!/usr/bin/env bash
# Merges the ticket PRs of projects selected by the timer, once each is ready:
# green ci-gate, fresh app-tested, mergeable, out of draft and no needs-owner. A ticket PR is one whose branch is
# <project>/<NN>-..., as next-tickets.sh names them; spec, docs and repo PRs are never merged here.
# The repo is public, so it only merges a PR opened from a branch of this repo (not a fork) by an
# allowed author, whose every changed file (and every file it renames from) is inside
# projects/<project>/. A PR it can't read all of that for (no author, a file list GitHub cut
# short) is left for the owner, never guessed at.
# after-merge.sh runs it every 5 minutes, before stopping sessions and starting the next tickets,
# so one pass merges a PR and starts the tickets it unblocks.
#
# It merges the exact commit whose checks it read (--match-head-commit), so a push that lands
# between the read and the merge makes the merge fail instead of merging untested code. Each merge
# is pushed to the owner's phone through pr-alerts.sh.
#
# Usage: scripts/auto-merge.sh <project>...
#
# Settings (environment variables, all optional):
#   AUTO_MERGE_ALERTS   the pr-alerts.sh to send through (default: the one beside this script)
#   ALLOWED_PR_AUTHORS  the GitHub logins whose PRs it may merge, separated by spaces or commas
#                       (only when unset: the account gh is signed in as. Set but naming no login,
#                       or unset while gh can't say, nothing merges)
# Capability checked by the installed timer before it can pass us projects.
# after-merge: needs-owner app-tested
set -euo pipefail
# shellcheck source=scripts/ticket-checks.sh
source "$(dirname "$0")/ticket-checks.sh"

alerts="${AUTO_MERGE_ALERTS:-$(cd "$(dirname "$0")" && pwd)/pr-alerts.sh}"

usage() {
  sed -n '16p' "$0" | sed 's/^# \{0,1\}//'
  exit "${1:-0}"
}

# Prints the GitHub logins whose PRs may be merged, in lower case, one per line: ALLOWED_PR_AUTHORS
# when it is set, or else the account gh is signed in as. When that gives no login (set but empty,
# or gh can't say) it prints why and fails, so the caller merges nothing rather than guess.
allowed_authors() {
  local -a given=() logins=()
  local login
  if [[ -n ${ALLOWED_PR_AUTHORS+set} ]]; then
    IFS=$', \t\n' read -r -d '' -a given <<<"$ALLOWED_PR_AUTHORS" || true
    for login in "${given[@]}"; do
      [[ -z $login ]] || logins+=("$login")
    done
    if ((${#logins[@]} == 0)); then
      echo "ALLOWED_PR_AUTHORS is set but names no login"
      return 1
    fi
  else
    login=$(gh api user --jq .login 2>/dev/null) || login=""
    if [[ -z $login ]]; then
      echo "ALLOWED_PR_AUTHORS is not set and gh could not say which account it is signed in as"
      return 1
    fi
    logins=("$login")
  fi
  for login in "${logins[@]}"; do
    if [[ ! $login =~ ^[A-Za-z0-9-]+$ ]]; then
      echo "not a GitHub login: '$login' (ALLOWED_PR_AUTHORS takes logins separated by spaces or commas)"
      return 1
    fi
    printf '%s\n' "${login,,}"
  done
}

# jq: whether a path is inside projects/<p>/, with no "", "." or ".." part that could lead out.
# shellcheck disable=SC2016 # $p is jq's variable, not the shell's
inside_project='def inside($p):
  type == "string" and startswith("projects/\($p)/")
  and (split("/") | all(. != "" and . != "." and . != ".."));'

# Prints "<number>\t<head sha>\t<project>\t<changed files>\t<title>\t<url>" for each open, ready ticket PR of the
# given projects that is safe to merge unreviewed: not from a fork, by an allowed author, and
# changing only files inside its project. A PR still running CI, or whose merge state GitHub hasn't
# worked out yet, prints nothing until a later pass. gh lists at most 100 files of a PR, so a PR
# whose list is shorter than its changed-file count, or at that cap, is left as not fully read.
ready_prs() { # ready_prs <allowed logins, one per line> <project>...
  local authors=$1
  shift
  gh pr list --state open --limit 200 \
    --json number,title,url,headRefName,headRefOid,isDraft,labels,mergeable,statusCheckRollup,isCrossRepository,author,files,changedFiles |
    jq -r --arg authors "$authors" --args "$inside_project"'
      ($ARGS.positional) as $projects
      | ($authors | split("\n") | map(select(. != ""))) as $allowed
      | .[]
      | select(.isDraft == false)
      | select(.labels | type == "array" and length < 100
          and all(.[]; type == "object" and (.name | type == "string" and ascii_downcase != "needs-owner")))
      | select(any(.labels[]; (.name | ascii_downcase) == "app-tested"))
      | select(.headRefName | test("^[a-z0-9-]+/[0-9]+-"))
      | (.headRefName | split("/")[0]) as $project
      | select($projects | index($project))
      | select(.isCrossRepository == false)
      | select(.author.login? | type == "string" and (ascii_downcase as $a | $allowed | any(. == $a)))
      | select(.files | type == "array" and length > 0 and length < 100)
      | select((.files | length) == .changedFiles)
      | select(all(.files[]; type == "object" and (.path | inside($project))))
      | ([.statusCheckRollup[]? | select(.name == "ci-gate")] | last) as $gate
      | select($gate != null and $gate.status == "COMPLETED" and $gate.conclusion == "SUCCESS")
      | select(.mergeable == "MERGEABLE")
      | [.number, .headRefOid, $project, .changedFiles, .title, .url] | @tsv' "$@"
}

# Succeeds when GitHub's REST list of PR N's files has one row per changed file, and every path,
# and every path a file was renamed or copied from, is inside projects/<project>/. gh pr list shows
# a renamed file under its new path only, so a file moved in from scripts/ would otherwise look
# like the project's own. A row that isn't a file, a rename without its old path, or a status
# GitHub doesn't document fails. So does a failed read: the PR waits for the next pass.
renames_inside() { # renames_inside <number> <project> <changed files>
  gh api --paginate "repos/{owner}/{repo}/pulls/$1/files?per_page=100" |
    jq -e -s --arg p "$2" --argjson count "$3" "$inside_project"'
      (add // []) as $files
      | ($files | length > 0 and length == $count)
        and all($files[];
          type == "object"
          and (.status | IN("added", "removed", "modified", "renamed", "copied", "changed", "unchanged"))
          and (.filename | inside($p))
          and if .status == "renamed" or .status == "copied" then (.previous_filename | inside($p))
              else (.previous_filename == null or (.previous_filename | inside($p))) end)' \
      >/dev/null
}

main() {
  case ${1:-} in
    "" | -h | --help) usage "$([[ -z ${1:-} ]] && echo 1 || echo 0)" ;;
  esac
  local authors
  if ! authors=$(allowed_authors); then
    echo "auto-merge: merging nothing: $authors"
    return 1
  fi
  local number sha project changed title url failed=0
  while IFS=$'\t' read -r number sha project changed title url; do
    if ! app_tested "$number" "$sha"; then
      echo "auto-merge: left #$number. Cannot verify app-tested after $sha."
      continue
    fi
    if ! renames_inside "$number" "$project" "$changed"; then
      echo "auto-merge: left #$number ($title): it moves a file in from outside projects/$project/, or its full file list couldn't be read"
      continue
    fi
    if gh pr merge "$number" --merge --match-head-commit "$sha" >/dev/null; then
      echo "auto-merge: merged #$number ($title)"
      "$alerts" send "PR #$number merged by itself" "$title" "$url" ||
        echo "auto-merge: couldn't send the alert for #$number"
    else
      echo "auto-merge: couldn't merge #$number ($title)"
      failed=1
    fi
  done < <(ready_prs "$authors" "$@")
  return "$failed"
}

main "$@"
