#!/usr/bin/env bash
# Starts a session to merge main into each ticket PR of the given projects that has a merge
# conflict, so an auto-merge project's chain doesn't stall: a ticket session stops once its PR is
# green, and a later merge to main can leave the PR conflicting with nobody to fix it.
# after-merge.sh runs it every 5 minutes for the projects switched to auto-merge; once the session
# rechecks the app, the usual merge rules apply.
#
# The fix session takes the ticket's own session name (<project>-NN), so next-tickets.sh counts it
# against the session limits and stop-merged.sh stops it after the merge. A ticket session still
# working on the PR is left alone; an idle or blocked one is stopped first (its conversation is
# kept: claude attach <id>). Each PR head commit gets one try: if the session can't resolve it,
# the PR waits for the lead session. A PR that GitHub calls conflicting but git merges cleanly
# (merges_cleanly in ticket-checks.sh) gets no session; pr-alerts.sh logs it.
#
# Usage: scripts/fix-conflicts.sh <project>...
#
# Settings (environment variables, all optional):
#   FIX_CONFLICTS_STATE        where the tried list lives (default ~/.local/state/ai-projects-fix-conflicts)
#   FIX_CONFLICTS_MODEL        model for the fix sessions (default claude-opus-5-6)
#   FIX_CONFLICTS_EFFORT       effort for the fix sessions (default medium)
#   NEXT_TICKETS_MAX_SESSIONS  ticket sessions running at once, all projects (default 3)
#   NEXT_TICKETS_OWN_SCOPE     1 to start each session in its own systemd scope (default 1)
set -euo pipefail
# shellcheck source=scripts/ticket-checks.sh
source "$(dirname "$0")/ticket-checks.sh"

state="${FIX_CONFLICTS_STATE:-$HOME/.local/state/ai-projects-fix-conflicts}"
tried_file="$state/tried"
model="${FIX_CONFLICTS_MODEL:-claude-opus-5-6}"
effort="${FIX_CONFLICTS_EFFORT:-medium}"
max_sessions="${NEXT_TICKETS_MAX_SESSIONS:-3}"
own_scope="${NEXT_TICKETS_OWN_SCOPE:-1}"
readonly tried_keep=500

usage() {
  awk '/^# Usage:/ {p=1} p { if (!/^# .*[^[:space:]]/) exit; sub(/^# /, ""); print }' "$0"
  exit "${1:-0}"
}

# Prints "<number>\t<head sha>\t<branch>\t<project>\t<NN>" for each open ticket PR of the given
# projects that GitHub says conflicts with main.
conflicting_prs() {
  local authors=$1
  shift
  gh pr list --state open --limit 200 --json number,headRefName,headRefOid,mergeable,isCrossRepository,author |
    jq -r --arg authors "$authors" --args "$(ticket_filters)"'
      ($ARGS.positional) as $projects
      | .[]
      | select(.mergeable == "CONFLICTING" and trusted($authors))
      | (.headRefName | capture("^(?<p>[a-z0-9-]+)/(?<n>[0-9]+)-")) as $t
      | select($projects | index($t.p))
      | [.number, .headRefOid, .headRefName, $t.p, $t.n] | @tsv' "$@"
}

# Prints "<id>\t<name>\t<state>" for every background session.
background_sessions() {
  claude agents --json | jq -r '.[] | select(.kind == "background") | [.id, (.name // ""), (.state // "")] | @tsv'
}

live_count() {
  background_sessions | awk -F'\t' '$2 ~ /^[a-z0-9-]+-[0-9]+$/ && ($3 == "working" || $3 == "blocked")' | wc -l
}

prompt_for() { # prompt_for <number> <branch> <project> <NN>
  local ticket
  ticket="$(git ls-tree --name-only origin/main "projects/$3/docs/tickets/" 2>/dev/null | grep "/$4-" | head -1 || true)"
  printf '%s' "PR #$1 (branch $2${ticket:+, ticket $ticket}) has a merge conflict with main, so it can't merge. \
Work in a new git worktree on branch $2; never switch the repo root's branch. Merge origin/main into it (never rebase \
or force-push), resolve each conflict keeping what both sides do, then run the project's lint, type checks, tests and \
build and commit. Before pushing, check the draft state. Skip conversion if already a draft, \
otherwise run gh pr ready $1 --undo or stop if that fails. \
Also remove any app-tested label before pushing. Push and repeat the app checks and readiness rules in step 7 of /implement. Don't open a PR and don't merge it. \
If a conflict needs a decision the code and the ticket don't settle, stop and say what it is."
}

main() {
  case ${1:-} in
    "" | -h | --help) usage "$([[ -z ${1:-} ]] && echo 1 || echo 0)" ;;
  esac
  local authors
  if ! authors=$(allowed_authors); then
    echo "fix-conflicts: no sessions started: $authors" >&2
    return 1
  fi
  mkdir -p "$state"
  touch "$tried_file"
  local -a scope=()
  if [[ $own_scope == 1 ]] && command -v systemd-run >/dev/null; then
    # By default systemd stops a whole scope when the kernel kills one process in it for memory,
    # and the first scope hosts every session: on 2026-12-23 one killed Gradle ended a session.
    scope=(systemd-run --user --scope --quiet --collect -p OOMPolicy=continue)
  fi
  # A chat's shell sets its own effort, and these variables beat --effort. The
  # timer's BOARD_OWNER would make each session count as the timer's job on the task board.
  unset CLAUDE_CODE_EFFORT_LEVEL CLAUDE_EFFORT BOARD_OWNER

  local number sha branch project nn key name id session_state failed=0
  while IFS=$'\t' read -r number sha branch project nn; do
    key="$number $sha"
    if grep -qxF "$key" "$tried_file"; then
      echo "fix-conflicts: #$number already tried at this commit; it needs the lead session"
      continue
    fi
    # Silent, because pr-alerts.sh logs it in the same pass.
    if merges_cleanly "$number" "$sha"; then continue; fi
    name="$project-$nn"
    id="" session_state=""
    IFS=$'\t' read -r id _ session_state < <(background_sessions | awk -F'\t' -v n="$name" '$2 == n' | head -1) || true
    if [[ $session_state == working ]]; then
      echo "fix-conflicts: #$number left to $name, which is still working"
      continue
    fi
    if [[ -n $id ]]; then
      claude stop "$id" >/dev/null || { echo "fix-conflicts: couldn't stop $name ($id)"; failed=1; continue; }
      echo "fix-conflicts: stopped $name ($id) to free its name; reopen with: claude attach $id"
    fi
    if (($(live_count) >= max_sessions)); then
      echo "fix-conflicts: #$number waits: $max_sessions ticket sessions already running"
      continue
    fi
    "${scope[@]}" claude --bg --name "$name" --model "$model" --effort "$effort" \
      --permission-mode auto "$(prompt_for "$number" "$branch" "$project" "$nn")" </dev/null >/dev/null ||
      { echo "fix-conflicts: couldn't start a session for #$number"; failed=1; continue; }
    echo "$key" >>"$tried_file"
    echo "fix-conflicts: started $name to merge main into #$number ($branch)"
  done < <(conflicting_prs "$authors" "$@")
  tail -n "$tried_keep" "$tried_file" >"$tried_file.new"
  mv "$tried_file.new" "$tried_file"
  return "$failed"
}

main "$@"
