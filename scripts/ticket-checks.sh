#!/usr/bin/env bash
# Shared by auto-merge and pr-alerts. Both callers enable pipefail so partial API reads fail.
head_time() {
  gh api "repos/{owner}/{repo}/commits/$1" | jq -er '.commit.committer.date | fromdateiso8601'
}

# Call only when app-tested is currently present. An old label survives a push, so
# require a fresh application on this PR after the exact head's committer date.
app_tested() { # <PR number> <head SHA>
  local committed
  committed=$(head_time "$2") || return 1
  gh api --paginate "repos/{owner}/{repo}/issues/$1/events?per_page=100" |
    jq -es --argjson committed "$committed" '
      [ .[][] | select(.event == "labeled" and (.label.name | ascii_downcase) == "app-tested")
        | .created_at | fromdateiso8601 ] | max > $committed' >/dev/null
}
