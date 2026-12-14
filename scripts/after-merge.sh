#!/usr/bin/env bash
# Runs the ticket loop every 5 minutes on the home server, so nobody has to say "merged" or watch a
# PR: auto-merge.sh merges the ready ticket PRs of projects switched to auto-merge and
# fix-conflicts.sh starts a session to merge main into their conflicting ones, stop-merged.sh stops finished ticket sessions (every project), next-tickets.sh --yes starts
# the next unblocked tickets of each project that is switched on, and pr-alerts.sh tells the
# owner's phone when a ticket PR is ready, failed CI or has a merge conflict. No Claude: a systemd
# user timer runs the scripts, and only the ticket sessions it starts cost tokens.
#
# Usage: scripts/after-merge.sh <command>
#   install       copy the scripts to ~/.local/state/ai-projects-after-merge, run every 5 minutes
#   uninstall     stop the timer and remove it
#   on <project>  start this project's tickets after merges (stopping happens for every project)
#   off <project> stop starting this project's tickets
#   automerge on|off <project>  merge this project's ticket PRs by themselves once ci-gate is green
#   status        the timer, the switched-on projects, and how to see the log
#   run           one pass now (what the timer runs)
#
# Settings (environment variables, all optional):
#   AFTER_MERGE_REPO     the ai_projects checkout to work from (default: the main checkout this script
#                        is in; `install` writes it into the timer's unit, so the installed copy has it)
#   AFTER_MERGE_STATE    where the switched-on list and script copies live (default above)
#   AFTER_MERGE_TAG      the tag the five scripts are installed from (default server-scripts)
#   AFTER_MERGE_SCRIPTS  run auto-merge.sh, fix-conflicts.sh, stop-merged.sh, next-tickets.sh and pr-alerts.sh from this folder instead of
#                        the tag's versions (for tests)
#
# The five scripts come from the tag, which the owner moves by hand to a commit of main they have
# read, never from main itself: a merge must not change what this server runs by itself. Move it:
#   git tag -f server-scripts origin/main && git push -f origin server-scripts
set -euo pipefail

# The main checkout of the repo this script is in (a worktree's too), unless AFTER_MERGE_REPO says.
default_repo() {
  local common
  common=$(git -C "$(dirname "$0")" rev-parse --path-format=absolute --git-common-dir 2>/dev/null) || return 0
  dirname "$common"
}
repo="${AFTER_MERGE_REPO:-$(default_repo)}"
state="${AFTER_MERGE_STATE:-$HOME/.local/state/ai-projects-after-merge}"
tag="${AFTER_MERGE_TAG:-server-scripts}"
# The five scripts each pass runs, installed together from the tag.
pass_scripts=(auto-merge.sh fix-conflicts.sh stop-merged.sh next-tickets.sh pr-alerts.sh)
units="$HOME/.config/systemd/user"
timer=ai-projects-after-merge
projects_file="$state/projects"
automerge_file="$state/auto-merge"
# Shells started outside a desktop session (ssh, cron) may not set it; systemctl --user needs it.
export XDG_RUNTIME_DIR="${XDG_RUNTIME_DIR:-/run/user/$(id -u)}"

die() {
  printf 'after-merge: %s\n' "$*" >&2
  exit 1
}

usage() {
  awk '/^# Usage:/ {p=1} p { if (!/^# .*[^[:space:]]/) exit; sub(/^# /, ""); print }' "$0"
  exit "${1:-0}"
}

ctl() { systemctl --user "$@"; }

# listed <file>: the projects in a switched-on list, one per line.
listed() {
  if [[ -f $1 ]]; then
    grep -v '^\s*$' "$1" || true
  fi
}

switched_on() { listed "$projects_file"; }
auto_merged() { listed "$automerge_file"; }

# The project must exist on main, not in the checkout: the checkout is often on another branch,
# and a brand-new project is on main as soon as its spec PR merges.
require_project() {
  git -C "$repo" fetch -q origin main
  git -C "$repo" cat-file -e "origin/main:projects/$1" 2>/dev/null || die "no project $1 on origin/main"
}

# Copies the five scripts from the tag into $state/scripts, all or none. Fails, saying why, when
# the tag can't be fetched, isn't a commit, or lacks one of them; the installed copies then stay.
# The tag is fetched into a ref of its own, so the checkout's tags are left alone.
install_from_tag() {
  local ref="refs/after-merge/$tag" commit file staging
  git -C "$repo" fetch -q --no-tags origin "+refs/tags/$tag:$ref" 2>/dev/null ||
    { echo "origin has no tag $tag, or it could not be fetched"; return 1; }
  commit=$(git -C "$repo" rev-parse -q --verify "$ref^{commit}") ||
    { echo "tag $tag does not point at a commit"; return 1; }
  for file in "${pass_scripts[@]}"; do
    [[ $(git -C "$repo" cat-file -t "$commit:scripts/$file" 2>/dev/null) == blob ]] ||
      { echo "tag $tag (${commit:0:7}) has no scripts/$file"; return 1; }
  done
  # Called in a condition, where set -e is off, so each step checks its own result.
  if ! { mkdir -p "$state/scripts" && staging=$(mktemp -d "$state/scripts.XXXXXX"); }; then
    echo "could not make a folder in $state"
    return 1
  fi
  for file in "${pass_scripts[@]}"; do
    if ! { git -C "$repo" show "$commit:scripts/$file" >"$staging/$file" && chmod +x "$staging/$file"; }; then
      rm -rf "$staging"
      echo "could not copy scripts/$file from tag $tag"
      return 1
    fi
  done
  for file in "${pass_scripts[@]}"; do
    mv "$staging/$file" "$state/scripts/$file" || { echo "could not install $file"; return 1; }
  done
  rmdir "$staging"
  if [[ $(cat "$state/scripts-commit" 2>/dev/null) != "$commit" ]]; then
    echo "$commit" >"$state/scripts-commit"
    echo "installed the scripts from tag $tag (${commit:0:7})" >&2
  fi
}

# The folder holding the five scripts to run: the tag's versions, or the ones installed earlier
# when the tag can't be read (one warning), never main's. Its messages go to stderr, the folder to
# stdout.
scripts_dir() {
  if [[ -n ${AFTER_MERGE_SCRIPTS:-} ]]; then
    echo "$AFTER_MERGE_SCRIPTS"
    return
  fi
  local why file
  if ! why=$(install_from_tag); then
    for file in "${pass_scripts[@]}"; do
      [[ -x $state/scripts/$file ]] ||
        die "$why, and no scripts are installed yet. Make the tag from a checkout: git tag -f $tag origin/main && git push -f origin $tag"
    done
    echo "after-merge: warning: could not read tag $tag ($why); running the scripts installed earlier" >&2
  fi
  echo "$state/scripts"
}

cmd_run() {
  mkdir -p "$state"
  # A slow pass (fetches, gh) must not overlap the next one and start the same ticket twice.
  exec 9>"$state/lock"
  flock -n 9 || { echo "another pass is still running"; return 0; }
  cd "$repo"
  local dir failed=0 project
  dir="$(scripts_dir)"
  # First, so a PR merged now has its session stopped and its unblocked tickets started this pass.
  local -a merging
  mapfile -t merging < <(auto_merged)
  if ((${#merging[@]} > 0)); then
    "$dir/auto-merge.sh" "${merging[@]}" || { echo "auto-merge.sh failed"; failed=1; }
    git fetch -q origin main
    "$dir/fix-conflicts.sh" "${merging[@]}" || { echo "fix-conflicts.sh failed"; failed=1; }
  fi
  "$dir/stop-merged.sh" || { echo "stop-merged.sh failed"; failed=1; }
  while read -r project; do
    "$dir/next-tickets.sh" "$project" --yes || { echo "next-tickets.sh $project failed"; failed=1; }
  done < <(switched_on)
  # Last, so a PR merged and replaced in this pass isn't reported on stale data.
  "$dir/pr-alerts.sh" || { echo "pr-alerts.sh failed"; failed=1; }
  return "$failed"
}

cmd_on() {
  [[ -n ${1:-} ]] || usage 1
  require_project "$1"
  mkdir -p "$state"
  if switched_on | grep -qx "$1"; then
    echo "$1 is already on."
  else
    echo "$1" >>"$projects_file"
    echo "On: $1's next tickets start after merges."
  fi
}

cmd_off() {
  [[ -n ${1:-} ]] || usage 1
  local rest
  rest="$(switched_on | grep -vx "$1" || true)"
  printf '%s' "${rest:+$rest$'\n'}" >"$projects_file"
  echo "Off: $1's tickets no longer start by themselves (its merged sessions are still stopped)."
}

cmd_automerge() {
  local project=${2:-}
  [[ -n $project ]] || usage 1
  mkdir -p "$state"
  case ${1:-} in
    on)
      require_project "$project"
      if auto_merged | grep -qx "$project"; then
        echo "$project already merges by itself."
      else
        echo "$project" >>"$automerge_file"
        echo "Auto-merge on: $project's ticket PRs merge by themselves once ci-gate is green."
      fi
      ;;
    off)
      local rest
      rest="$(auto_merged | grep -vx "$project" || true)"
      printf '%s' "${rest:+$rest$'\n'}" >"$automerge_file"
      echo "Auto-merge off: $project's ticket PRs wait for the owner to merge."
      ;;
    *) usage 1 ;;
  esac
}

cmd_status() {
  if ctl is-active -q "$timer.timer" 2>/dev/null; then
    echo "Timer: on, every 5 minutes"
  else
    echo "Timer: off (scripts/after-merge.sh install)"
  fi
  local on
  on="$(switched_on | paste -sd ' ' -)"
  echo "Starts tickets for: ${on:-no project (scripts/after-merge.sh on <project>)}"
  on="$(auto_merged | paste -sd ' ' -)"
  echo "Merges ticket PRs by itself for: ${on:-no project (scripts/after-merge.sh automerge on <project>)}"
  echo "Log: journalctl --user -u $timer --since today"
}

cmd_install() {
  local source_dir
  source_dir=$(cd "$(dirname "$0")" && pwd)
  mkdir -p "$state" "$units"
  [[ $source_dir == "$state" ]] || install -m 755 "$source_dir/after-merge.sh" "$state/"
  # The timer runs without a login shell, so it gets this shell's PATH (claude, gh, jq).
  cat >"$units/$timer.service" <<EOF
[Unit]
Description=Stop merged ticket sessions, start the next ai_projects tickets, alert on ticket PRs

[Service]
Type=oneshot
Environment=PATH=$PATH
Environment=AFTER_MERGE_REPO=$repo
ExecStart=$state/after-merge.sh run
EOF
  cat >"$units/$timer.timer" <<EOF
[Unit]
Description=Act on merged ai_projects ticket PRs every 5 minutes

[Timer]
OnBootSec=5min
OnUnitActiveSec=5min

[Install]
WantedBy=timers.target
EOF
  ctl daemon-reload
  ctl enable --now "$timer.timer"
  # OnUnitActiveSec counts from the service's last run, and OnBootSec has long passed on a server
  # that's been up for days, so without a first run the timer would never fire.
  ctl start --no-block "$timer.service"
  echo "Installed. Switch projects on with: scripts/after-merge.sh on <project>"
  echo "Each pass installs its scripts from tag $tag. Move it to a commit you have read:"
  echo "  git tag -f $tag origin/main && git push -f origin $tag"
}

cmd_uninstall() {
  ctl disable --now "$timer.timer" 2>/dev/null || true
  rm -f "$units/$timer.service" "$units/$timer.timer"
  ctl daemon-reload
  rm -rf "$state"
  echo "Uninstalled: the timer is off. Run stop-merged.sh and next-tickets.sh by hand again."
}

main() {
  git check-ref-format "refs/tags/$tag" || die "not a tag name: $tag (AFTER_MERGE_TAG)"
  if [[ -z $repo && ${1:-} != -h && ${1:-} != --help ]]; then
    die "no ai_projects checkout: set AFTER_MERGE_REPO, or run the script from inside one"
  fi
  case ${1:-} in
    install) cmd_install ;;
    uninstall) cmd_uninstall ;;
    on) cmd_on "${2:-}" ;;
    off) cmd_off "${2:-}" ;;
    automerge) cmd_automerge "${2:-}" "${3:-}" ;;
    status) cmd_status ;;
    run) cmd_run ;;
    -h | --help) usage 0 ;;
    *) usage 1 ;;
  esac
}

main "$@"
