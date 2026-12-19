#!/usr/bin/env bash
# Every five minutes, merge eligible tickets, resolve conflicts, stop merged sessions, start
# unblocked tickets and alert the owner. A project job in ci.yml enables both switches by
# default. Only ticket sessions cost tokens. Requires Python 3 with PyYAML to read ci.yml.
#
# Usage: scripts/after-merge.sh <command>
#   install       copy the scripts to ~/.local/state/ai-projects-after-merge, run every 5 minutes
#   uninstall     stop the timer and remove it
#   on <project>  start this project's tickets after merges (stopping happens for every project)
#   off <project> stop starting this project's tickets
#   automerge on|off <project>  merge this project's ticket PRs by themselves once ci-gate is green
#   status        show why each switch is on or off and how to see the log
#   run           one pass now (what the timer runs)
#
# Settings (environment variables, all optional):
#   AFTER_MERGE_REPO     the ai_projects checkout to work from (default: the main checkout this script
#                        is in; `install` writes it into the timer's unit, so the installed copy has it)
#   AFTER_MERGE_STATE    where opt-ins, opt-outs and script copies live (default above)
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

# Match only job IDs to project directories. Release jobs, filters and steps are not projects.
# Read data only. The executable scripts still come from the reviewed tag.
read_jobs() {
  local workflow=.github/workflows/ci.yml
  jobs=""
  if git -C "$repo" cat-file -e "origin/main:$workflow" 2>/dev/null; then
    jobs=$(git -C "$repo" show "origin/main:$workflow" | python3 -I -c '
import sys, yaml
jobs = yaml.load(sys.stdin, Loader=yaml.BaseLoader)["jobs"]
print("\n".join(jobs.keys()))
') || die "could not read CI jobs from origin/main (requires Python 3 and PyYAML)"
  fi
}

load_projects() {
  local projects project start merge compatible=1
  # An older tag (including a cached one) cannot protect owner checks. Keep manual starts only.
  if [[ $1 == status ]] || grep -Fxq '# after-merge: needs-owner' "$1/auto-merge.sh"; then
    git -C "$repo" fetch -q --no-tags origin main
    read_jobs
  else
    compatible=0 jobs=""
    echo "after-merge: automatic merges and CI defaults paused until $tag supports needs-owner" >&2
  fi
  projects=$(git -C "$repo" ls-tree -d --name-only origin/main:projects)
  starting=() merging=()
  while IFS= read -r project; do
    [[ $project =~ ^[a-z0-9][a-z0-9-]*$ ]] || continue
    start=$(setting "$projects_file" "$project")
    merge=$(setting "$automerge_file" "$project")
    if [[ ${start%%:*} == on ]]; then starting+=("$project"); fi
    if ((compatible)) && [[ ${merge%%:*} == on ]]; then merging+=("$project"); fi
    if [[ $1 == status ]]; then
      echo "$project: tickets ${start%%:*} (${start#*:}), auto-merge ${merge%%:*} (${merge#*:})"
    fi
  done <<<"$projects"
}

listed() {
  [[ -e $1 || -L $1 ]] || return 1
  local code=0
  grep -Fxq "$2" "$1" || code=$?
  ((code < 2)) || die "cannot read $1"
  return "$code"
}

setting() {
  if listed "$1.off" "$2"; then echo "off:opt-out"
  elif grep -Fxq "$2" <<<"$jobs"; then echo "on:CI job"
  elif listed "$1" "$2"; then echo "on:explicit"
  else echo "off:no CI job"
  fi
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
  load_projects "$dir"
  if ((${#merging[@]} > 0)); then
    "$dir/auto-merge.sh" "${merging[@]}" || { echo "auto-merge.sh failed"; failed=1; }
    git fetch -q origin main
    "$dir/fix-conflicts.sh" "${merging[@]}" || { echo "fix-conflicts.sh failed"; failed=1; }
  fi
  "$dir/stop-merged.sh" || { echo "stop-merged.sh failed"; failed=1; }
  for project in "${starting[@]}"; do
    "$dir/next-tickets.sh" "$project" --yes || { echo "next-tickets.sh $project failed"; failed=1; }
  done
  "$dir/pr-alerts.sh" || { echo "pr-alerts.sh failed"; failed=1; }
  return "$failed"
}

# Keep the existing opt-in files for projects without CI. An opt-out wins even if the
# project later gains a job. Put it in place before removing any older opt-in.
switch_project() { # switch_project <list> on|off <project>
  local file=$1 action=$2 project=$3 current
  [[ $project =~ ^[a-z0-9][a-z0-9-]*$ ]] || die "invalid project name: $project"
  mkdir -p "$state"
  case $action in
    on)
      git -C "$repo" fetch -q --no-tags origin main
      [[ $(git -C "$repo" cat-file -t "origin/main:projects/$project" 2>/dev/null) == tree ]] ||
        die "no project $project on origin/main"
      read_jobs
      current=$(setting "$file" "$project")
      if [[ ${current%%:*} == on ]]; then
        if [[ $file == "$projects_file" ]]; then echo "$project is already on."
        else echo "$project already merges by itself."; fi
        return
      fi
      if ! grep -Fxq "$project" <<<"$jobs"; then echo "$project" >>"$file"; fi
      if [[ -f $file.off ]]; then sed -i "/^$project$/d" "$file.off"; fi
      if [[ $file == "$projects_file" ]]; then echo "On: $project's next tickets start after merges."
      else echo "Auto-merge on: $project's eligible ticket PRs merge by themselves."; fi
      ;;
    off)
      listed "$file.off" "$project" || echo "$project" >>"$file.off"
      if [[ -f $file ]]; then sed -i "/^$project$/d" "$file"; fi
      if [[ $file == "$projects_file" ]]; then echo "Off: $project's tickets no longer start by themselves."
      else echo "Auto-merge off: $project's ticket PRs wait for the owner to merge."; fi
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
  load_projects status
  local on="${starting[*]}"
  echo "Starts tickets for: ${on:-no project (scripts/after-merge.sh on <project>)}"
  on="${merging[*]}"
  echo "Merges ticket PRs by itself for: ${on:-no project (scripts/after-merge.sh automerge on <project>)}"
  echo "Log: journalctl --user -u $timer --since today"
}

cmd_install() {
  local source_dir
  git -C "$repo" fetch -q --no-tags origin main
  read_jobs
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
  echo "Installed. CI projects default to on. Check both switches with scripts/after-merge.sh status."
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
    on|off) switch_project "$projects_file" "$1" "${2:-}" ;;
    automerge) switch_project "$automerge_file" "${2:-}" "${3:-}" ;;
    status) cmd_status ;;
    run) cmd_run ;;
    -h | --help) usage 0 ;;
    *) usage 1 ;;
  esac
}

main "$@"
