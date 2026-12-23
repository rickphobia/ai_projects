#!/usr/bin/env bash
# Starts a background Claude Code session (`/implement`) for each ticket of a project that can
# start now: status `ready`, every ticket it is blocked by `done`, not already in progress, and
# not touching an area that another running or starting ticket touches. It also keeps the machine
# from being swamped: at most NEXT_TICKETS_MAX_SESSIONS ticket sessions run at once in all, and at
# most the number in `docs/tickets/.max-parallel` per project, if that file exists (RickNotes sets
# 3: builds run on the laptop and VMs, and builders take turns on the one test tablet).
#
# Usage: scripts/next-tickets.sh <project> [NN ...] [--dry-run] [--yes]
#   <project>   folder name under projects/
#   NN ...      only consider these ticket numbers (default: every ticket)
#   --dry-run   print the plan and the commands, start nothing
#   --yes       start without asking
#
# Ticket files are read from origin/main (fetched first), so the plan matches what the sessions
# will start from, whatever branch this checkout is on.
#
# Settings (environment variables, all optional):
#   NEXT_TICKETS_MODEL            model for the sessions (default claude-opus-5-6)
#   NEXT_TICKETS_PERMISSION_MODE  permission mode (default auto)
#   NEXT_TICKETS_REF              git ref to read tickets from (default origin/main)
#   NEXT_TICKETS_FETCH            1 to `git fetch` the ref's remote first, 0 to skip (default 1)
#   NEXT_TICKETS_MAX_SESSIONS     ticket sessions running at once, all projects (default 5)
#   NEXT_TICKETS_OWN_SCOPE        1 to start each session in its own systemd user scope when
#                                 systemd-run exists, 0 to start it directly (default 1)
#   NEXT_TICKETS_FAILURE_FILE     file counting consecutive failed runs; stops at 5
#                                 (default ${XDG_STATE_HOME:-$HOME/.local/state}/ai-projects-next-tickets/failures)
set -euo pipefail

model="${NEXT_TICKETS_MODEL:-claude-opus-5-6}"
permission_mode="${NEXT_TICKETS_PERMISSION_MODE:-auto}"
ref="${NEXT_TICKETS_REF:-origin/main}"
fetch="${NEXT_TICKETS_FETCH:-1}"
max_sessions="${NEXT_TICKETS_MAX_SESSIONS:-5}"
own_scope="${NEXT_TICKETS_OWN_SCOPE:-1}"
readonly max_failures=5
failure_count=0
if [[ -n ${NEXT_TICKETS_FAILURE_FILE+set} ]]; then
  failure_file="$NEXT_TICKETS_FAILURE_FILE"
else
  failure_file="${XDG_STATE_HOME:-$HOME/.local/state}/ai-projects-next-tickets/failures"
fi
[[ $max_sessions =~ ^[0-9]+$ ]] || { printf 'next-tickets: NEXT_TICKETS_MAX_SESSIONS must be a number\n' >&2; exit 1; }

die() {
  printf 'next-tickets: %s\n' "$*" >&2
  exit 1
}

usage() {
  awk '/^# Usage:/ {p=1} p { if (!/^# .*[^[:space:]]/) exit; sub(/^# /, ""); print }' "$0"
  exit "${1:-0}"
}

# --- consecutive failure counter -----------------------------------------------------------------

# Validates and anchors $failure_file before main() changes to the repo root.
resolve_failure_file() {
  if [[ -z $failure_file || $failure_file =~ ^[[:space:]]*$ ]]; then
    die "NEXT_TICKETS_FAILURE_FILE must not be empty"
  fi
  # shellcheck disable=SC2088 # intentionally rejecting an unexpanded tilde
  if [[ $failure_file == '~' || $failure_file == '~/'* ]]; then
    die "NEXT_TICKETS_FAILURE_FILE starts with unexpanded ~; use \$HOME instead"
  fi
  if [[ $failure_file == */ ]]; then
    die "NEXT_TICKETS_FAILURE_FILE must be a file path, not a directory: $failure_file"
  fi
  if [[ $failure_file != /* ]]; then
    failure_file="$PWD/$failure_file"
  fi
}

# Prints the current failure count (0 when the file does not exist). Refuses damaged files,
# directories, and broken symlinks rather than guessing 0.
read_failures() {
  if [[ -L $failure_file && ! -e $failure_file ]]; then
    die "failure counter is a broken symlink: $failure_file"
  fi
  if [[ ! -e $failure_file ]]; then
    printf '0\n'
    return 0
  fi
  if [[ ! -f $failure_file || ! -r $failure_file ]]; then
    die "failure counter is not a readable regular file: $failure_file"
  fi
  local raw
  raw="$(cat "$failure_file"; printf x)" || die "could not read failure counter: $failure_file"
  raw="${raw%x}"
  raw="${raw%$'\n'}"
  if [[ ! $raw =~ ^[0-9]+$ ]]; then
    die "damaged failure counter ($failure_file): expected a non-negative integer"
  fi
  raw="${raw#"${raw%%[!0]*}"}"
  raw="${raw:-0}"
  if ((${#raw} > 6)); then
    printf '%d\n' "$max_failures"
  else
    printf '%s\n' "$raw"
  fi
}

write_failures() {
  local count=$1 dir tmp
  dir="${failure_file%/*}"
  [[ -n $dir ]] || dir="/"
  mkdir -p "$dir" || die "could not create directory for failure counter: $dir"
  tmp="$(mktemp "$dir/.next-tickets-failures.XXXXXX")" ||
    die "could not write failure counter: $failure_file"
  if ! printf '%s\n' "$count" >"$tmp" || ! mv -f "$tmp" "$failure_file"; then
    rm -f "$tmp"
    die "could not update failure counter: $failure_file"
  fi
}

fail_run() {
  printf 'next-tickets: %s\n' "$*" >&2
  local next=$((failure_count + 1))
  write_failures "$next"
  if ((next >= max_failures)); then
    printf 'next-tickets: stopped after %d consecutive failures (remove %s to resume)\n' \
      "$max_failures" "$failure_file" >&2
  fi
  exit 1
}

reset_failures() {
  if [[ -e $failure_file ]] && ((failure_count > 0)); then
    write_failures 0
  fi
}

# --- reading tickets -----------------------------------------------------------------------------

# Prints the value of a "**Field:** value" line in ticket text ($1), or nothing.
field() {
  sed -n -E "s/^\*\*$2:\*\*[[:space:]]*//p" <<<"$1" | head -n 1
}

# Prints the ticket numbers (2+ digits) in a "Blocked by" value, ignoring titles in parentheses,
# ISO dates (YYYY-MM-DD), dotted versions (v?N.N+), and single-digit prose numbers.
blocker_numbers() {
  sed -E 's/\([^)]*\)//g; s/\b[0-9]{4}-[0-9]{2}-[0-9]{2}\b/ /g; s/\b[vV]?[0-9]+(\.[0-9]+)+/ /g' \
    <<<"$1" | grep -oE '\b[0-9]{2,}\b' || true
}

# Prints a "Touches" value as one lowercase area per line, without parenthesised details.
touch_areas() {
  sed -E 's/\([^)]*\)//g' <<<"$1" | tr ',' '\n' | tr '[:upper:]' '[:lower:]' |
    sed -E 's/^[[:space:]]+//; s/[[:space:]]+$//' | grep -v '^$' || true
}

# --- planning ------------------------------------------------------------------------------------

main() {
  local project="" dry_run=0 assume_yes=0
  local -a only=()
  local num
  while (($# > 0)); do
    case $1 in
      --dry-run) dry_run=1 ;;
      --yes) assume_yes=1 ;;
      -h | --help) usage 0 ;;
      -*) die "unknown option $1 (see --help)" ;;
      *)
        if [[ -z $project ]]; then project=$1
        elif [[ $1 =~ ^[0-9]+$ ]]; then
          num="${1#"${1%%[!0]*}"}"
          if ((${#num} < 2)); then
            only+=("$(printf '%02d' "${num:-0}")")
          else
            only+=("$num")
          fi
        else die "not a ticket number: $1"
        fi
        ;;
    esac
    shift
  done
  [[ -n $project ]] || usage 1

  resolve_failure_file
  failure_count="$(read_failures)"
  if ((failure_count >= max_failures)); then
    printf 'next-tickets: stopped after %d consecutive failures (remove %s to resume)\n' \
      "$max_failures" "$failure_file" >&2
    exit 1
  fi

  local toplevel
  toplevel="$(git rev-parse --show-toplevel)" || fail_run "not inside a git repository"
  cd "$toplevel"
  if [[ $fetch == 1 && $ref == */* ]]; then
    git fetch -q "${ref%%/*}" "${ref#*/}" || fail_run "could not fetch $ref"
  fi
  local dir="projects/$project/docs/tickets"
  git cat-file -e "$ref:$dir" 2>/dev/null || fail_run "no $dir on $ref"

  # Load every ticket.
  local -A status=() blockers=() areas=() effort=() path=() slug=()
  local -a numbers=()
  local files file nn text
  files="$(git ls-tree --name-only "$ref" "$dir/" | sort)" ||
    fail_run "could not list tickets in $dir on $ref"
  while IFS= read -r file; do
    [[ $file =~ /([0-9]+)-([^/]+)\.md$ ]] || continue
    nn=${BASH_REMATCH[1]}
    numbers+=("$nn")
    slug[$nn]=${BASH_REMATCH[2]}
    path[$nn]=$file
    text="$(git show "$ref:$file")" || fail_run "could not read $ref:$file"
    status[$nn]="$(field "$text" Status)"
    blockers[$nn]="$(blocker_numbers "$(field "$text" 'Blocked by')" | tr '\n' ' ')"
    areas[$nn]="$(touch_areas "$(field "$text" Touches)")"
    effort[$nn]="$(field "$text" Effort | grep -oE '^(low|medium|high)' || true)"
    if [[ -z ${effort[$nn]} ]]; then
      if [[ $nn == 01 ]]; then effort[$nn]=medium; else effort[$nn]=low; fi
    fi
  done <<<"$files"
  ((${#numbers[@]} > 0)) || fail_run "no tickets in $dir on $ref"

  # Read running sessions, open PRs, and local branches up front; fail loudly if claude or gh
  # fails so the session limit is never bypassed and a ticket is never started twice.
  local sessions_out="" open_prs="" local_branches=""
  if command -v claude >/dev/null; then
    sessions_out="$(claude agents --json |
      jq -r -s 'if length == 1 and (.[0] | type == "array") then .[0][] |
        select(.kind == "background" and (.state == "working" or .state == "blocked")) |
        .name // empty else error("expected JSON array") end')" ||
      fail_run "could not list sessions (claude agents --json)"
  fi
  if command -v gh >/dev/null; then
    open_prs="$(gh pr list --state open --limit 200 --json headRefName --jq '.[].headRefName')" ||
      fail_run "could not list open PRs (gh pr list)"
  fi
  local_branches="$(git for-each-ref --format='%(refname:short)' "refs/heads/$project/")" ||
    fail_run "could not list local branches"

  # How many more sessions may start: the machine-wide limit, then the project's own.
  # Idle sessions are left out: they hold memory but no CPU, and stop-merged.sh stops them.
  local -a live=()
  local name
  while IFS= read -r name; do
    if [[ $name =~ ^[a-z0-9-]+-[0-9]+$ ]]; then
      live+=("$name")
    fi
  done <<<"$sessions_out"
  local slots=$((max_sessions - ${#live[@]})) project_live=0
  for name in "${live[@]}"; do
    if [[ $name == "$project-"* && ${name#"$project-"} =~ ^[0-9]+$ ]]; then
      project_live=$((project_live + 1))
    fi
  done
  local project_max=""
  project_max="$(git show "$ref:$dir/.max-parallel" 2>/dev/null | tr -dc '0-9' || true)"
  if [[ -n $project_max ]] && ((project_max - project_live < slots)); then
    slots=$((project_max - project_live))
  fi
  ((slots < 0)) && slots=0
  local limit_note="${#live[@]} ticket session(s) running, limit $max_sessions"
  [[ -n $project_max ]] && limit_note+="; $project_live of $project's, limit $project_max"

  # Every ticket of the project that already has work going (branch, live session, or open PR).
  local -A running=()
  local branch rest
  while IFS= read -r branch; do
    if [[ $branch == "$project/"* ]]; then
      rest=${branch#"$project/"}
      if [[ $rest =~ ^([0-9]+)- ]]; then
        running[${BASH_REMATCH[1]}]="branch $branch"
      fi
    fi
  done <<<"$local_branches"
  while IFS= read -r name; do
    if [[ $name == "$project-"* ]]; then
      rest=${name#"$project-"}
      if [[ $rest =~ ^([0-9]+)$ ]]; then
        running[${BASH_REMATCH[1]}]="background session $name"
      fi
    fi
  done <<<"$sessions_out"
  while IFS= read -r branch; do
    if [[ $branch == "$project/"* ]]; then
      rest=${branch#"$project/"}
      if [[ $rest =~ ^([0-9]+)- ]]; then
        running[${BASH_REMATCH[1]}]="open PR on $branch"
      fi
    fi
  done <<<"$open_prs"

  # Areas already taken by running tickets: area -> ticket.
  local -A taken=()
  local area
  for nn in "${!running[@]}"; do
    [[ ${status[$nn]:-} == "done" ]] && continue
    while read -r area; do
      [[ -n $area ]] && taken[$area]=$nn
    done <<<"${areas[$nn]:-}"
  done

  printf '%s, tickets on %s (%s):\n' "$project" "$ref" "$(git rev-parse --short "$ref")"
  local -a start=()
  local b waiting clash
  for nn in "${numbers[@]}"; do
    if ((${#only[@]} > 0)) && [[ " ${only[*]} " != *" $nn "* ]]; then continue; fi
    local note
    if [[ ${status[$nn]} == "done" ]]; then
      note="done"
    elif [[ ${status[$nn]} != ready ]]; then
      note="status '${status[$nn]}' (only ready tickets start)"
    elif [[ -n ${running[$nn]:-} ]]; then
      note="in progress: ${running[$nn]}"
    else
      waiting=""
      for b in ${blockers[$nn]}; do
        [[ ${status[$b]:-} == "done" ]] || waiting+="$b "
      done
      clash=""
      while read -r area; do
        [[ -n $area && -n ${taken[$area]:-} ]] && clash+="'$area' with ${taken[$area]}; "
      done <<<"${areas[$nn]}"
      if [[ -n $waiting ]]; then
        note="waiting on ${waiting% }"
      elif [[ -n $clash ]]; then
        note="held back, touches ${clash%; }"
      elif ((${#start[@]} >= slots)); then
        note="held back, machine busy ($limit_note)"
      else
        note="START (effort ${effort[$nn]})"
        start+=("$nn")
        while read -r area; do
          [[ -n $area ]] && taken[$area]=$nn
        done <<<"${areas[$nn]}"
      fi
    fi
    printf '  %s %-40s %s\n' "$nn" "${slug[$nn]}" "$note"
  done

  if ((${#start[@]} == 0)); then
    echo "Nothing to start."
    reset_failures
    return 0
  fi

  # The first `claude --bg` starts the background service, which stays in its caller's cgroup.
  # When that caller is a systemd unit (the after-merge timer's oneshot run, a remote-control
  # session), the unit ending or restarting kills the service and every ticket session in it:
  # on 2026-10-27 ricknotes-42 died so three times. OOMPolicy: one memory kill must not end them all.
  local -a scope=()
  if [[ $own_scope == 1 ]] && command -v systemd-run >/dev/null; then
    scope=(systemd-run --user --scope --quiet --collect -p OOMPolicy=continue)
  fi
  local -a commands=()
  for nn in "${start[@]}"; do
    commands+=("$(printf '%q ' "${scope[@]}" claude --bg --name "$project-$nn" --model "$model" \
      --effort "${effort[$nn]}" --permission-mode "$permission_mode" \
      "/implement ${path[$nn]} (work on branch $project/$nn-${slug[$nn]})")")
  done
  echo
  echo "Commands:"
  printf '  %s\n' "${commands[@]}"

  if ((dry_run)); then
    echo "Dry run: nothing started."
    reset_failures
    return 0
  fi
  if ((!assume_yes)); then
    local answer
    read -r -p "Start ${#start[@]} background session(s)? [y/N] " answer
    [[ $answer == [yY]* ]] || { echo "Nothing started."; reset_failures; return 0; }
  fi
  # A chat's shell sets its own effort (e.g. CLAUDE_CODE_EFFORT_LEVEL=high), and these variables
  # beat --effort. The timer's BOARD_OWNER would make a session count as its job on the task board.
  unset CLAUDE_CODE_EFFORT_LEVEL CLAUDE_EFFORT BOARD_OWNER
  local command
  for command in "${commands[@]}"; do
    # Not the caller's stdin: after-merge.sh loops over project names on it, and a session
    # reads its stdin into the prompt.
    eval "$command" </dev/null || fail_run "could not start session"
  done
  reset_failures
  echo
  echo "Started. Watch and answer them with: claude agents"
}

main "$@"
