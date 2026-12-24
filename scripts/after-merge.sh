#!/usr/bin/env bash
# Merge tested ticket PRs, stop their sessions and send alerts every five minutes. It starts no
# tickets: scripts/next-tickets.sh does, by hand. CI defaults need PyYAML.
# Usage: scripts/after-merge.sh <command>
#   install       copy the scripts to ~/.local/state/ai-projects-after-merge, run every 5 minutes
#   uninstall [--purge]  remove the timer and opt-ins, keeping opt-outs unless purged
#   automerge on|off <project>  automatically merge eligible app-tested tickets
#   status        show why each project's merging is on or off and how to see the log
#   run           one pass now (what the timer runs)
#
# AFTER_MERGE_REPO defaults to the main checkout, AFTER_MERGE_STATE to the install folder above.
# AFTER_MERGE_TAG defaults to server-scripts. AFTER_MERGE_SCRIPTS overrides the tag for tests.
# Only the owner moves the tag after review. See docs/workflow.md.
set -euo pipefail

# The main checkout of the repo this script is in (a worktree's too), unless AFTER_MERGE_REPO says.
default_repo() {
  local common
  common=$(git -C "$(dirname "$0")" rev-parse --path-format=absolute --git-common-dir 2>/dev/null) || return 0
  dirname "$common"
}
source_dir=$(cd "$(dirname "$0")" && pwd)
repo="${AFTER_MERGE_REPO:-$(default_repo)}"
state="${AFTER_MERGE_STATE:-$HOME/.local/state/ai-projects-after-merge}"
tag="${AFTER_MERGE_TAG:-server-scripts}"
capability='# after-merge: needs-owner app-tested check-suites'
pass_scripts=(auto-merge.sh fix-conflicts.sh stop-merged.sh pr-alerts.sh)
units="$HOME/.config/systemd/user"
timer=ai-projects-after-merge
automerge_file="$state/auto-merge"
# Shells started outside a desktop session (ssh, cron) may not set it; systemctl --user needs it.
export XDG_RUNTIME_DIR="${XDG_RUNTIME_DIR:-/run/user/$(id -u)}"

die() { printf 'after-merge: %s\n' "$*" >&2; exit 1; }

usage() {
  awk '/^# Usage:/ {p=1} p { if (!/^# .*[^[:space:]]/) exit; sub(/^# /, ""); print }' "$0"
  exit "${1:-0}"
}

ctl() { systemctl --user "$@"; }

# Read only the job IDs from main. Executable scripts still come from the reviewed tag.
read_jobs() {
  local workflow reason
  if ! workflow=$(git -C "$repo" show origin/main:.github/workflows/ci.yml 2>/dev/null); then
    reason="cannot read workflow from git"
  elif jobs=$(python3 -I "$source_dir/ci-jobs.py" <<<"$workflow" 2>&1); then
    return
  else
    reason=${jobs##*$'\n'}
  fi
  jobs=""
  echo "after-merge: warning: origin/main ci.yml: $reason. Using explicit switches only." >&2
}

load_projects() {
  local projects project merge compatible=1
  # An interrupted installation could leave the command and its shared checks out of sync.
  if [[ $1 != status ]] && { ! grep -Fxq "$capability" "$1/auto-merge.sh" ||
    ! grep -Fxq "$capability" "$1/ticket-checks.sh"; }; then
    compatible=0
    echo "after-merge: automatic merges paused until $tag supports needs-owner and app-tested with check suites" >&2
  fi
  jobs=""
  if ((compatible)) || [[ ${2:-} == install ]]; then
    git -C "$repo" fetch -q --no-tags origin main
    read_jobs
  fi
  projects=$(git -C "$repo" ls-tree -d --name-only origin/main:projects)
  merging=()
  while IFS= read -r project; do
    [[ $project =~ ^[a-z0-9][a-z0-9-]*$ ]] || continue
    merge=$(setting "$project")
    if ((compatible)) && [[ ${merge%%:*} == on ]]; then merging+=("$project"); fi
    if [[ ${2:-} == install ]]; then
      [[ $merge != "on:CI job" ]] || printf 'after-merge: warning: %s merges ticket PRs by default. To keep it off, run:\n  scripts/after-merge.sh automerge off %s\n' "$project" "$project" >&2
    elif [[ $1 == status ]]; then
      echo "$project: auto-merge ${merge%%:*} (${merge#*:})"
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
  if listed "$automerge_file.off" "$1"; then echo "off:opt-out"
  elif listed "$automerge_file" "$1"; then echo "on:explicit"
  elif grep -Fxq "$1" <<<"$jobs"; then echo "on:CI job"
  else echo "off:no CI job"
  fi
}

# Stage the reviewed scripts together. Fetch into a separate ref to leave local tags alone.
install_from_tag() {
  local ref="refs/after-merge/$tag" commit file staging has_vm=0
  git -C "$repo" fetch -q --no-tags origin "+refs/tags/$tag:$ref" 2>/dev/null ||
    { echo "origin has no tag $tag, or it could not be fetched"; return 1; }
  commit=$(git -C "$repo" rev-parse -q --verify "$ref^{commit}") ||
    { echo "tag $tag does not point at a commit"; return 1; }
  # Older tags can still stop sessions and send alerts without the shared checks or VM stop.
  if git -C "$repo" show "$commit:scripts/auto-merge.sh" | grep -E "^# after-merge: needs-owner app-tested( |$)" >/dev/null; then
    pass_scripts+=(ticket-checks.sh)
  fi
  if [[ $(git -C "$repo" cat-file -t "$commit:scripts/stop-idle-vm.sh" 2>/dev/null) == blob ]]; then
    pass_scripts+=(emulator-vm.sh stop-idle-vm.sh)
    has_vm=1
  fi
  for file in "${pass_scripts[@]}"; do
    [[ $(git -C "$repo" cat-file -t "$commit:scripts/$file" 2>/dev/null) == blob ]] ||
      { echo "tag $tag (${commit:0:7}) has no scripts/$file"; return 1; }
  done
  # Called in a condition, where set -e is off, so each step checks its own result.
  if ! { mkdir -p "$state/scripts" && staging=$(mktemp -d "$state/scripts.XXXXXX"); }; then
    echo "could not make a folder in $state"; return 1
  fi
  for file in "${pass_scripts[@]}"; do
    if ! { git -C "$repo" show "$commit:scripts/$file" >"$staging/$file" && chmod +x "$staging/$file"; }; then
      rm -rf "$staging"; echo "could not copy scripts/$file from tag $tag"; return 1
    fi
  done
  for file in "${pass_scripts[@]}"; do
    mv "$staging/$file" "$state/scripts/$file" || { echo "could not install $file"; return 1; }
  done
  rmdir "$staging"
  if ((!has_vm)); then rm -f "$state/scripts/stop-idle-vm.sh" "$state/scripts/emulator-vm.sh"; fi
  if [[ $(cat "$state/scripts-commit" 2>/dev/null) != "$commit" ]]; then
    echo "$commit" >"$state/scripts-commit"
    echo "installed the scripts from tag $tag (${commit:0:7})" >&2
  fi
}

# Print the tagged script directory, falling back to installed copies with a warning.
scripts_dir() {
  if [[ -n ${AFTER_MERGE_SCRIPTS:-} ]]; then echo "$AFTER_MERGE_SCRIPTS"; return; fi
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
  # A slow pass (fetches, gh) must not overlap the next one and act on the same PR twice.
  exec 9>"$state/lock"
  flock -n 9 || { echo "another pass is still running"; return 0; }
  cd "$repo"
  local dir failed=0
  dir="$(scripts_dir)"
  # First, so a stale timer is reported even if it can't get through the rest of the pass.
  "$source_dir/stale-timer.sh" "$repo" "$state" "$tag" "$dir" || { echo "stale-timer.sh failed"; failed=1; }
  load_projects "$dir"
  if ((${#merging[@]} > 0)); then
    "$dir/auto-merge.sh" "${merging[@]}" || { echo "auto-merge.sh failed"; failed=1; }
    git fetch -q origin main
    "$dir/fix-conflicts.sh" "${merging[@]}" || { echo "fix-conflicts.sh failed"; failed=1; }
  fi
  "$dir/stop-merged.sh" || { echo "stop-merged.sh failed"; failed=1; }
  if [[ -x $dir/stop-idle-vm.sh ]]; then
    "$dir/stop-idle-vm.sh" || { echo "stop-idle-vm.sh failed"; failed=1; }
  elif [[ -e $HOME/.config/ai-projects/emulator-vm.env || -L $HOME/.config/ai-projects/emulator-vm.env ]]; then
    echo "after-merge: warning: $tag has no stop-idle-vm.sh; idle VM stop skipped" >&2
  fi
  "$dir/pr-alerts.sh" || { echo "pr-alerts.sh failed"; failed=1; }
  return "$failed"
}

# Keep the existing opt-in files for projects without CI. An opt-out wins even if the
# project later gains a job. Put it in place before removing any older opt-in.
cmd_automerge() { # cmd_automerge on|off <project>
  local action=$1 project=$2 file=$automerge_file current
  [[ $project =~ ^[a-z0-9][a-z0-9-]*$ ]] || die "invalid project name: $project"
  mkdir -p "$state"
  case $action in
    on)
      git -C "$repo" fetch -q --no-tags origin main
      [[ $(git -C "$repo" cat-file -t "origin/main:projects/$project" 2>/dev/null) == tree ]] ||
        die "no project $project on origin/main"
      read_jobs
      current=$(setting "$project")
      if [[ ${current%%:*} == on ]]; then
        echo "$project already merges by itself."
        return
      fi
      if ! grep -Fxq "$project" <<<"$jobs"; then echo "$project" >>"$file"; fi
      if [[ -f $file.off ]]; then sed -i "/^$project$/d" "$file.off"; fi
      echo "Auto-merge on: $project's eligible ticket PRs merge by themselves."
      ;;
    off)
      listed "$file.off" "$project" || echo "$project" >>"$file.off"
      if [[ -f $file ]]; then sed -i "/^$project$/d" "$file"; fi
      echo "Auto-merge off: $project's ticket PRs wait for the lead session to merge."
      ;;
    *) usage 1 ;;
  esac
}

cmd_status() {
  if ctl is-active -q "$timer.timer" 2>/dev/null; then echo "Timer: on, every 5 minutes"
  else echo "Timer: off (scripts/after-merge.sh install)"; fi
  load_projects status; print_projects
  echo "Log: journalctl --user -u $timer --since today"
}

print_projects() {
  echo "Merges ticket PRs by itself for: ${merging[*]:-no project (scripts/after-merge.sh automerge on <project>)}"
}

cmd_install() {
  local dir
  dir=$(scripts_dir)
  load_projects "$dir" install
  print_projects
  mkdir -p "$state" "$units"
  [[ $source_dir == "$state" ]] || install -m 755 "$source_dir/"{after-merge.sh,ci-jobs.py,stale-timer.sh} "$state/"
  # No login shell, so pass PATH on. BOARD_OWNER tells the server's merge guard which job this is.
  cat >"$units/$timer.service" <<EOF
[Unit]
Description=Merge tested ai_projects ticket PRs, stop merged ticket sessions, alert on ticket PRs

[Service]
Type=oneshot
Environment=PATH=$PATH
Environment=AFTER_MERGE_REPO=$repo
Environment=AFTER_MERGE_STATE=$state
Environment=AFTER_MERGE_TAG=$tag
Environment=BOARD_OWNER=job:ai-projects-after-merge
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
  # Start once to anchor OnUnitActiveSec on servers already up past OnBootSec.
  ctl start --no-block "$timer.service"
  echo "Installed. CI projects merge by default. Check with scripts/after-merge.sh status."
  echo "Each pass installs its scripts from tag $tag. Move it to a commit you have read:"
  echo "  git tag -f $tag origin/main && git push -f origin $tag"
}

cmd_uninstall() {
  [[ $# == 0 || ( $# == 1 && $1 == --purge ) ]] || usage 1
  ctl disable --now "$timer.timer" 2>/dev/null || true
  rm -f "$units/$timer.service" "$units/$timer.timer"
  ctl daemon-reload
  rm -rf "$state/scripts"
  rm -f "$state/"{after-merge.sh,ci-jobs.py,stale-timer.sh,stale-timer-warned,stale-timer-alerted,scripts-commit,lock} "$automerge_file"
  # Start switches kept here by older versions.
  rm -f "$state/projects" "$state/projects.off"
  if [[ ${1:-} == --purge ]]; then rm -f "$automerge_file.off"; fi
  echo "Uninstalled: the timer is off. Run stop-merged.sh by hand again."
}

main() {
  git check-ref-format "refs/tags/$tag" || die "not a tag name: $tag (AFTER_MERGE_TAG)"
  [[ -z $repo && ${1:-} != -h && ${1:-} != --help ]] &&
    die "no ai_projects checkout: set AFTER_MERGE_REPO, or run the script from inside one"
  case ${1:-} in
    install) cmd_install ;;
    uninstall) shift; cmd_uninstall "$@" ;;
    automerge) cmd_automerge "${2:-}" "${3:-}" ;;
    status) cmd_status ;;
    run) cmd_run ;;
    -h | --help) usage 0 ;;
    *) usage 1 ;;
  esac
}

main "$@"
