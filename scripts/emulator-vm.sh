#!/usr/bin/env bash
# Sourced by the RickNotes helpers and timer. The owner supplies the three settings.
vm_config="$HOME/.config/ai-projects/emulator-vm.env"

vm_configured() {
  [[ -e $vm_config || -L $vm_config ]]
}

load_emulator_vm() {
  local line key value
  local assignment="^(export[[:space:]]+)?EMULATOR_VM_(INSTANCE|ZONE|PROJECT)=([\"']?)([a-z0-9][a-z0-9-]*)\\3$"
  local instance="" zone="" project=""
  while IFS= read -r line || [[ -n $line ]]; do
    [[ $line =~ ^[[:space:]]*(#|$) ]] && continue
    if [[ ! $line =~ $assignment ]]; then
      echo "Invalid emulator VM config. Check the three assignments." >&2
      return 1
    fi
    key=${BASH_REMATCH[2]}
    value=${BASH_REMATCH[4]}
    case $key in
      INSTANCE) instance=$value ;;
      ZONE) zone=$value ;;
      PROJECT) project=$value ;;
    esac
  done <"$vm_config"
  if [[ -z $instance || -z $zone || -z $project ]]; then
    echo "Missing emulator VM instance, zone or project." >&2
    return 1
  fi
  vm_args=("$instance" "--zone=$zone" "--project=$project" -q)
}

tunnel_running() {
  tmux has-session -t '=emu-tunnel' 2>/dev/null
}

close_emulator_tunnel() {
  if tunnel_running; then tmux kill-session -t '=emu-tunnel'; fi
}

# The local AVD uses the same serial. A tmux retry loop alone proves nothing.
vm_device() {
  [[ -e $vm_config && $1 == emulator-5554 ]] && tunnel_running &&
    ss -H -ltnp 'sport = :5555' | grep -F '"ssh",' >/dev/null
}

emulator_vm_state_dir() {
  printf '%s\n' "${AFTER_MERGE_STATE:-$HOME/.local/state/ai-projects-after-merge}"
}

# --- whose turn it is on a shared emulator ---
# The tablets, one lock each. The boot and tap helpers only know the first.
read -ra emulator_tablets <<<"${EMU_TABLETS:-ricknotes-tablet}"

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

_boot_emulator_vm_locked() {
  local adb=$1 seconds=$2
  local current rc=0
  current=$(require_single_emulator "$adb" 2>&1) || rc=$?
  if ((rc != 1)) && ! vm_device "$current"; then
    echo "Cannot use VM with a local emulator or unclear adb state ($current)." >&2
    return 1
  fi
  timeout "${EMULATOR_VM_GCLOUD_TIMEOUT:-120}" gcloud compute instances start "${vm_args[@]}"
  # Compute can report RUNNING before sshd accepts connections.
  local attempt
  for attempt in {1..6}; do
    timeout 300 gcloud compute ssh "${vm_args[@]}" --command='bash ~/boot-emu.sh' && break
    rc=$?
    if ((rc != 255 || attempt == 6)); then
      echo "Remote emulator boot failed (exit $rc)." >&2
      return "$rc"
    fi
    sleep 5
  done
  if ! tunnel_running; then
    # tmux takes multiple arguments as argv. Keep reconnecting across network drops.
    tmux new-session -d -s emu-tunnel bash -c 'while true; do "$@"; sleep 5; done' _ \
      "$(command -v gcloud)" compute ssh "${vm_args[@]}" -- -N -o ServerAliveInterval=30 \
      -o ExitOnForwardFailure=yes -L 5554:localhost:5554 -L 5555:localhost:5555 8>&-
  fi
  # An already running adb server may have scanned the emulator ports before SSH bound them.
  local deadline=$((SECONDS + seconds))
  until vm_device emulator-5554; do
    if ((SECONDS >= deadline)); then
      echo "Timed out opening the emu-tunnel SSH forwards." >&2
      return 1
    fi
    sleep 1
  done
  "$adb" connect emu:5554,5555
  if ((SECONDS >= deadline)) || ! timeout "$((deadline - SECONDS))" "$adb" -s emulator-5554 wait-for-device; then
    echo "VM emulator did not become ready. Check the emu-tunnel session." >&2
    return 1
  fi
  if ! vm_device "$(require_single_emulator "$adb")"; then
    echo "Could not verify a single emulator on the SSH tunnel." >&2
    return 1
  fi
  echo 'VM emulator-5554 is ready.'
}

boot_emulator_vm() {
  local adb=$1 seconds=$2 state
  load_emulator_vm
  state=$(emulator_vm_state_dir)
  mkdir -p "$state"
  (
    flock -w "${EMULATOR_VM_LOCK_WAIT:-120}" -x 8 || {
      echo "Timed out waiting for emulator-vm.lock." >&2
      exit 1
    }
    _boot_emulator_vm_locked "$adb" "$seconds"
  ) 8>"$state/emulator-vm.lock"
}

stop_emulator_vm() {
  timeout "${EMULATOR_VM_GCLOUD_TIMEOUT:-120}" gcloud compute instances stop "${vm_args[@]}"
  close_emulator_tunnel
  echo 'Stopped VM emulator and closed emu-tunnel.'
}
