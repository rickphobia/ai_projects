#!/usr/bin/env bash
# One chat on the shared VM emulator at a time, first come first served. Take the lock before
# booting and release it after the check: the helpers that change the emulator refuse without it.
# Usage: bash helpers/emulator-lock.sh acquire [NAME [WAIT_S]] | release [NAME] | who
#
# NAME defaults to EMULATOR_LOCK_NAME, else to this worktree's folder name. WAIT_S defaults to 540.
# acquire exits 1 when the wait is over; asking again within 15 minutes keeps your place in line.
#
# A holder whose chat has closed is cleared by whoever is waiting. A chat that is still open never
# is, however quiet. A holder outside Claude, Codex or agy (a person in a terminal) has no chat to
# watch: that lock stays until somebody runs `release NAME`.
#
# Settings: EMU_LOCK_STATE (folder every chat and the timer must share, default emulator-lock/ in
# the after-merge timer's state folder), EMU_LOCK_POLL (seconds between looks, default 5).
set -euo pipefail

lock_helpers="$(CDPATH='' cd -- "$(dirname -- "$(readlink -f -- "${BASH_SOURCE[0]}")")" && pwd -P)"
# shellcheck source=/dev/null
source "$lock_helpers/../../../../scripts/emulator-vm.sh"

emulator_lock_name() {
  local root
  root="$(CDPATH='' cd -- "$lock_helpers/../../../.." && pwd -P)"
  root="${root##*/}"
  printf '%s\n' "${EMULATOR_LOCK_NAME:-${root//[^A-Za-z0-9_-]/-}}"
}

# The chat this shell belongs to: the nearest Claude, Codex or agy process above it.
chat_process() {
  local pid=$$ stat
  while ((pid > 1)); do
    case $(cat "/proc/$pid/comm" 2>/dev/null) in
      claude | claude.exe | codex | agy) process_identity "$pid"; return ;;
    esac
    stat=$(cat "/proc/$pid/stat" 2>/dev/null) || return 1
    read -r _ pid _ <<<"${stat##*) }"
  done
  return 1
}

# Runs a command alone, so two chats never clear or take the lock together.
in_turn() {
  local dir
  dir=$(emulator_lock_dir)
  mkdir -p "$dir/emulator.queue"
  (
    flock -w 10 9 || { echo "error: emulator.guard is stuck in $dir" >&2; exit 1; }
    "$@" 9>&-
  ) 9>"$dir/emulator.guard"
}

log_turn() {
  printf '%s\n' "$1"
  printf '%s %s\n' "$(date '+%F %T')" "$1" >>"$(emulator_lock_dir)/emulator.log"
}

# Beside the lock folder, not in it: the script this grew from removes that folder with rmdir.
record_chat() {
  local dir chat
  dir=$(emulator_lock_dir)
  if chat=$(chat_process); then
    printf '%s %s\n' "$(emulator_lock_id)" "$chat" >"$dir/emulator.holder"
  else
    rm -f "$dir/emulator.holder"
  fi
}

free_lock() {
  local dir
  dir=$(emulator_lock_dir)
  rm -f "$dir/emulator.holder" "$dir/emulator.lock/owner"
  rmdir "$dir/emulator.lock"
}

# Succeeds when NAME holds the lock. Watches this chat from now on if the recorded one has closed.
keep_lock() {
  [[ $(emulator_lock_owner) == "$1" ]] || return 1
  if ! emulator_lock_chat >/dev/null || emulator_lock_gone; then record_chat; fi
}

waiting() {
  find "$(emulator_lock_dir)/emulator.queue" -type f -newermt '-20 seconds' -printf '%f\n' | sort
}

# One look: clear a closed holder, then take the lock if it is free and PLACE is first in line.
try_lock() {
  local name=$1 place=$2 dir holder
  dir=$(emulator_lock_dir)
  if emulator_lock_gone; then
    holder=$(emulator_lock_holder)
    free_lock
    log_turn "cleared $holder: its chat is closed"
  fi
  [[ $(waiting | head -n 1) == "$place" ]] || return 1
  mkdir "$dir/emulator.lock" 2>/dev/null || return 1
  echo "$name" >"$dir/emulator.lock/owner"
  record_chat
  rm -f "$dir/emulator.queue/$place"
  log_turn "acquired by $name"
}

acquire_lock() {
  local name=$1 wait_s=$2 dir place end
  if in_turn keep_lock "$name"; then echo "already yours"; return 0; fi
  dir=$(emulator_lock_dir)
  end=$(($(date +%s) + wait_s))
  # A place is a file named by arrival time, touched at every look, so one that stopped looking
  # is passed over.
  find "$dir/emulator.queue" -type f -mmin +15 -delete
  place=$(find "$dir/emulator.queue" -type f -name "*.$name" -printf '%f\n' | sort | head -n 1)
  [[ -n $place ]] || place="$(date +%s%N).$name"
  while :; do
    touch "$dir/emulator.queue/$place"
    if in_turn try_lock "$name" "$place"; then return 0; fi
    if (($(date +%s) >= end)); then
      echo "busy: held by $(emulator_lock_holder); in line: $(waiting | sed 's/^[0-9]*\.//' | tr '\n' ' ')" >&2
      return 1
    fi
    sleep "${EMU_LOCK_POLL:-5}"
  done
}

release_lock() {
  local owner
  owner=$(emulator_lock_owner)
  [[ $owner == "$1" ]] || { echo "not yours: ${owner:-nobody} holds it" >&2; return 1; }
  free_lock
  log_turn "released by $1"
}

show_lock() {
  local holder note=""
  holder=$(emulator_lock_holder)
  if [[ -z $holder ]]; then
    echo free
  else
    if emulator_lock_gone; then
      note="; its chat is closed, so the next in line takes it"
    elif ! emulator_lock_chat >/dev/null; then
      note="; no chat to watch, so release it by hand if it is forgotten"
    fi
    echo "$holder$note"
  fi
  waiting | sed 's/^[0-9]*\./in line: /'
}

# For the helpers that change the emulator. A local emulator belongs to whoever runs it: no lock.
require_emulator_lock() {
  vm_configured || return 0
  local name holder
  name=$(emulator_lock_name)
  if in_turn keep_lock "$name"; then return 0; fi
  holder=$(emulator_lock_holder)
  printf 'error: %s has no turn on the shared emulator: %s. Get in line first:\n  bash %s acquire %s\n' \
    "$name" "${holder:-nobody holds it}" "$lock_helpers/emulator-lock.sh" "$name" >&2
  return 1
}

usage() {
  echo 'usage: bash helpers/emulator-lock.sh acquire [NAME [WAIT_S]] | release [NAME] | who' >&2
  exit 2
}

main() {
  local command=${1:-} name=${2:-$(emulator_lock_name)} wait_s=${3:-540}
  [[ $name =~ ^[A-Za-z0-9_-]+$ && $wait_s =~ ^[0-9]+$ ]] || usage
  case $command in
    acquire) (($# <= 3)) || usage; acquire_lock "$name" "$wait_s" ;;
    release) (($# <= 2)) || usage; in_turn release_lock "$name" ;;
    who) (($# == 1)) || usage; in_turn show_lock ;;
    *) usage ;;
  esac
}

if [[ ${BASH_SOURCE[0]} == "$0" ]]; then main "$@"; fi
