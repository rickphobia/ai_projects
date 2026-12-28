#!/usr/bin/env bash
# Sourced by the RickNotes helpers and timer. The owner supplies the settings: this file for the
# first tablet, emulator-vm-2.env (to -9) beside it for each further one.
vm_config="$HOME/.config/ai-projects/emulator-vm.env"

# Every tablet, the first one first. Each has its own settings file and its own lock.
emulator_tablets=(ricknotes-tablet)

vm_configured() {
  [[ -e $vm_config || -L $vm_config ]]
}

list_extra_tablets() {
  local number
  for number in {2..9}; do
    if [[ -e ${vm_config%.env}-$number.env ]]; then emulator_tablets+=("ricknotes-tablet-$number"); fi
  done
}
if vm_configured; then list_extra_tablets; fi

several_tablets() {
  ((${#emulator_tablets[@]} > 1))
}

# Points everything below, and adb in this shell, at one tablet. A lone tablet keeps adb's usual
# server and ports. With several, each has its own adb server that knows no other tablet, and none
# is on the usual port: an adb command that names no tablet then finds nothing, instead of
# somebody else's. adb looks for emulators on ports 5555 to 5585 by itself, so that is off.
use_tablet() { # TABLET
  local number=1 suffix=""
  if [[ $1 =~ -([2-9])$ ]]; then number=${BASH_REMATCH[1]} suffix="-$number"; fi
  tablet_name=$1
  tablet_config="${vm_config%.env}$suffix.env"
  tablet_vm_lock="emulator-vm$suffix.lock"
  tablet_tunnel=emu-tunnel
  tablet_console_port=5554
  if several_tablets; then
    tablet_tunnel="emu-tunnel-$number"
    tablet_console_port=$((5644 + 10 * number))
    export ANDROID_ADB_SERVER_PORT=$((5140 + number)) ADB_LOCAL_TRANSPORT_MAX_PORT=5553
  fi
  tablet_adb_port=$((tablet_console_port + 1))
  tablet_serial="emulator-$tablet_console_port"
}

# For what only asks about an emulator on this machine: with several tablets, `run` may have
# pointed this shell's adb at one of them.
use_local_adb() {
  if several_tablets; then unset ANDROID_ADB_SERVER_PORT ADB_LOCAL_TRANSPORT_MAX_PORT ANDROID_SERIAL; fi
}

tablet_serial="" # with several tablets, none until use_tablet
if ! several_tablets; then use_tablet "${emulator_tablets[0]}"; fi

load_emulator_vm() {
  local line key value
  local assignment="^(export[[:space:]]+)?EMULATOR_VM_(INSTANCE|ZONE|PROJECT)=([\"']?)([a-z0-9][a-z0-9-]*)\\3$"
  # Which gcloud login the tablet's account needs, and a command that says whether it may start.
  local folder="^(export[[:space:]]+)?EMULATOR_VM_(GCLOUD_CONFIG)=([\"']?)(/[A-Za-z0-9/._-]+)\\3$"
  local command="^(export[[:space:]]+)?EMULATOR_VM_(START_CHECK)=([\"'])(.+)\\3$"
  local instance="" zone="" project=""
  vm_login=() vm_start_check=""
  while IFS= read -r line || [[ -n $line ]]; do
    [[ $line =~ ^[[:space:]]*(#|$) ]] && continue
    if [[ ! $line =~ $assignment && ! $line =~ $folder && ! $line =~ $command ]]; then
      echo "Invalid emulator VM config. Check its assignments." >&2
      return 1
    fi
    key=${BASH_REMATCH[2]}
    value=${BASH_REMATCH[4]}
    case $key in
      INSTANCE) instance=$value ;;
      ZONE) zone=$value ;;
      PROJECT) project=$value ;;
      GCLOUD_CONFIG) vm_login=(env "CLOUDSDK_CONFIG=$value") ;;
      START_CHECK) vm_start_check=$value ;;
    esac
  done <"$tablet_config"
  if [[ -z $instance || -z $zone || -z $project ]]; then
    echo "Missing emulator VM instance, zone or project." >&2
    return 1
  fi
  vm_args=("$instance" "--zone=$zone" "--project=$project" -q)
}

# Fails, and prints why on one line, when the tablet's own start check says no.
vm_may_start() {
  local why rc=0
  [[ -n $vm_start_check ]] || return 0
  why=$(timeout "${EMULATOR_VM_CHECK_TIMEOUT:-5}" bash -c "$vm_start_check" 2>&1) || rc=$?
  ((rc != 0)) || return 0
  echo "its start check says no (${why##*$'\n'})"
  return "$rc"
}

tunnel_running() {
  tmux has-session -t "=$tablet_tunnel" 2>/dev/null
}

close_emulator_tunnel() {
  if tunnel_running; then tmux kill-session -t "=$tablet_tunnel"; fi
}

# A local AVD can use the same serial. A tmux retry loop alone proves nothing.
vm_device() {
  [[ -n $tablet_serial && $1 == "$tablet_serial" && -e $tablet_config ]] && tunnel_running &&
    ss -H -ltnp "sport = :$tablet_adb_port" | grep -F '"ssh",' >/dev/null
}

emulator_vm_state_dir() {
  printf '%s\n' "${AFTER_MERGE_STATE:-$HOME/.local/state/ai-projects-after-merge}"
}

# --- whose turn it is on a shared emulator ---
# The first tablet's lock is in the folder itself, beside the line and the log all tablets share.
# emulator.lock/owner holds one name. emulator.holder beside it records that chat's process, for
# exactly that owner file. A lock without a matching record counts as held.
emulator_lock_dir() { # [TABLET]
  local dir=${EMU_LOCK_STATE:-$(emulator_vm_state_dir)/emulator-lock}
  [[ ${1:-${emulator_tablets[0]}} == "${emulator_tablets[0]}" ]] || dir+="/$1"
  printf '%s\n' "$dir"
}

emulator_lock_owner() {
  cat "$(emulator_lock_dir "$1")/emulator.lock/owner" 2>/dev/null || true
}

# Prints "<boot id> <pid> <start time>", which no later process repeats. Fails when PID is gone.
process_identity() {
  local stat
  local -a fields
  stat=$(cat "/proc/$1/stat" 2>/dev/null) || return 1
  # The command name, in brackets, may hold spaces. After it come the state, then the parent.
  read -ra fields <<<"${stat##*) }"
  [[ ${fields[0]} != [ZX] ]] || return 1
  printf '%s %s %s\n' "$(cat /proc/sys/kernel/random/boot_id)" "$1" "${fields[19]}"
}

# Which lock this is: inode numbers are reused, so with the time the file was made.
emulator_lock_id() {
  stat -c '%i-%.9W' "$(emulator_lock_dir "$1")/emulator.lock/owner" 2>/dev/null
}

# Prints the identity recorded for the chat that holds this very lock. Fails when there is none.
emulator_lock_chat() {
  local id recorded chat
  id=$(emulator_lock_id "$1") || return 1
  read -r recorded chat 2>/dev/null <"$(emulator_lock_dir "$1")/emulator.holder" || return 1
  [[ $recorded == "$id" && $chat =~ ^[0-9a-f-]+\ [0-9]+\ [0-9]+$ ]] || return 1
  printf '%s\n' "$chat"
}

# True only when the holder's chat was recorded and its process has ended.
emulator_lock_gone() {
  local chat pid
  chat=$(emulator_lock_chat "$1") || return 1
  read -r _ pid _ <<<"$chat"
  [[ $(process_identity "$pid") != "$chat" ]]
}

# "ricknotes-12, since 2026-12-23 13:16 (48 min)", or nothing when that tablet is free.
emulator_lock_holder() {
  local owner since
  owner=$(emulator_lock_owner "$1")
  [[ -n $owner ]] || return 0
  since=$(stat -c '%Y' "$(emulator_lock_dir "$1")/emulator.lock/owner" 2>/dev/null) || return 0
  printf '%s, since %s (%d min)\n' "$owner" "$(date -d "@$since" '+%F %H:%M')" \
    $((($(date +%s) - since) / 60))
}

# The chats in line, by arrival. One that stopped looking is passed over.
emulator_waiting() {
  find "$(emulator_lock_dir)/emulator.queue" -type f -newermt '-20 seconds' -printf '%f\n' 2>/dev/null | sort
}

# Prints why a tablet can't be handed out, or fails when it can. A lone tablet always can.
tablet_out_of_use() { # TABLET
  local refused
  several_tablets || return 1
  refused="$(emulator_lock_dir "$1")/emulator.refused"
  if [[ -n $(find "$refused" -mmin "-${EMULATOR_VM_RETRY_MIN:-15}" 2>/dev/null) ]]; then
    cat "$refused"
    return 0
  fi
  (
    use_tablet "$1"
    if ! load_emulator_vm 2>&1; then exit 0; fi
    ! vm_may_start
  )
}

# The machine didn't start: the lock hands this tablet to nobody for a while.
refuse_tablet() { # WHY
  local dir
  dir=$(emulator_lock_dir "$tablet_name")
  echo "The machine of $tablet_name was not started: $1." >&2
  several_tablets || return 0
  mkdir -p "$dir"
  echo "$1" >"$dir/emulator.refused"
}

vm_not_started=3 # exit code: this tablet has no machine, so its holder should give it back
# shellcheck disable=SC2034 # read by .agents/skills/verify-ricknotes/helpers/boot-emulator.sh
vm_check_refused=0 # 1 when boot_emulator_vm stopped because the start check said no (not timeout/gcloud)

_boot_emulator_vm_locked() {
  local adb=$1 seconds=$2
  local current why rc=0
  current=$(require_single_emulator "$adb" 2>&1) || rc=$?
  if ((rc != 1)) && ! vm_device "$current"; then
    echo "Cannot use VM with a local emulator or unclear adb state ($current)." >&2
    return 1
  fi
  if why=$(vm_may_start); then :; else
    rc=$?
    refuse_tablet "$why"
    ((rc != 124)) || return "$vm_not_started"
    return 4
  fi
  if ! timeout "${EMULATOR_VM_GCLOUD_TIMEOUT:-120}" "${vm_login[@]}" gcloud compute instances start "${vm_args[@]}"; then
    refuse_tablet "its machine did not start at $(date +%H:%M)"
    return "$vm_not_started"
  fi
  # Compute can report RUNNING before sshd accepts connections.
  local attempt
  for attempt in {1..6}; do
    timeout 300 "${vm_login[@]}" gcloud compute ssh "${vm_args[@]}" --command='bash ~/boot-emu.sh' && break
    rc=$?
    if ((rc != 255 || attempt == 6)); then
      echo "Remote emulator boot failed (exit $rc)." >&2
      return 1
    fi
    sleep 5
  done
  if several_tablets && [[ $tablet_name == "${emulator_tablets[0]}" ]]; then
    # Its tunnel from when it was the only tablet: just one adb server can hold an emulator.
    if tmux has-session -t '=emu-tunnel' 2>/dev/null; then tmux kill-session -t '=emu-tunnel' || return 1; fi
  fi
  if ! tunnel_running; then
    # tmux takes multiple arguments as argv. Keep reconnecting across network drops.
    local keep_open='while true; do "$@"; sleep 5; done'
    if several_tablets; then
      # A tablet's own adb server doesn't look for emulators, so tell it again after a drop.
      keep_open="while sleep 10; do ANDROID_ADB_SERVER_PORT=$ANDROID_ADB_SERVER_PORT \
        ADB_LOCAL_TRANSPORT_MAX_PORT=$ADB_LOCAL_TRANSPORT_MAX_PORT $(printf %q "$adb") \
        connect emu:$tablet_console_port,$tablet_adb_port; done >/dev/null 2>&1 & $keep_open"
    fi
    tmux new-session -d -s "$tablet_tunnel" bash -c "$keep_open" _ \
      "${vm_login[@]}" "$(command -v gcloud)" compute ssh "${vm_args[@]}" -- -N -o ServerAliveInterval=30 \
      -o ExitOnForwardFailure=yes -L "$tablet_console_port:localhost:5554" \
      -L "$tablet_adb_port:localhost:5555" 8>&- || return 1
  fi
  # An already running adb server may have scanned the emulator ports before SSH bound them.
  local deadline=$((SECONDS + seconds))
  until vm_device "$tablet_serial"; do
    if ((SECONDS >= deadline)); then
      echo "Timed out opening the $tablet_tunnel SSH forwards." >&2
      return 1
    fi
    sleep 1
  done
  "$adb" connect "emu:$tablet_console_port,$tablet_adb_port" 8>&- || return 1
  if ((SECONDS >= deadline)) || ! timeout "$((deadline - SECONDS))" "$adb" -s "$tablet_serial" wait-for-device; then
    echo "VM emulator did not become ready. Check the $tablet_tunnel session." >&2
    return 1
  fi
  if ! vm_device "$(require_single_emulator "$adb")"; then
    echo "Could not verify a single emulator on the SSH tunnel." >&2
    return 1
  fi
  echo "VM $tablet_serial is ready."
}

# Callers test the result, which turns `set -e` off in here: every step checks its own.
boot_emulator_vm() {
  local adb=$1 seconds=$2 state
  load_emulator_vm || return 1
  state=$(emulator_vm_state_dir)
  mkdir -p "$state"
  # Before the lock: an adb server started inside it would keep it held.
  "$adb" start-server || return 1
  local rc=0
  (
    flock -w "${EMULATOR_VM_LOCK_WAIT:-330}" -x 8 || {
      echo "Timed out waiting for $tablet_vm_lock." >&2
      exit 1
    }
    _boot_emulator_vm_locked "$adb" "$seconds"
  ) 8>"$state/$tablet_vm_lock" || rc=$?
  vm_check_refused=0
  if ((rc == 4)); then vm_check_refused=1; return "$vm_not_started"; fi
  return "$rc"
}

stop_emulator_vm() {
  # Google has taken 140 s. A boot waits longer for the lock, so it never meets a stopping machine.
  timeout "${EMULATOR_VM_STOP_TIMEOUT:-300}" "${vm_login[@]}" gcloud compute instances stop "${vm_args[@]}" || return 1
  close_emulator_tunnel
  echo "Stopped the VM of $tablet_name and closed $tablet_tunnel."
}
