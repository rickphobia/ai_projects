#!/usr/bin/env bash
# Only the task board starts tickets: a timer pass never does, whatever an older timer left in its
# state folder, and the merge switches stay as they were set. The scripts come from a local
# origin's server-scripts tag, where each one is a stub that logs its name and arguments.
# Run: scripts/tests/after-merge-starts-nothing.test.sh
set -euo pipefail
scripts=$(cd "$(dirname "$0")/.." && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
export HOME="$work/home" AFTER_MERGE_REPO="$work/repo" AFTER_MERGE_STATE="$work/state" STUB_LOG="$work/log"
unset AFTER_MERGE_SCRIPTS AFTER_MERGE_TAG
mkdir -p "$work/state" "$work/repo"/{.github/workflows,projects/{ricknotes,parked},scripts}
cd "$work/repo"
touch projects/{ricknotes,parked}/README.md
echo 'jobs: {ricknotes: {}}' >.github/workflows/ci.yml
for stub in auto-merge fix-conflicts stop-merged next-tickets pr-alerts; do
  # shellcheck disable=SC2016 # the stub's own $* and $STUB_LOG stay unexpanded here
  printf '#!/usr/bin/env bash\necho "%s $*" >>"$STUB_LOG"\n' "$stub" >"scripts/$stub.sh"
done
cp "$scripts/ticket-checks.sh" scripts/
grep '^# after-merge:' "$scripts/auto-merge.sh" >>scripts/auto-merge.sh
git init -q -b main
git add .
git -c user.name=t -c user.email=t@t commit -qm seed
git tag server-scripts
git remote add origin "$work/repo"

failures=0
expect() { # expect <description> <expected> <actual>
  if [[ $3 == "$2" ]]; then
    echo "ok   $1"
  else
    printf 'FAIL %s\n     expected: %s\n     got: %s\n' "$1" "$2" "$3"
    failures=$((failures + 1))
  fi
}
pass() { # one timer pass; prints what it ran, or how it failed
  : >"$STUB_LOG"
  "$scripts/after-merge.sh" run >"$work/out" 2>&1 || { echo "failed: $(cat "$work/out")"; return; }
  cat "$STUB_LOG"
}

# The merge switches as the home server has them: parked by hand, ricknotes by its CI job.
echo parked >"$work/state/auto-merge"
touch "$work/state/auto-merge.off"
merging=$'auto-merge parked ricknotes\nfix-conflicts parked ricknotes\nstop-merged \npr-alerts '

expect "a pass merges, stops and alerts, and starts nothing" "$merging" "$(pass)"
echo parked >"$work/state/projects"
echo ricknotes >"$work/state/projects.off"
expect "an old start switch-on and opt-out change nothing" "$merging" "$(pass)"
printf 'parked\nricknotes\n' >"$work/state/projects"
rm "$work/state/projects.off"
expect "every project switched on by an older timer still starts nothing" "$merging" "$(pass)"
ln -sfn "$work/missing" "$work/state/projects"
expect "an unreadable old start list doesn't fail the pass" "$merging" "$(pass)"
expect "the merge switch set by hand is untouched" "parked" "$(cat "$work/state/auto-merge")"
expect "status shows only merging" $'parked: auto-merge on (explicit)\nricknotes: auto-merge on (CI job)' \
  "$("$scripts/after-merge.sh" status 2>&1 | grep -E '^(parked|ricknotes):' || true)"
expect "nothing is installed that could start tickets" "gone" \
  "$([[ -e $work/state/scripts/next-tickets.sh ]] && echo there || echo gone)"

if ((failures > 0)); then
  echo "$failures check(s) failed"
  exit 1
fi
echo "all checks passed"
