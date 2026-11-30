#!/usr/bin/env bash
# Merges the ticket PRs of the projects the owner switched to auto-merge, once each is ready:
# ci-gate green, no merge conflict, not a draft. A ticket PR is one whose branch is
# <project>/<NN>-..., as next-tickets.sh names them; spec, docs and repo PRs are never merged here.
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
#   AUTO_MERGE_ALERTS  the pr-alerts.sh to send through (default: the one beside this script)
set -euo pipefail

alerts="${AUTO_MERGE_ALERTS:-$(cd "$(dirname "$0")" && pwd)/pr-alerts.sh}"

usage() {
  sed -n '12p' "$0" | sed 's/^# \{0,1\}//'
  exit "${1:-0}"
}

# Prints "<number>\t<head sha>\t<title>\t<url>" for each open, ready ticket PR of the given
# projects. A PR still running CI, or whose merge state GitHub hasn't worked out yet, prints
# nothing until a later pass.
ready_prs() {
  gh pr list --state open --limit 100 \
    --json number,title,url,headRefName,headRefOid,isDraft,mergeable,statusCheckRollup |
    jq -r --args '
      ($ARGS.positional) as $projects
      | .[]
      | select(.isDraft | not)
      | select(.headRefName | test("^[a-z0-9-]+/[0-9]+-"))
      | select((.headRefName | split("/")[0]) as $p | $projects | index($p))
      | ([.statusCheckRollup[]? | select(.name == "ci-gate")] | last) as $gate
      | select($gate != null and $gate.status == "COMPLETED" and $gate.conclusion == "SUCCESS")
      | select(.mergeable == "MERGEABLE")
      | [.number, .headRefOid, .title, .url] | @tsv' "$@"
}

main() {
  case ${1:-} in
    "" | -h | --help) usage "$([[ -z ${1:-} ]] && echo 1 || echo 0)" ;;
  esac
  local number sha title url failed=0
  while IFS=$'\t' read -r number sha title url; do
    if gh pr merge "$number" --merge --match-head-commit "$sha" >/dev/null; then
      echo "auto-merge: merged #$number ($title)"
      "$alerts" send "PR #$number merged by itself" "$title" "$url" ||
        echo "auto-merge: couldn't send the alert for #$number"
    else
      echo "auto-merge: couldn't merge #$number ($title)"
      failed=1
    fi
  done < <(ready_prs "$@")
  return "$failed"
}

main "$@"
