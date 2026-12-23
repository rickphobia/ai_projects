#!/usr/bin/env bash
# Stop the configured RickNotes emulator VM and close its tunnel when no RickNotes ticket session
# (working/blocked background ricknotes-<NN>) and no awake registered builder is running, and no
# open chat holds the emulator's lock. A further tablet's VM goes by its own lock alone: it stops
# once nobody has held that tablet, or waited for one, for EMULATOR_VM_IDLE_GRACE seconds (600).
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

# Read one line without trimming whitespace or allowing multi-line files.
read_whole_number() {
  local file=$1 raw
  [[ -f $file && ! -L $file && -r $file ]] || return 1
  raw="$(cat "$file" && printf x)" || return 1
  raw="${raw%x}"
  raw="${raw%$'\n'}"
  [[ $raw =~ ^[0-9]+$ ]] || return 1
  raw="${raw#"${raw%%[!0]*}"}"
  printf '%s\n' "${raw:-0}"
}

# Print active background session names from the same `claude agents --json` shape as next-tickets.sh.
read_active_sessions() {
  local raw parsed
  if ! command -v claude >/dev/null 2>&1; then
    echo "stop-idle-vm: cannot read session inventory (claude is not installed); leaving VM running" >&2
    return 1
  fi
  if ! command -v jq >/dev/null 2>&1; then
    echo "stop-idle-vm: cannot read session inventory (jq is not installed); leaving VM running" >&2
    return 1
  fi
  if ! raw=$(timeout "${EMULATOR_VM_CLAUDE_TIMEOUT:-30}" claude agents --json); then
    echo "stop-idle-vm: cannot read session inventory (claude agents --json failed); leaving VM running" >&2
    return 1
  fi
  if ! parsed=$(jq -r -s 'if length == 1 and (.[0] | type == "array") then .[0][] |
    select(.kind == "background" and (.state == "working" or .state == "blocked")) |
    .name // empty else error("expected JSON array") end' <<<"$raw" 2>/dev/null); then
    echo "stop-idle-vm: cannot parse session inventory (claude agents --json); leaving VM running" >&2
    return 1
  fi
  printf '%s\n' "$parsed"
}

# Return 0 if the VM must stay running (active ticket session, lock holder or awake/malformed builder),
# 1 if it is safe to stop, or 2 if the session inventory could not be read.
ricknotes_busy() {
  local builders_dir=$1 sessions name holder pid_file sleep_file pid wake now
  if ! sessions=$(read_active_sessions); then
    return 2
  fi
  while IFS= read -r name; do
    if [[ $name =~ ^ricknotes-[0-9]+$ ]]; then
      echo "Keeping VM running: active RickNotes ticket session $name."
      return 0
    fi
  done <<<"$sessions"

  # shellcheck disable=SC2154 # set in emulator-vm.sh
  holder=$(emulator_lock_holder "$tablet_name")
  if [[ -n $holder ]] && ! emulator_lock_gone "$tablet_name"; then
    echo "Keeping VM running: $tablet_name is held by $holder."
    return 0
  fi

  [[ -d $builders_dir ]] || return 1
  now=$(date +%s)
  for pid_file in "$builders_dir"/*.pid; do
    [[ -e $pid_file || -L $pid_file ]] || continue
    name=${pid_file##*/}
    name=${name%.pid}
    if ! pid=$(read_whole_number "$pid_file") || ((${#pid} > 10 || pid == 0)); then
      echo "stop-idle-vm: warning: malformed builder marker $pid_file; counting $name as awake" >&2
      return 0
    fi
    if ! kill -0 "$pid" 2>/dev/null && [[ ! -d /proc/$pid ]]; then
      continue
    fi
    sleep_file="$builders_dir/$name.sleep"
    if [[ ! -e $sleep_file && ! -L $sleep_file ]]; then
      echo "Keeping VM running: builder $name (pid $pid) is awake."
      return 0
    fi
    if ! wake=$(read_whole_number "$sleep_file") || ((${#wake} > 18)); then
      echo "stop-idle-vm: warning: malformed sleep marker $sleep_file; counting $name as awake" >&2
      return 0
    fi
    if ((wake <= now)); then
      echo "Keeping VM running: builder $name sleep expired at $wake."
      return 0
    fi
  done
  return 1
}

# The same answers for a further tablet. The first pass that finds it idle starts the clock, and a
# new holder clears it. Those who wait keep it on only while the lock would give it to them.
# shellcheck disable=SC2154 # set in emulator-vm.sh
extra_tablet_busy() {
  local holder idle since
  idle="$(emulator_lock_dir "$tablet_name")/emulator.idle"
  mkdir -p "${idle%/*}" || return 2
  holder=$(emulator_lock_holder "$tablet_name")
  if [[ -n $holder ]] && ! emulator_lock_gone "$tablet_name"; then
    rm -f "$idle"
    echo "Keeping VM running: $tablet_name is held by $holder."
    return 0
  fi
  if [[ -n $(emulator_waiting) ]] && ! tablet_out_of_use "$tablet_name" >/dev/null; then
    rm -f "$idle"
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

# Called in a test, where `set -e` is off: every step checks its own.
# shellcheck disable=SC2154 # set in emulator-vm.sh
stop_if_idle() { # TABLET STATE_DIR
  use_tablet "$1"
  load_emulator_vm || return 1
  (
    busy_rc=0
    flock -w "${EMULATOR_VM_LOCK_WAIT:-30}" -x 8 || {
      echo "stop-idle-vm: timed out waiting for $tablet_vm_lock; leaving VM running" >&2
      exit 1
    }
    if [[ $1 == "${emulator_tablets[0]}" ]]; then
      ricknotes_busy "$2/builders" || busy_rc=$?
    else
      extra_tablet_busy || busy_rc=$?
    fi
    case $busy_rc in
      0) exit 0 ;;
      1) stop_emulator_vm ;;
      *) exit 1 ;;
    esac
  ) 8>"$2/$tablet_vm_lock"
}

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
