#!/usr/bin/env bash
# Tests scripts/previews.sh now that the server builds no pull request: `sync` (what the installed
# timer runs every minute) only stops leftover previews and runs clean, and `uninstall` switches the
# timer off. systemctl is a stub that logs its calls and lists the leftover units in $UNITS; git,
# gh, the build tools and systemd-run are stubs that log any call, which must never come.
# Run: scripts/tests/previews.test.sh
set -euo pipefail

script="$(cd "$(dirname "$0")/.." && pwd)/previews.sh"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
failures=0

check() { # check <description> <expected substring> <actual text>
  if [[ $3 == *"$2"* ]]; then
    printf 'ok   %s\n' "$1"
  else
    printf 'FAIL %s\n     expected to find: %s\n     got: %s\n' "$1" "$2" "$3"
    failures=$((failures + 1))
  fi
}

mkdir -p "$work/bin" "$work/repo"
# shellcheck disable=SC2016 # the stubs' own $* and $UNITS stay unexpanded here
{
  printf '#!/usr/bin/env bash\necho "systemctl $*" >>"%s/systemctl.log"\n' "$work"
  printf 'if [[ $* == *list-units* ]]; then for n in $UNITS; do echo "try-pr-$n.service loaded active running try-pr $n"; done; fi\n'
} >"$work/bin/systemctl"
for tool in git gh npm uv godot systemd-run curl tailscale; do
  # shellcheck disable=SC2016
  printf '#!/usr/bin/env bash\necho "%s $*" >>"%s/forbidden.log"\nexit 1\n' "$tool" "$work" >"$work/bin/$tool"
done
chmod +x "$work/bin/"*

state="$work/home/.local/state/ai-projects-previews"
units="$work/home/.config/systemd/user"
run() { # run <command>: previews.sh as the timer runs it, with the stubs first on PATH
  : >"$work/systemctl.log"
  : >"$work/forbidden.log"
  HOME="$work/home" PATH="$work/bin:$PATH" PREVIEWS_REPO="$work/repo" "$script" "$@" 2>&1
}

# A server as the change finds it: one preview still running, one stopped by hand, the old scripts.
mkdir -p "$state" "$units"
echo abc >"$state/stopped-77"
touch "$state/try-pr.sh" "$units/ai-projects-previews.service" "$units/ai-projects-previews.timer"
status=0
out=$(UNITS="77" run sync) || status=$?
check "sync runs clean with a leftover preview" "0" "$status"
check "sync stops the leftover preview" "stop try-pr-77.service" "$(cat "$work/systemctl.log")"
check "sync clears the leftover preview's failed state" "reset-failed try-pr-77.service" "$(cat "$work/systemctl.log")"
check "sync forgets the preview stopped by hand" "gone" "$([[ -e $state/stopped-77 ]] && echo there || echo gone)"
check "sync says previews are off and how to switch the timer off" "scripts/previews.sh uninstall" "$out"
check "sync calls none of git, gh, npm, uv, godot, systemd-run, curl or tailscale" "0" "$(wc -l <"$work/forbidden.log")"

status=0
out=$(UNITS="" run sync) || status=$?
check "a later sync with nothing left runs clean" "0" "$status"
check "a later sync stops nothing" "0" "$(grep -c ' stop ' "$work/systemctl.log" || true)"
check "a later sync says nothing more" "0" "${#out}"
check "a later sync calls nothing outside" "0" "$(wc -l <"$work/forbidden.log")"

rm -rf "${work:?}/home"
status=0
UNITS="" run sync >/dev/null || status=$?
check "sync runs clean on a server that never had previews" "0" "$status"

mkdir -p "$state" "$units"
touch "$units/ai-projects-previews.service" "$units/ai-projects-previews.timer"
status=0
out=$(UNITS="78" run uninstall) || status=$?
check "uninstall runs clean" "0" "$status"
check "uninstall switches the timer off for good" "disable --now ai-projects-previews.timer" "$(cat "$work/systemctl.log")"
check "uninstall stops a leftover preview" "stop try-pr-78.service" "$(cat "$work/systemctl.log")"
check "uninstall removes the timer's units" "gone" \
  "$([[ -e $units/ai-projects-previews.timer || -e $units/ai-projects-previews.service ]] && echo there || echo gone)"
check "uninstall removes the state folder" "gone" "$([[ -e $state ]] && echo there || echo gone)"
check "uninstall calls nothing outside" "0" "$(wc -l <"$work/forbidden.log")"

status=0
out=$(run install) || status=$?
check "install is refused: previews are off" "1" "$status"
check "install says why" "previews are off" "$out"

if ((failures > 0)); then
  echo "$failures check(s) failed"
  exit 1
fi
echo "all checks passed"
