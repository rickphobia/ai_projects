#!/usr/bin/env bash
# Merges the ticket PRs of projects selected by the timer, once each is ready:
# green ci-gate, fresh app-tested, mergeable, out of draft and no needs-owner. A ticket PR is one whose branch is
# <project>/<NN>-..., as next-tickets.sh names them; spec, docs and repo PRs are never merged here.
# The repo is public, so it only merges a PR opened from a branch of this repo (not a fork) by an
# allowed author, whose every changed file (and every file it renames from) is inside
# projects/<project>/. A PR it can't read all of that for (no author, a file list GitHub cut
# short) is left for the lead session, never guessed at.
# One outside file may change too: scripts/lint-baseline.json, when the PR only lowers or removes
# its own project's limits there, as the lint ratchet asks after a long file gets shorter.
# after-merge.sh runs it every 5 minutes, before stopping sessions and starting the next tickets,
# so one pass merges a PR and starts the tickets it unblocks.
#
# It merges the exact commit whose checks it read (--match-head-commit), so a push that lands
# between the read and the merge makes the merge fail instead of merging untested code. The command
# names the repo too: a guard on the home server refuses any other form. Each merge is pushed to the
# owner's phone through pr-alerts.sh.
#
# Usage: scripts/auto-merge.sh <project>...
#
# Settings (environment variables, all optional):
#   AUTO_MERGE_ALERTS   the pr-alerts.sh to send through (default: the one beside this script)
#   ALLOWED_PR_AUTHORS  the GitHub logins whose PRs it may merge, separated by spaces or commas
#                       (only when unset: the account gh is signed in as. Set but naming no login,
#                       or unset while gh can't say, nothing merges)
# Capability checked by the installed timer before it can pass us projects.
# after-merge: needs-owner app-tested check-suites
set -euo pipefail
# shellcheck source=scripts/ticket-checks.sh
source "$(dirname "$0")/ticket-checks.sh"

alerts="${AUTO_MERGE_ALERTS:-$(cd "$(dirname "$0")" && pwd)/pr-alerts.sh}"

readonly baseline=scripts/lint-baseline.json

usage() {
  sed -n 's/^# \(Usage: .*\)/\1/p' "$0"
  exit "${1:-0}"
}

# jq: whether a path is inside projects/<p>/, with no "", "." or ".." part that could lead out.
# shellcheck disable=SC2016 # $p is jq's variable, not the shell's
inside_project='def inside($p):
  type == "string" and startswith("projects/\($p)/")
  and (split("/") | all(. != "" and . != "." and . != ".."));'

# Prints "<number>\t<head sha>\t<project>\t<changed files>\t<outside>\t<title>\t<url>" for each open,
# ready ticket PR of the given projects that may be safe to merge unreviewed: not from a fork, by an
# allowed author, and changing only files inside its project. <outside> is "none", or "baseline"
# when it also changes the lint baseline on its way to main, which main() still has to check. A PR still running CI, or whose merge state GitHub hasn't
# worked out yet, prints nothing until a later pass. gh lists at most 100 files of a PR, so a PR
# whose list is shorter than its changed-file count, or at that cap, is left as not fully read.
ready_prs() { # ready_prs <allowed logins, one per line> <project>...
  local authors=$1
  shift
  gh pr list --state open --limit 200 \
    --json number,title,url,headRefName,headRefOid,isDraft,labels,mergeable,statusCheckRollup,isCrossRepository,author,files,changedFiles,baseRefName |
    jq -r --arg authors "$authors" --arg baseline "$baseline" --args "$inside_project $(ticket_filters)"'
      ($ARGS.positional) as $projects
      | .[]
      | select(.isDraft == false)
      | select(complete_labels and (labeled("needs-owner") | not) and labeled("app-tested"))
      | select(.headRefName | test("^[a-z0-9-]+/[0-9]+-"))
      | (.headRefName | split("/")[0]) as $project
      | select($projects | index($project))
      | select(trusted($authors))
      | select(.files | type == "array" and length > 0 and length < 100)
      | select((.files | length) == .changedFiles)
      | select(all(.files[]; type == "object" and (.path | inside($project) or . == $baseline)))
      | (if any(.files[]; .path == $baseline) then "baseline" else "none" end) as $outside
      | select($outside == "none" or .baseRefName == "main")
      | ([.statusCheckRollup[]? | select(.name == "ci-gate")] | last) as $gate
      | select($gate != null and $gate.status == "COMPLETED" and $gate.conclusion == "SUCCESS")
      | select(.mergeable == "MERGEABLE")
      | [.number, .headRefOid, $project, .changedFiles, $outside, .title, .url] | @tsv' "$@"
}

# Succeeds when GitHub's REST list of PR N's files has one row per changed file, and every path,
# and every path a file was renamed or copied from, is inside projects/<project>/. gh pr list shows
# a renamed file under its new path only, so a file moved in from scripts/ would otherwise look
# like the project's own. A row that isn't a file, a rename without its old path, or a status
# GitHub doesn't document fails. So does a failed read: the PR waits for the next pass.
# With <outside> "baseline", the lint baseline may be among them, edited in place.
renames_inside() { # renames_inside <number> <project> <changed files> <outside>
  gh api --paginate "repos/{owner}/{repo}/pulls/$1/files?per_page=100" |
    jq -e -s --arg p "$2" --argjson count "$3" --arg outside "$4" --arg baseline "$baseline" "$inside_project"'
      (add // []) as $files
      | ($files | length > 0 and length == $count)
        and all($files[];
          type == "object"
          and if $outside == "baseline" and .filename == $baseline
              then .status == "modified" and .previous_filename == null
              else (.status | IN("added", "removed", "modified", "renamed", "copied", "changed", "unchanged"))
                and (.filename | inside($p))
                and if .status == "renamed" or .status == "copied" then (.previous_filename | inside($p))
                    else (.previous_filename == null or (.previous_filename | inside($p))) end
              end)' \
      >/dev/null
}

# Prints the lint baseline at a commit as one line of JSON. Fails unless it is a plain file (read
# through the commit's tree, because GitHub's contents API follows a symlink) holding exactly the
# sections and whole numbers, 0 or more, that lint-ratchet.py takes.
baseline_at() { # baseline_at <commit>
  local blob
  blob=$(gh api "repos/{owner}/{repo}/git/trees/$1:${baseline%/*}" | jq -er --arg name "${baseline##*/}" '
    [.tree[] | select(.path == $name)]
    | if length == 1 and .[0].type == "blob" and .[0].mode == "100644" then .[0].sha
      else error("not a plain file") end') || return 1
  gh api -H "Accept: application/vnd.github.raw+json" "repos/{owner}/{repo}/git/blobs/$blob" |
    jq -ecs '
      if length == 1 and (.[0] | type == "object"
          and keys == ["long_files", "long_markdown_lines", "switch_offs"]
          and all(.[]; type == "object" and all(.[]; type == "number" and . >= 0 and . == floor)))
      then .[0] else error("not a lint baseline") end'
}

# Succeeds when, from the commit the PR branched off to its head, the lint baseline changes only in
# this project's entries, each lowered or removed. Adding or deleting an entry of 0 fails too: it
# lowers nothing, and a normal ratchet run never does it. Otherwise prints why not and fails.
only_lowers_baseline() { # only_lowers_baseline <head sha> <project>
  local fork before after verdict
  if ! fork=$(gh api "repos/{owner}/{repo}/compare/main...$1?per_page=1" |
    jq -er '.merge_base_commit.sha | strings | select(test("^[0-9a-f]{40}$"))'); then
    echo "couldn't read where it branched off main"
    return 1
  fi
  if ! before=$(baseline_at "$fork") || ! after=$(baseline_at "$1"); then
    echo "$baseline couldn't be read, or isn't valid, at its head or where it branched off main"
    return 1
  fi
  verdict=$(printf '%s\n' "$before" "$after" | jq -rs --arg p "$2" "$inside_project"'
    .[0] as $before | .[1] as $after
    | [ ($before | keys[]) as $section
        | ($before[$section] + $after[$section] | keys[]) as $file
        | {file: $file, old: $before[$section][$file], new: $after[$section][$file]}
        | select(.old != .new) ]
    | if length == 0 then "changes no entry"
      else first(.[]
        | if .file | inside($p) | not then "changes \(.file | tojson), outside projects/\($p)/"
          elif .old == null then "adds \(.file | tojson)"
          elif .new != null and .new > .old then "raises \(.file | tojson)"
          elif .new == null and .old == 0 then "deletes \(.file | tojson), already at 0"
          else empty end) // "ok" end') || verdict="couldn't be compared"
  [[ $verdict == ok ]] && return
  echo "$baseline: it $verdict"
  return 1
}

main() {
  case ${1:-} in
    "" | -h | --help) usage "$([[ -z ${1:-} ]] && echo 1 || echo 0)" ;;
  esac
  local authors repo
  if ! authors=$(allowed_authors); then
    echo "auto-merge: merging nothing: $authors"
    return 1
  fi
  if ! repo=$(gh repo view --json nameWithOwner --jq .nameWithOwner) ||
    [[ ! $repo =~ ^[A-Za-z0-9][A-Za-z0-9-]*/[A-Za-z0-9._-]+$ ]]; then
    echo "auto-merge: merging nothing: gh could not name this repo as owner/name (it said '$repo')"
    return 1
  fi
  local number sha project changed outside title url reason failed=0
  while IFS=$'\t' read -r number sha project changed outside title url; do
    if ! app_tested "$number" "$sha"; then
      echo "auto-merge: left #$number. Cannot verify app-tested after $sha."
      continue
    fi
    if ! renames_inside "$number" "$project" "$changed" "$outside"; then
      echo "auto-merge: left #$number ($title): it moves a file in from outside projects/$project/, or its full file list couldn't be read"
      continue
    fi
    if [[ $outside != none ]] && ! reason=$(only_lowers_baseline "$sha" "$project"); then
      echo "auto-merge: left #$number ($title): $reason"
      continue
    fi
    if gh pr merge "$number" -R "$repo" --merge --match-head-commit "$sha" >/dev/null; then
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
