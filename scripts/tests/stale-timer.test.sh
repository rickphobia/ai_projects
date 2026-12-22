#!/usr/bin/env bash
# Tests the warning for an out-of-date timer: passes of an installed after-merge.sh against a local
# origin whose server-scripts tag moves. The commands a pass runs are stubs that log their arguments.
# Run: scripts/tests/stale-timer.test.sh
set -euo pipefail

scripts="$(cd "$(dirname "$0")/.." && pwd)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
export HOME="$work/home" AFTER_MERGE_REPO="$work/repo" AFTER_MERGE_STATE="$work/state" LOG="$work/log"
unset AFTER_MERGE_SCRIPTS AFTER_MERGE_TAG
failures=0

# count <description> <expected count> <text to count> <lines>
count() {
  local got
  got=$(grep -cF -- "$3" <<<"$4" || true)
  if [[ $got == "$2" ]]; then
    printf 'ok   %s\n' "$1"
  else
    printf 'FAIL %s\n     expected %s of: %s\n     got %s in: %s\n' "$1" "$2" "$3" "$got" "$4"
    failures=$((failures + 1))
  fi
}
seed() { git -C "$work/seed" -c user.name=t -c user.email=t@t "$@"; }
move_tag() { # move_tag <commit message>: commits the seed's files and points the tag there
  seed add -A
  seed commit -q --allow-empty -m "$1"
  seed push -q "$work/origin.git" main
  seed tag -f server-scripts >/dev/null
  seed push -qf "$work/origin.git" refs/tags/server-scripts
}
run_pass() { # sets out to the pass's output and alerts to the phone alerts it sent
  : >"$LOG"
  out=$("$AFTER_MERGE_STATE/after-merge.sh" run 2>&1) || out+=$'\nthe pass failed'
  alerts=$(grep '^pr-alerts.sh send' "$LOG" || true)
}

mkdir -p "$work/seed/scripts" "$work/seed/projects/game" "$work/seed/.github/workflows" "$work/bin"
touch "$work/seed/projects/game/README.md"
echo 'jobs: {repo: {}}' >"$work/seed/.github/workflows/ci.yml"
cp "$scripts"/{after-merge.sh,ci-jobs.py,stale-timer.sh,ticket-checks.sh} "$work/seed/scripts/"
for stub in auto-merge.sh fix-conflicts.sh stop-merged.sh next-tickets.sh; do
  # shellcheck disable=SC2016 # $LOG and $* belong to the stub
  printf '#!/usr/bin/env bash\necho "%s $*" >>"$LOG"\n' "$stub" >"$work/seed/scripts/$stub"
done
grep '^# after-merge:' "$scripts/auto-merge.sh" >>"$work/seed/scripts/auto-merge.sh"
cat >"$work/seed/scripts/pr-alerts.sh" <<'STUB'
#!/usr/bin/env bash
echo "pr-alerts.sh $*" >>"$LOG"
[[ ${1:-} != send || ! -e $HOME/offline ]]
STUB
printf '#!/usr/bin/env bash\n' >"$work/bin/systemctl"
chmod +x "$work/seed/scripts/"*.sh "$work/bin/systemctl"
export PATH="$work/bin:$PATH"
mkdir -p "$HOME"
git init -q --bare -b main "$work/origin.git"
git init -q -b main "$work/seed"
move_tag v1
git clone -q "$work/origin.git" "$work/repo"
"$work/repo/scripts/after-merge.sh" install >/dev/null 2>&1

warning="warning: after-merge.sh changed at server-scripts"
run_pass
count "the same copy gives no warning" 0 "warning" "$out"
count "the same copy sends no alert" 0 "send" "$alerts"

echo '# v2' >>"$work/seed/scripts/after-merge.sh"
move_tag v2
run_pass
v2=$(seed rev-parse --short=7 HEAD)
count "a changed copy logs one warning, naming the commit and the command" 1 \
  "$warning ($v2): run scripts/after-merge.sh install" "$out"
count "a changed copy sends one alert" 1 "after-merge.sh changed at server-scripts ($v2)" "$alerts"
count "the installed copy keeps running" 1 "stop-merged.sh" "$(<"$LOG")"
count "the pass succeeds" 0 "the pass failed" "$out"
run_pass
count "the next pass at that commit doesn't warn again" 0 "$warning" "$out"
count "the next pass at that commit doesn't alert again" 0 "send" "$alerts"

move_tag v3
run_pass
count "a new tag commit warns once more" 1 "$warning" "$out"
count "a new tag commit alerts once more" 1 "send" "$alerts"

move_tag v4
touch "$HOME/offline"
run_pass
count "an alert that can't be sent still logs the warning" 1 "$warning" "$out"
count "an alert that can't be sent fails the pass" 1 "the pass failed" "$out"
count "the pass still does its other work" 1 "stop-merged.sh" "$(<"$LOG")"
mv "$HOME/offline" "$HOME/online"
run_pass
count "the next pass sends that alert" 1 "send" "$alerts"
count "the next pass doesn't log that warning again" 0 "$warning" "$out"
run_pass
count "the alert, once sent, isn't sent again" 0 "send" "$alerts"

git -C "$work/origin.git" tag -d server-scripts >/dev/null
run_pass
count "with no tag, the existing message is logged" 1 "warning: could not read tag server-scripts" "$out"
count "with no tag, there is no other warning" 1 "warning" "$out"
count "with no tag, there is no alert" 0 "send" "$alerts"

seed push -qf "$work/origin.git" refs/tags/server-scripts
git -C "$work/repo" pull -q
"$work/repo/scripts/after-merge.sh" install >/dev/null 2>&1
echo '# v5' >>"$work/seed/scripts/ci-jobs.py"
move_tag v5
run_pass
count "a changed ci-jobs.py, installed beside it, warns too" 1 \
  "warning: ci-jobs.py changed at server-scripts" "$out"
git -C "$work/repo" pull -q
"$work/repo/scripts/after-merge.sh" install >/dev/null 2>&1
move_tag v6
run_pass
count "after a reinstall, a new tag commit gives no warning" 0 "warning" "$out"

"$AFTER_MERGE_STATE/after-merge.sh" uninstall >/dev/null
count "uninstall leaves none of its files" 0 "stale-timer" "$(ls "$AFTER_MERGE_STATE")"

if ((failures > 0)); then
  echo "$failures check(s) failed"
  exit 1
fi
echo "all checks passed"
