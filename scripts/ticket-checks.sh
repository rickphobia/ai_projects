#!/usr/bin/env bash
# after-merge: needs-owner app-tested check-suites
# Ticket scripts enable pipefail so partial API reads fail.
head_time() {
  gh api "repos/{owner}/{repo}/commits/$1" | jq -er '.commit.committer.date | fromdateiso8601'
}

# jq can normalize impossible dates such as February 31. Round-trip both API times.
time_filters() {
  cat <<'JQ'
def rows: if type == "array" then .[] else error("expected an array") end;
def timestamp:
  . as $time | fromdateiso8601
  | if todateiso8601 == $time then . else error("invalid timestamp") end;
JQ
}

# GitHub creates suites on its own clock. A CI rerun can add later suites for
# the same SHA, so take the earliest time across all pages. Fail closed on gaps.
push_time() {
  local pages pushed
  if ! pages=$(gh api --paginate "repos/{owner}/{repo}/commits/$1/check-suites?per_page=100"); then
    echo "ticket-checks: $1: check suites API failed" >&2
    return 1
  fi
  if ! pushed=$(jq -ers "$(time_filters)"'
    [ .[].check_suites | rows | .created_at | timestamp ] | min // "none"' <<<"$pages" 2>/dev/null); then
    echo "ticket-checks: $1: invalid check suite time or response" >&2
    return 1
  fi
  if [[ $pushed == none ]]; then
    echo "ticket-checks: $1: no check suites yet" >&2
    return 1
  fi
  echo "$pushed"
}

# Require a current label and a fresh application after the head reached GitHub.
app_tested() { # <PR number> <head SHA>
  local pushed
  pushed=$(push_time "$2") || return 1
  gh api --paginate "repos/{owner}/{repo}/issues/$1/events?per_page=100" |
    jq -es --argjson pushed "$pushed" "$(time_filters)"'
      [ .[] | rows | select(.event == "labeled" and (.label.name | ascii_downcase) == "app-tested")
        | .created_at | timestamp ] | max > $pushed' >/dev/null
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

# Succeeds when git merges main into a PR head without a conflict, though GitHub calls the PR
# conflicting. GitHub can do that when the two have more than one merge base, which happens once a
# ticket's branch was merged into another before it reached main. Only merge-tree's exit 0 counts:
# a real conflict, a failed fetch and a commit git can't read all fail, and the last two say why on
# stderr, so the caller handles the PR as a conflict. It changes no branch and no working file.
merges_cleanly() { # merges_cleanly <PR number> <head SHA>
  local why main code=0
  # Not the caller's stdin, which holds the rest of its PR list: ssh would read it.
  if ! why=$(git fetch -q --no-tags origin "+refs/heads/main:refs/remotes/origin/main" \
    "refs/pull/$1/head" 2>&1 </dev/null); then
    echo "ticket-checks: #$1: counted as a conflict, could not fetch it: ${why%%$'\n'*}" >&2
    return 1
  fi
  if ! main=$(git rev-parse -q --verify "refs/remotes/origin/main^{commit}") ||
    ! git cat-file -e "$2^{commit}" 2>/dev/null; then
    echo "ticket-checks: #$1: counted as a conflict, could not read main or $2" >&2
    return 1
  fi
  why=$(git merge-tree --write-tree "$main" "$2" 2>&1) || code=$?
  ((code <= 1)) ||
    echo "ticket-checks: #$1: counted as a conflict, the local try failed: ${why%%$'\n'*}" >&2
  return "$code"
}

# Common jq predicates for the PR snapshots. An incomplete list could hide needs-owner.
ticket_filters() {
  cat <<'JQ'
def trusted($authors):
  .isCrossRepository == false
  and (.author.login? | type == "string" and (ascii_downcase as $a | $authors | split("\n") | any(. == $a)));
def labeled($name): any(.labels[]?; .name? | strings | ascii_downcase == $name);
def complete_labels: .labels | type == "array" and length < 100
  and all(.[]; type == "object" and (.name | type == "string"));
JQ
}
