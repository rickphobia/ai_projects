#!/usr/bin/env bash
# Sourced by emulator-lock.sh. Decides when RickNotes drives run on GitHub Actions because no
# Cloud VM tablet may start, and hands off to drive-on-github.py.

github_check_no() { # TABLET
  local rc=0
  (
    use_tablet "$1"
    load_emulator_vm >/dev/null 2>&1 || exit 0
    [[ -n $vm_start_check ]] || exit 0
    timeout "${EMULATOR_VM_CHECK_TIMEOUT:-30}" bash -c "$vm_start_check" >/dev/null 2>&1
  ) || rc=$?
  ((rc != 0 && rc != 124))
}

# True when RICKNOTES_TABLET=github, or when VM settings exist and every tablet has a start check
# that answers no (exit code neither 0 nor 124). An emulator.refused mark is not a no.
tablets_on_github() {
  local tablet
  if [[ ${RICKNOTES_TABLET:-} == github ]]; then return 0; fi
  vm_configured || return 1
  # shellcheck disable=SC2154 # set in emulator-vm.sh
  for tablet in "${emulator_tablets[@]}"; do
    github_check_no "$tablet" || return 1
  done
  return 0
}

github_session_file() { # NAME
  printf '%s/github/%s.json\n' "$(emulator_lock_dir)" "$1"
}

github_has_session() { # NAME
  [[ -f $(github_session_file "$1") ]]
}

github_any_session() {
  local f
  for f in "$(emulator_lock_dir)"/github/*.json; do
    if [[ -f $f ]]; then return 0; fi
  done
  return 1
}

github_drive_cmd() { # ACTION [ARG...]
  # shellcheck disable=SC2154 # set in emulator-lock.sh
  python3 "$lock_helpers/drive-on-github.py" "$@"
}
