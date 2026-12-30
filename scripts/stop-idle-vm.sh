#!/usr/bin/env bash
# Stop the VM of each RickNotes emulator, and close its tunnel, once nobody has held that tablet, or
# waited for one, for EMULATOR_VM_IDLE_GRACE seconds (600). The tablet's lock alone decides.
# Remember each successful stop until a new turn or waiter, or for EMULATOR_VM_STOP_AGAIN
# seconds (3600) in case someone starts the machine outside the launcher.
# Does nothing without ~/.config/ai-projects/emulator-vm.env.
# Usage: scripts/stop-idle-vm.sh
set -euo pipefail

usage() {
  awk '/^# Usage:/ {p=1} p { if (!/^# .*[^[:space:]]/) exit; sub(/^# /, ""); print }' "$0"
  exit "${1:-0}"
}

if (($# > 0)); then
  case $1 in
    -h | --help) (($# == 1)) && usage 0 ;;
  esac
  usage 1
fi

source_dir="$(CDPATH='' cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)"
# shellcheck source=/dev/null
source "$source_dir/emulator-vm.sh"

# Returns 0 if the tablet's VM must stay on, 1 if it may stop, 2 if that can't be told. The first
# pass that finds it idle starts the clock, and a new holder clears it. Those who wait keep it on
# only while the lock would give it to them.
# shellcheck disable=SC2154 # set in emulator-vm.sh
tablet_busy() {
  local idle=$1 stopped=$2 holder since
  mkdir -p "${idle%/*}" || return 2
  holder=$(emulator_lock_holder "$tablet_name")
  if [[ -n $holder ]] && ! emulator_lock_gone "$tablet_name"; then
    rm -f "$idle" "$stopped" || return 2
    echo "Keeping VM running: $tablet_name is held by $holder."
    return 0
  fi
  if [[ -n $(emulator_waiting) ]] && ! tablet_out_of_use "$tablet_name" >/dev/null; then
    rm -f "$idle" "$stopped" || return 2
    echo "Keeping VM running: a chat waits for $tablet_name."
    return 0
  fi
  if ! since=$(stat -c %Y "$idle" 2>/dev/null); then
    touch "$idle" || return 2
    since=$(date +%s)
  fi
  if (($(date +%s) - since < ${EMULATOR_VM_IDLE_GRACE:-600})); then
    echo "Keeping VM running: $tablet_name has been idle since $(date -d "@$since" +%H:%M)."
    return 0
  fi
  return 1
}

# A start holds the VM's lock for minutes, so a busy lock means a VM in use, not trouble. Fails only
# once every pass for EMULATOR_VM_BUSY_LIMIT seconds (3600) found it busy: no start takes that long.
# shellcheck disable=SC2154 # set in emulator-vm.sh
lock_busy() { # FILE that keeps when it was first found busy
  local since
  if ! since=$(stat -c %Y "$1" 2>/dev/null); then
    touch "$1" || return 1
    since=$(date +%s)
  fi
  if (($(date +%s) - since >= ${EMULATOR_VM_BUSY_LIMIT:-3600})); then
    echo "stop-idle-vm: $tablet_vm_lock has been held since $(date -d "@$since" '+%F %H:%M'); leaving VM running" >&2
    return 1
  fi
  echo "Keeping VM running: $tablet_name is being started or stopped ($tablet_vm_lock is held)."
}

# A turn between passes removes the idle clock. The next clock is newer than the old stop.
recently_stopped() { # IDLE STOPPED
  local since now time
  [[ -f $2 && $2 -nt $1 ]] || return 1
  since=$(stat -c %Y "$2") || return 1
  now=$(date +%s) || return 1
  ((now >= since && now - since < ${EMULATOR_VM_STOP_AGAIN:-3600})) || return 1
  time=$(date -d "@$since" +%H:%M) || return 1
  echo "$tablet_name has been off since $time."
}

# Called in a test, where `set -e` is off: every step checks its own.
# shellcheck disable=SC2154 # set in emulator-vm.sh
stop_if_idle() { # TABLET STATE_DIR
  use_tablet "$1"
  load_emulator_vm || return 1
  (
    busy_rc=0
    if ! flock -w "${EMULATOR_VM_LOCK_WAIT:-30}" -x 8; then
      lock_busy "$2/$tablet_vm_lock.busy" || exit 1
      exit 0
    fi
    rm -f "$2/$tablet_vm_lock.busy"
    dir=$(emulator_lock_dir "$tablet_name") || exit 1
    idle="$dir/emulator.idle"
    stopped="$dir/emulator.stopped"
    tablet_busy "$idle" "$stopped" || busy_rc=$?
    case $busy_rc in
      0) exit 0 ;;
      1)
        if recently_stopped "$idle" "$stopped"; then exit 0; fi
        stop_emulator_vm || exit 1
        touch "$stopped" || exit 1
        ;;
      *) exit 1 ;;
    esac
  ) 8>"$2/$tablet_vm_lock"
}

# shellcheck disable=SC2154 # set in emulator-vm.sh
main() {
  local state tablet failed=0
  vm_configured || return 0
  state=$(emulator_vm_state_dir)
  mkdir -p "$state"
  # One tablet's trouble leaves the others' machines no less idle.
  for tablet in "${emulator_tablets[@]}"; do
    stop_if_idle "$tablet" "$state" || failed=1
  done
  return "$failed"
}

main "$@"
