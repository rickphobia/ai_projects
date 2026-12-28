#!/usr/bin/env bash
# One chat on each shared VM emulator at a time, first come first served. Take the lock before
# booting and release it after the check: the helpers that change the emulator refuse without it.
# Usage: bash helpers/emulator-lock.sh acquire [NAME [WAIT_S]] | release [NAME] | who | waits
#        bash helpers/emulator-lock.sh run COMMAND [ARG...]
#
# run gives your own adb script the tablet you hold: plain adb in it reaches that one and no other,
# and $ANDROID_SERIAL is its serial. waits sums up, day by day, how long chats waited and held.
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
# The tablets are the settings files emulator-vm.sh finds.
set -euo pipefail

lock_helpers="$(CDPATH='' cd -- "$(dirname -- "$(readlink -f -- "${BASH_SOURCE[0]}")")" && pwd -P)"
# shellcheck source=/dev/null
source "$lock_helpers/../../../../scripts/emulator-vm.sh"
# shellcheck source=/dev/null
source "$lock_helpers/github-tablet.sh"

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
  dir=$(emulator_lock_dir "$1")
  if chat=$(chat_process); then
    printf '%s %s\n' "$(emulator_lock_id "$1")" "$chat" >"$dir/emulator.holder"
  else
    rm -f "$dir/emulator.holder"
  fi
}

free_lock() {
  local dir
  dir=$(emulator_lock_dir "$1")
  rm -f "$dir/emulator.holder" "$dir/emulator.lock/owner"
  rmdir "$dir/emulator.lock"
}

# Prints the tablet NAME holds, or fails.
held_tablet() {
  local tablet
  # shellcheck disable=SC2154 # set in emulator-vm.sh
  for tablet in "${emulator_tablets[@]}"; do
    if [[ $(emulator_lock_owner "$tablet") == "$1" ]]; then echo "$tablet"; return 0; fi
  done
  return 1
}

# The same, and watches this chat from now on if the recorded one has closed.
keep_lock() {
  local tablet
  tablet=$(held_tablet "$1") || return 1
  if ! emulator_lock_chat "$tablet" >/dev/null || emulator_lock_gone "$tablet"; then record_chat "$tablet"; fi
  echo "$tablet"
}

# " (held 185 s)", for the log.
held_for() {
  local since
  since=$(stat -c '%Y' "$(emulator_lock_dir "$1")/emulator.lock/owner" 2>/dev/null) || return 0
  printf ' (held %d s)' $(($(date +%s) - since))
}

# One look: clear closed holders, then take the first free tablet if PLACE is first in line.
try_lock() {
  local name=$1 place=$2 tablet dir holder held
  for tablet in "${emulator_tablets[@]}"; do
    if emulator_lock_gone "$tablet"; then
      holder=$(emulator_lock_holder "$tablet")
      held=$(held_for "$tablet")
      free_lock "$tablet"
      log_turn "cleared $holder from $tablet: its chat is closed$held"
    fi
  done
  [[ $(emulator_waiting | head -n 1) == "$place" ]] || return 1
  for tablet in "${emulator_tablets[@]}"; do
    dir=$(emulator_lock_dir "$tablet")
    [[ ! -e $dir/emulator.lock ]] || continue
    if tablet_out_of_use "$tablet" >/dev/null; then continue; fi
    mkdir -p "$dir"
    mkdir "$dir/emulator.lock" 2>/dev/null || continue
    echo "$name" >"$dir/emulator.lock/owner"
    record_chat "$tablet"
    rm -f "$(emulator_lock_dir)/emulator.queue/$place" "$dir/emulator.idle"
    log_turn "acquired by $name: $tablet (waited $(($(date +%s) - ${place%%.*} / 1000000000)) s)"
    return 0
  done
  return 1
}

acquire_lock() {
  local name=$1 wait_s=$2 dir place end tablet
  if tablet=$(in_turn keep_lock "$name"); then echo "already yours: $tablet"; return 0; fi
  if tablets_on_github; then exec python3 "$lock_helpers/drive-on-github.py" acquire "$name" "$wait_s"; fi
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
      echo "busy: $(list_holders); in line: $(emulator_waiting | sed 's/^[0-9]*\.//' | tr '\n' ' ')" >&2
      return 1
    fi
    sleep "${EMU_LOCK_POLL:-5}"
  done
}

release_lock() {
  local tablet held
  tablet=$(held_tablet "$1") || { echo "not yours: $(list_holders)" >&2; return 1; }
  held=$(held_for "$tablet")
  free_lock "$tablet"
  log_turn "released by $1: $tablet$held"
}

list_holders() {
  local tablet holder note
  for tablet in "${emulator_tablets[@]}"; do
    holder=$(emulator_lock_holder "$tablet") note=""
    if emulator_lock_gone "$tablet"; then
      note="; its chat is closed, so the next in line takes it"
    elif [[ -n $holder ]] && ! emulator_lock_chat "$tablet" >/dev/null; then
      note="; no chat to watch, so release it by hand if it is forgotten"
    elif [[ -z $holder ]] && note=$(tablet_out_of_use "$tablet"); then
      note=", but out of use: $note"
    fi
    echo "$tablet: ${holder:-free}$note"
  done
}

show_lock() {
  list_holders
  emulator_waiting | sed 's/^[0-9]*\./in line: /'
  if github_any_session; then github_drive_cmd who; fi
}

# Per day: how many turns, and how long chats waited for one and held it.
show_waits() {
  local log
  log="$(emulator_lock_dir)/emulator.log"
  [[ -e $log ]] || { echo "no turns yet"; return 0; }
  awk '
    function minutes(total, count) { return count ? sprintf("%.0f", total / count / 60) : "?" }
    match($0, /\((waited|held) [0-9]+ s\)$/) {
      split(substr($0, RSTART + 1), part, " ")
      kind = part[1]; day = $1
      if (!(day in seen)) { seen[day]; days[++n] = day }
      count[day, kind]++; sum[day, kind] += part[2]
      if (part[2] + 0 > most[day, kind] + 0) most[day, kind] = part[2]
    }
    END {
      for (i = 1; i <= n; i++) {
        day = days[i]
        printf "%s: %d turns; waited %s min on average, %.0f at most; held %s min on average, %.0f at most\n",
          day, count[day, "waited"], minutes(sum[day, "waited"], count[day, "waited"]), most[day, "waited"] / 60,
          minutes(sum[day, "held"], count[day, "held"]), most[day, "held"] / 60
      }
    }' "$log"
}

# For the helpers that change the emulator: go on only with a turn, and only on the tablet it is
# for. A local emulator belongs to whoever runs it: no lock.
require_emulator_lock() {
  vm_configured || return 0
  local name tablet
  name=$(emulator_lock_name)
  if tablet=$(in_turn keep_lock "$name"); then use_tablet "$tablet"; return 0; fi
  if tablets_on_github; then
    printf 'error: no Cloud machine may start. Put the steps in one script and send it with:\n  bash %s run bash my-drive.sh\nThe helpers work inside that script.\n' \
      "$lock_helpers/emulator-lock.sh" >&2
    return 1
  fi
  printf 'error: %s has no turn on the shared emulator (%s). Get in line first:\n  bash %s acquire %s\n' \
    "$name" "$(list_holders)" "$lock_helpers/emulator-lock.sh" "$name" >&2
  return 1
}

# For the helpers that only read. Without a turn they may look at a lone tablet, but with several
# nothing says which one is meant.
use_held_tablet() {
  if several_tablets; then require_emulator_lock; fi
}

# The machine of the tablet this chat got won't start: back in line, for another tablet.
give_back_tablet() {
  [[ ${1:-} == force ]] || several_tablets || return 0
  in_turn release_lock "$(emulator_lock_name)" >&2
  echo "Your turn on it is over. Run acquire again for another tablet." >&2
}

run_on_tablet() {
  (($# > 0)) || usage
  local name tablet
  name=$(emulator_lock_name)
  if vm_configured && tablet=$(in_turn keep_lock "$name"); then
    use_tablet "$tablet"
  elif tablets_on_github; then
    exec python3 "$lock_helpers/drive-on-github.py" run "$name" "$@"
  else
    require_emulator_lock
  fi
  if [[ -n $tablet_serial ]] && vm_configured; then export ANDROID_SERIAL=$tablet_serial; fi
  # The helpers' adb first: an older one on PATH lacks options that scripts use.
  # shellcheck source=/dev/null
  source "$lock_helpers/emulator-serial.sh"
  local adb
  adb=$(resolve_adb_bin)
  if [[ $(command -v adb) != "$adb" ]]; then export PATH="${adb%/*}:$PATH"; fi
  exec "$@"
}

usage() {
  echo 'usage: bash helpers/emulator-lock.sh acquire [NAME [WAIT_S]] | release [NAME] | who | waits | run COMMAND [ARG...]' >&2
  exit 2
}

main() {
  if [[ ${1:-} == run ]]; then run_on_tablet "${@:2}"; fi
  local command=${1:-} name=${2:-$(emulator_lock_name)} wait_s=${3:-540}
  [[ $name =~ ^[A-Za-z0-9_-]+$ && $wait_s =~ ^[0-9]+$ ]] || usage
  case $command in
    acquire) (($# <= 3)) || usage; acquire_lock "$name" "$wait_s" ;;
    release)
      (($# <= 2)) || usage
      if github_has_session "$name"; then
        in_turn release_lock "$name" 2>/dev/null || true
        github_drive_cmd release "$name"
      else
        in_turn release_lock "$name"
      fi ;;
    who) (($# == 1)) || usage; in_turn show_lock ;;
    waits) (($# == 1)) || usage; show_waits ;;
    *) usage ;;
  esac
}

if [[ ${BASH_SOURCE[0]} == "$0" ]]; then main "$@"; fi
