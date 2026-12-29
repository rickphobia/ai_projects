#!/usr/bin/env bash
# Merges the ticket PRs of projects selected by the timer, once each is ready:
# green ci-gate, fresh app-tested, mergeable, out of draft and no needs-owner. A ticket PR is one whose branch is
# <project>/<NN>-..., as next-tickets.sh names them; spec, docs and repo PRs are never merged here.
# The repo is public, so it only merges a PR opened from a branch of this repo (not a fork) by an
# allowed author. Changed files and rename or copy sources must be under projects/<project>/
# or, for RickNotes, .agents/skills/verify-ricknotes/features/. A PR to main may also edit
# scripts/lint-baseline.json to lower or remove its own project's limits.
# Once the readiness gates pass, the log explains any rejection, including incomplete file lists.
# after-merge.sh runs it every 5 minutes, before stopping sessions, so one pass merges a PR and
# stops its session.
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

# The guide exception applies to PR paths only. Baseline entries still use inside().
# shellcheck disable=SC2016
pr_paths="$inside_project"'
def own($p):
  inside($p) or ($p == "ricknotes" and type == "string"
    and startswith(".agents/skills/verify-ricknotes/features/")
    and (split("/") | all(. != "" and . != "." and . != "..")));
def outside_reason($p):
  "it also changes \(.[0] | tojson), outside projects/\($p)/"
  + (if length > 1 then " and \(length - 1) more" else "" end);'

# Only candidates for further checks go to stdout. Log rejected PRs on stderr, so they
# cannot enter the merge loop. gh caps its list at 100, even when more files changed.
ready_prs() { # ready_prs <allowed logins, one per line> <project>...
  local authors=$1
  shift
  gh pr list --state open --limit 200 \
    --json number,title,url,headRefName,headRefOid,isDraft,labels,mergeable,statusCheckRollup,isCrossRepository,author,files,changedFiles,baseRefName |
    jq -r --arg authors "$authors" --arg baseline "$baseline" --args "$pr_paths $(ticket_filters)"'
      def rejection($p):
        if .isCrossRepository == true then "it comes from a fork"
        elif .isCrossRepository != false then "GitHub did not report fork status"
        elif (.author | type != "object") or (.author.login | type != "string" or length == 0)
          then "the author is missing"
        elif trusted($authors) | not then "the author is not allowed"
        elif (.files | type != "array" or length == 0) then "the file list is missing or empty"
        elif (.files | length >= 100) then "the file list reaches the 100-file cap"
        elif (.files | length) != .changedFiles then "the file list is incomplete"
        elif any(.files[]; type != "object" or (.path | type != "string")) then "invalid file list"
        elif any((.number, .headRefOid, .url); . == null or . == "") then "incomplete PR data"
        else [.files[].path | select(own($p) or . == $baseline | not)] as $bad
          | if ($bad | length) > 0 then $bad | outside_reason($p)
            elif any(.files[]; .path == $baseline) and .baseRefName != "main"
              then "a change to \($baseline) must target main"
            else null end
        end;
      ($ARGS.positional) as $projects
      | .[]
      | select(.isDraft == false)
      | select(complete_labels and (labeled("needs-owner") | not) and labeled("app-tested"))
      | select(.headRefName | test("^[a-z0-9-]+/[0-9]+-"))
      | (.headRefName | split("/")[0]) as $project
      | select($projects | index($project))
      | ([.statusCheckRollup[]? | select(.name == "ci-gate")] | last) as $gate
      | select($gate != null and $gate.status == "COMPLETED" and $gate.conclusion == "SUCCESS")
      | select(.mergeable == "MERGEABLE")
      | (.title | if type == "string" and length > 0 then . else "(untitled)" end) as $title
      | rejection($project) as $reason
      | if $reason then
          "auto-merge: left #\(.number) (\([$title] | @tsv)): \($reason)\n" | stderr | empty
        else
          (if any(.files[]; .path == $baseline) then "baseline" else "none" end) as $outside
          | [.number, .headRefOid, $project, .changedFiles, $outside, $title, .url]
          | @tsv
        end' "$@"
}

# REST also lists the original paths of renames and copies. Check both ends and allow
# the baseline only as an in-place edit. Print a reason and fail on any unsafe or unreadable row.
renames_inside() { # renames_inside <number> <project> <changed files> <outside>
  local verdict
  if ! verdict=$(gh api --paginate "repos/{owner}/{repo}/pulls/$1/files?per_page=100" |
    jq -ers --arg p "$2" --argjson count "$3" --arg outside "$4" --arg baseline "$baseline" "$pr_paths"'
      def problem:
        if type != "object" or (.filename | type != "string") then "invalid file list entry"
        elif $outside == "baseline" and .filename == $baseline then
          if .status != "modified" or .previous_filename != null then "\($baseline) must be edited in place"
          else empty end
        elif .filename | own($p) | not then [.filename] | outside_reason($p)
        elif .previous_filename != null and (.previous_filename | own($p) | not) then
          "it brings in \(.filename | tojson) from \(.previous_filename | tojson), outside projects/\($p)/"
        elif (.status == "renamed" or .status == "copied") and .previous_filename == null then
          "the file list lacks a rename or copy source"
        elif .status | IN("added","removed","modified","renamed","copied","changed","unchanged") | not then
          "unknown status in the file list"
        else empty end;
      if any(.[]; type != "array") then "invalid file list"
      else add // []
        | if length == 0 or length != $count then "the full file list has the wrong count"
          else first(.[] | problem) // "ok" end
      end' 2>/dev/null); then
    verdict="could not read the full file list"
  fi
  [[ $verdict == ok ]] && return
  printf '%s\n' "$verdict"
  return 1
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
  local candidates number sha project changed outside title url reason failed=0
  candidates=$(ready_prs "$authors" "$@") || return 1
  [[ -n $candidates ]] || return 0
  while IFS=$'\t' read -r number sha project changed outside title url; do
    if ! app_tested "$number" "$sha"; then
      echo "auto-merge: left #$number. Cannot verify app-tested after $sha."
      continue
    fi
    if ! reason=$(renames_inside "$number" "$project" "$changed" "$outside"); then
      echo "auto-merge: left #$number ($title): $reason"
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
  done <<<"$candidates"
  return "$failed"
}

main "$@"
