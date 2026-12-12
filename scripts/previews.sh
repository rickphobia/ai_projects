#!/usr/bin/env bash
# Keeps a preview of every open PR running on this machine, ready to try before merging: once a
# PR's ci-gate is green, its build is served at https://<machine>.<tailnet>.ts.net:<9000 + PR>/
# to your Tailscale devices (see scripts/try-pr.sh), and that link is written into the PR body's
# `▶ Try this version:` line. A new push gets a fresh build once it is green again; a merged or
# closed PR's preview is stopped. The repo is public and a build runs the PR's code as you, so only
# a PR opened from a branch of this repo (not a fork) by an allowed author, changing files inside
# one projects/<project>/ folder only, is built. A PR it can't read all of that for (no author, a
# file list GitHub cut short) is not built; `list` says why.
# Each preview is a systemd user service, try-pr-<N>, running scripts/try-pr.sh. No Claude.
#
# Usage: scripts/previews.sh <command>
#   install    copy the scripts to ~/.local/state/ai-projects-previews and run `sync` every minute
#   uninstall  stop the timer and every preview
#   sync       start, refresh and stop previews to match the open PRs (what the timer runs)
#   list       open PRs with their ci-gate result and preview link
#   stop N     stop PR N's preview until its next push
#
# Settings (environment variables, all optional):
#   PREVIEWS_REPO       the ai_projects checkout to work from (default ~/homelab/code/ai_projects)
#   ALLOWED_PR_AUTHORS  the GitHub logins whose PRs it builds, separated by spaces or commas
#                       (default: the account gh is signed in as; if gh can't say, nothing builds)
set -euo pipefail

repo="${PREVIEWS_REPO:-$HOME/homelab/code/ai_projects}"
state="$HOME/.local/state/ai-projects-previews"
units="$HOME/.config/systemd/user"
timer=ai-projects-previews
# How long a sync waits for a preview it just started to answer before writing its link. A Godot
# build takes about 15 seconds; a preview still building after this gets its link on a later sync.
link_wait_seconds=120
poll_seconds=2
# Shells started outside a desktop session (ssh, cron) may not set it; systemctl --user needs it.
export XDG_RUNTIME_DIR="${XDG_RUNTIME_DIR:-/run/user/$(id -u)}"

die() {
  printf 'previews: %s\n' "$*" >&2
  exit 1
}

usage() {
  sed -n '12,17p' "$0" | sed 's/^# \{0,1\}//'
  exit "${1:-0}"
}

ctl() { systemctl --user "$@"; }
port_of() { echo $((9000 + $1)); }
unit_state() { ctl show -p ActiveState --value "try-pr-$1.service"; }
# The commit a preview was started for, kept in its description ("try-pr <N> <sha>").
unit_sha() { ctl show -p Description --value "try-pr-$1.service" | awk '$1 == "try-pr" {print $3}'; }
stopped_sha() { cat "$state/stopped-$1" 2>/dev/null || true; }
preview_numbers() {
  ctl list-units --all --plain --no-legend 'try-pr-*.service' | sed -n -E 's/^try-pr-([0-9]+)\.service.*/\1/p'
}

# This machine's Tailscale HTTPS name (e.g. box.tailnet.ts.net), or nothing.
preview_host() {
  tailscale status --json 2>/dev/null | jq -r '(.CertDomains // [])[0] // empty' || true
}

# Reads a PR body on stdin and prints it with `▶ Try this version: <url>` as its preview line: it
# replaces the first line starting with "▶ " (the session's placeholder or an older link), or goes
# after a first "Ticket:" line, or at the top.
body_with_link() { # body_with_link <url>
  awk -v link="▶ Try this version: $1" '
    { lines[NR] = $0 }
    END {
      for (i = 1; i <= NR; i++) if (index(lines[i], "▶ ") == 1) { lines[i] = link; replaced = 1; break }
      start = 1
      if (!replaced) {
        if (NR >= 1 && index(lines[1], "Ticket: ") == 1) { print lines[1]; start = 2 }
        print link
        if (start == 1) print ""
      }
      for (i = start; i <= NR; i++) print lines[i]
    }'
}

# Puts the preview link in PR N's body, unless it is already there.
link_preview() { # link_preview <N> <url>
  local body
  body=$(gh pr view "$1" --json body --jq .body)
  [[ $body == *"▶ Try this version: $2"* ]] && return 0
  # The REST API, not `gh pr edit`: Ubuntu's gh 2.45 asks GraphQL for classic project cards on
  # every edit, and GitHub now rejects that, so the edit always failed.
  if body_with_link "$2" <<<"$body" | gh api -X PATCH "repos/{owner}/{repo}/pulls/$1" -F body=@- >/dev/null; then
    echo "PR #$1: preview link added to the PR body"
  else
    echo "PR #$1: could not add the preview link to the PR body" >&2
  fi
}

# Waits up to <seconds> for PR N's preview to answer; fails if it doesn't, or stops running.
wait_for_preview() { # wait_for_preview <N> <seconds>
  local deadline=$((SECONDS + $2))
  until curl -s -o /dev/null --max-time 2 "http://localhost:$(port_of "$1")/"; do
    [[ $(unit_state "$1") =~ ^(active|activating)$ ]] && ((SECONDS < deadline)) || return 1
    sleep "$poll_seconds"
  done
}

stop_unit() {
  ctl stop "try-pr-$1.service" 2>/dev/null || true
  ctl reset-failed "try-pr-$1.service" 2>/dev/null || true
}

# Prints the GitHub logins whose PRs may be built, in lower case, one per line: ALLOWED_PR_AUTHORS,
# or else the account gh is signed in as. When neither gives a login it prints why and fails, so
# the caller builds nothing rather than guess.
allowed_authors() {
  local -a given=() logins=()
  local login
  IFS=$', \t\n' read -r -d '' -a given <<<"${ALLOWED_PR_AUTHORS:-}" || true
  for login in "${given[@]}"; do
    [[ -z $login ]] || logins+=("$login")
  done
  if ((${#logins[@]} == 0)); then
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

# jq: why a PR (from gh pr list or gh pr view) must not be built, or null when it may. It must come
# from a branch of this repo, not a fork, be opened by one of $allowed, and change only files inside
# projects/<its project>/. gh lists at most 100 files, so a list shorter than changedFiles, or at
# that cap, counts as not fully read. Anything GitHub leaves out is a reason too.
# shellcheck disable=SC2016 # the $ names are jq's, not the shell's
pr_checks='
  def inside($p):
    type == "string" and startswith("projects/\($p)/")
    and (split("/") | all(. != "" and . != "." and . != ".."));
  def login:
    if (.author | type) == "object" and (.author.login | type) == "string" and .author.login != ""
    then .author.login else null end;
  def file_paths:
    if (.files | type) == "array"
    then [.files[] | if type == "object" and (.path | type) == "string" then .path else null end]
    else [] end;
  def project: (file_paths[0] // "" | capture("^projects/(?<p>[^/]+)/").p) // "-";
  def refusal($allowed):
    if .isCrossRepository == true then "it comes from a fork"
    elif .isCrossRepository != false then "GitHub did not say whether it comes from a fork"
    elif login == null then "GitHub did not say who opened it"
    elif ((login | ascii_downcase) as $a | $allowed | any(. == $a) | not) then
      "it was opened by \(login), who is not an allowed author"
    elif (file_paths | length) as $n | $n == 0 or $n >= 100 or $n != .changedFiles or any(file_paths[]; . == null)
    then "GitHub did not list all its files"
    elif project == "-" then "it changes files outside one project folder"
    elif (project as $p | all(file_paths[]; inside($p)) | not) then "it changes files outside projects/\(project)/"
    else null end;'

# Prints "N<TAB>head sha<TAB>ci-gate result<TAB>project or -<TAB>why it isn't built, or -<TAB>title"
# for every open PR; see pr_checks for the reasons.
open_prs() { # open_prs <allowed login>...
  gh pr list --state open --limit 200 \
    --json number,title,headRefOid,statusCheckRollup,files,changedFiles,isCrossRepository,author |
    jq -r --args "$pr_checks"'
    ($ARGS.positional) as $allowed
    | .[]
    | [
      .number,
      .headRefOid,
      ([.statusCheckRollup[]? | select(.name == "ci-gate")] | last | (.conclusion // .status // "none")),
      project,
      (refusal($allowed) // "-"),
      .title
    ] | @tsv' "$@"
}

# Reads GitHub's REST list of PR N's files and succeeds when every path, and every path a file was
# renamed or copied from, is inside projects/<project>/. gh pr list shows a renamed file under its
# new path only, so a file moved in from scripts/ would otherwise look like the project's own.
# Fails with 1 when a file is outside (or a rename has no old path), and 2 when the list couldn't
# be read (gh failed, nothing listed, or not the shape expected), which may pass on a retry.
renames_inside() { # renames_inside <N> <project>
  local listed verdict
  listed=$(gh api --paginate "repos/{owner}/{repo}/pulls/$1/files?per_page=100") || return 2
  verdict=$(jq -r -s --arg p "$2" "$pr_checks"'
    (add // []) as $files
    | if ($files | type) != "array" or ($files | length) == 0 then "unreadable"
      elif all($files[];
        (.filename | inside($p))
        and if .status == "renamed" or .status == "copied" then (.previous_filename | inside($p))
            else (.previous_filename == null or (.previous_filename | inside($p))) end)
      then "inside" else "outside" end' <<<"$listed" 2>/dev/null) || return 2
  case $verdict in
    inside) return 0 ;;
    outside) return 1 ;;
    *) return 2 ;;
  esac
}
refused_sha() { cat "$state/refused-$1" 2>/dev/null || true; }
refused_why() { # refused_why <project>
  echo "it renames or copies a file in from outside projects/$1/"
}

# Copies main's versions of the scripts into the state folder, so the timer runs the latest ones.
# A rename keeps a running preview on the copy it started with.
refresh_scripts() {
  git fetch -q origin main
  git cat-file -e origin/main:scripts/previews.sh 2>/dev/null || return 0
  local file
  for file in previews.sh try-pr.sh; do
    git show "origin/main:scripts/$file" >"$state/$file.new"
    chmod +x "$state/$file.new"
    mv "$state/$file.new" "$state/$file"
  done
}

start_preview() { # start_preview <N> <sha>
  stop_unit "$1"
  rm -f "$state/stopped-$1"
  echo "PR #$1: building ${2:0:7} for port $(port_of "$1")"
  # A unit doesn't inherit this shell's environment; try-pr.sh checks the PR against the same list.
  local -a env=(--setenv "PATH=$PATH")
  [[ -z ${ALLOWED_PR_AUTHORS:-} ]] || env+=(--setenv "ALLOWED_PR_AUTHORS=$ALLOWED_PR_AUTHORS")
  # try-pr.sh exits 130 when stopped; count that as a clean stop, not a failed build, or sync
  # would skip this commit as failed.
  systemd-run --user --quiet --unit "try-pr-$1" --description "try-pr $1 $2" \
    --working-directory "$repo" "${env[@]}" --property "SuccessExitStatus=130" \
    "$state/try-pr.sh" "$1" --port "$(port_of "$1")"
}

cmd_sync() {
  cd "$repo"
  refresh_scripts
  local authors
  authors=$(allowed_authors) || die "building nothing: $authors"
  local -a web allowed
  mapfile -t allowed <<<"$authors"
  mapfile -t web < <("$state/try-pr.sh" --projects)
  local -A open=() started=()
  local -a prs
  mapfile -t prs < <(open_prs "${allowed[@]}")
  local n sha gate project refusal title state_now row host
  for row in "${prs[@]}"; do
    IFS=$'\t' read -r n sha gate project refusal title <<<"$row"
    # A PR that isn't to be built counts as closed, so a preview it had is stopped below.
    [[ $refusal == - ]] || continue
    open[$n]=1
    [[ $gate == SUCCESS && " ${web[*]} " == *" $project "* ]] || continue
    [[ $(stopped_sha "$n") == "$sha" || $(refused_sha "$n") == "$sha" ]] && continue
    state_now=$(unit_state "$n")
    if [[ $(unit_sha "$n") == "$sha" && $state_now =~ ^(active|activating|failed)$ ]]; then
      continue
    fi
    # A definite refusal is remembered until the next push; a failed read is tried again next sync.
    local inside=0
    renames_inside "$n" "$project" || inside=$?
    if ((inside == 1)); then
      echo "PR #$n: not previewed: $(refused_why "$project")"
      echo "$sha" >"$state/refused-$n"
      continue
    elif ((inside != 0)); then
      echo "PR #$n: not previewed this time: its full file list couldn't be read (will retry)"
      continue
    fi
    start_preview "$n" "$sha"
    started[$n]=1
  done

  # A preview built for the PR's latest push and answering gets its link into the PR body. One
  # started by this sync is waited for, so its link lands now rather than on the next sync.
  host=$(preview_host)
  if [[ -n $host ]]; then
    for row in "${prs[@]}"; do
      IFS=$'\t' read -r n sha gate project refusal title <<<"$row"
      [[ -n ${open[$n]:-} && $(unit_state "$n") == active && $(unit_sha "$n") == "$sha" ]] || continue
      wait_for_preview "$n" "$([[ -n ${started[$n]:-} ]] && echo "$link_wait_seconds" || echo 0)" ||
        continue
      link_preview "$n" "https://$host:$(port_of "$n")/"
    done
  fi

  for n in $(preview_numbers); do
    if [[ -z ${open[$n]:-} ]]; then
      echo "PR #$n: closed, stopping its preview"
      stop_unit "$n"
      rm -f "$state/stopped-$n" "$state/refused-$n"
    fi
  done
}

cmd_list() {
  cd "$repo"
  local host n sha gate project refusal title port preview authors
  if ! authors=$(allowed_authors); then
    echo "(nothing is previewed: $authors)"
    authors=""
  fi
  host=$(preview_host)
  local -a web allowed
  mapfile -t allowed <<<"$authors"
  mapfile -t web < <("$state/try-pr.sh" --projects 2>/dev/null || true)
  while IFS=$'\t' read -r n sha gate project refusal title; do
    port=$(port_of "$n")
    if [[ $refusal != - ]]; then
      printf '#%-4s %-8s %s\n      %s\n' "$n" "${gate,,}" "$title" "not previewed: $refusal"
      continue
    fi
    case $(unit_state "$n") in
      active | activating)
        if curl -s -o /dev/null --max-time 2 "http://localhost:$port/"; then
          if [[ -n $host ]]; then preview="https://$host:$port/"; else preview="http://localhost:$port/"; fi
          [[ $(unit_sha "$n") == "$sha" ]] || preview+="  (an older push; the new one builds once ci-gate passes)"
        else
          preview="building… (log: journalctl --user -u try-pr-$n)"
        fi
        ;;
      failed) preview="build failed: journalctl --user -u try-pr-$n" ;;
      *)
        if [[ " ${web[*]} " != *" $project "* ]]; then
          preview="none (nothing to build for '$project')"
        elif [[ $(stopped_sha "$n") == "$sha" ]]; then
          preview="stopped; starts again after the next push"
        elif [[ $(refused_sha "$n") == "$sha" ]]; then
          preview="not previewed: $(refused_why "$project")"
        elif [[ $gate != SUCCESS ]]; then
          preview="starts once ci-gate passes"
        else
          preview="starts within a minute"
        fi
        ;;
    esac
    printf '#%-4s %-8s %s\n      %s\n' "$n" "${gate,,}" "$title" "$preview"
  done < <(open_prs "${allowed[@]}")
  ctl is-active -q "$timer.timer" || echo "(the timer is off: scripts/previews.sh install)"
}

cmd_stop() {
  local n=${1:?stop needs a PR number}
  [[ $n =~ ^[0-9]+$ ]] || die "not a PR number: $n"
  cd "$repo"
  stop_unit "$n"
  mkdir -p "$state"
  gh pr view "$n" --json headRefOid --jq .headRefOid >"$state/stopped-$n"
  echo "Stopped PR #$n's preview. It starts again after the PR's next push."
}

cmd_install() {
  local source_dir
  source_dir=$(cd "$(dirname "$0")" && pwd)
  mkdir -p "$state" "$units"
  if [[ $source_dir != "$state" ]]; then
    install -m 755 "$source_dir/previews.sh" "$source_dir/try-pr.sh" "$state/"
  fi
  # The timer runs without a login shell, so it gets this shell's PATH (node, godot, gh).
  cat >"$units/$timer.service" <<EOF
[Unit]
Description=Start, refresh and stop ai_projects PR previews

[Service]
Type=oneshot
Environment=PATH=$PATH
Environment=PREVIEWS_REPO=$repo
ExecStart=$state/previews.sh sync
EOF
  cat >"$units/$timer.timer" <<EOF
[Unit]
Description=Sync ai_projects PR previews every minute

[Timer]
OnBootSec=2min
OnUnitActiveSec=1min
# systemd otherwise delays a timer by up to a minute to batch wakeups.
AccuracySec=5s

[Install]
WantedBy=timers.target
EOF
  ctl daemon-reload
  ctl enable --now "$timer.timer"
  ctl start "$timer.service"
  echo "Installed. Previews sync every minute; see them with: scripts/previews.sh list"
}

cmd_uninstall() {
  ctl disable --now "$timer.timer" 2>/dev/null || true
  local n
  for n in $(preview_numbers); do stop_unit "$n"; done
  rm -f "$units/$timer.service" "$units/$timer.timer"
  ctl daemon-reload
  rm -rf "$state"
  echo "Uninstalled: timer off, previews stopped."
}

main() {
  case ${1:-} in
    install) cmd_install ;;
    uninstall) cmd_uninstall ;;
    sync) cmd_sync ;;
    list) cmd_list ;;
    stop) cmd_stop "${2:-}" ;;
    -h | --help) usage 0 ;;
    *) usage 1 ;;
  esac
}

# Sourced by scripts/tests/previews.test.sh to test the functions without running a command.
[[ ${BASH_SOURCE[0]} != "$0" ]] || main "$@"
