#!/usr/bin/env bash
# Previews on the server are off: the server never fetches or builds pull request code, because a
# build runs that code as the server's user and the repo is public. RickNotes gets a Preview APK
# from CI; a project with something to look at gets an Artifact link from its session.
#
# What is left cleans up after the old previews. The timer installed before that change runs
# `previews.sh sync` every minute from its own copy, which this version replaces once and never
# refreshes again: it copies nothing from main and asks GitHub nothing.
#
# Usage: scripts/previews.sh <command>
#   sync       stop every preview still running (what the old timer runs)
#   uninstall  switch the timer off for good, stop every preview, remove its units and state
set -euo pipefail

state="$HOME/.local/state/ai-projects-previews"
units="$HOME/.config/systemd/user"
timer=ai-projects-previews
# Shells started outside a desktop session (ssh, cron) may not set it; systemctl --user needs it.
export XDG_RUNTIME_DIR="${XDG_RUNTIME_DIR:-/run/user/$(id -u)}"

usage() {
  sed -n '11,12p' "$0" | sed 's/^# \{0,1\}//'
  exit "${1:-0}"
}

ctl() { systemctl --user "$@"; }

# The PR numbers of the try-pr-<N> preview units systemd still knows, running or failed.
preview_numbers() {
  ctl list-units --all --plain --no-legend 'try-pr-*.service' | sed -n -E 's/^try-pr-([0-9]+)\.service.*/\1/p'
}

stop_unit() {
  ctl stop "try-pr-$1.service" 2>/dev/null || true
  ctl reset-failed "try-pr-$1.service" 2>/dev/null || true
}

# Stops every preview and forgets the ones stopped by hand; prints a line for each it stops.
stop_previews() {
  local n
  for n in $(preview_numbers); do
    stop_unit "$n"
    echo "PR #$n: preview stopped"
  done
  rm -f "$state"/stopped-*
}

cmd_sync() {
  local stopped
  stopped=$(stop_previews)
  # Said only when there was something to stop, so the every-minute log stays quiet afterwards.
  if [[ -n $stopped ]]; then
    printf '%s\n' "$stopped"
    echo "Previews on the server are off. Switch this timer off for good: scripts/previews.sh uninstall"
  fi
}

cmd_uninstall() {
  ctl disable --now "$timer.timer" 2>/dev/null || true
  stop_previews
  rm -f "$units/$timer.service" "$units/$timer.timer"
  ctl daemon-reload
  rm -rf "$state"
  echo "Uninstalled: the previews timer is off and every preview is stopped."
}

main() {
  case ${1:-} in
    sync) cmd_sync ;;
    uninstall) cmd_uninstall ;;
    install | list | stop)
      echo "previews: previews are off; the server builds no pull request (see docs/workflow.md)" >&2
      exit 1
      ;;
    -h | --help) usage 0 ;;
    *) usage 1 ;;
  esac
}

main "$@"
