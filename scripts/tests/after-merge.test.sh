#!/usr/bin/env bash
# Tests scripts/after-merge.sh's run, on, off and automerge with auto-merge.sh, fix-conflicts.sh,
# stop-merged.sh, next-tickets.sh and pr-alerts.sh replaced by stubs that log their arguments, so nothing real is
# merged, stopped or started.
# Run: scripts/tests/after-merge.test.sh
set -euo pipefail

script="$(cd "$(dirname "$0")/.." && pwd)/after-merge.sh"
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

# The projects exist only on origin/main; the checkout sits on a branch without them, as the
# owner's root checkout often does.
mkdir -p "$work/stubs" "$work/seed/projects/alpha" "$work/seed/projects/beta"
touch "$work/seed/projects/alpha/README.md" "$work/seed/projects/beta/README.md"
git init -q --bare -b main "$work/origin.git"
git -C "$work/seed" init -q -b main
git -C "$work/seed" -c user.name=t -c user.email=t@t add -A
git -C "$work/seed" -c user.name=t -c user.email=t@t commit -qm seed
git -C "$work/seed" push -q "$work/origin.git" main
git clone -q "$work/origin.git" "$work/repo"
git -C "$work/repo" checkout -q --orphan other-work
git -C "$work/repo" rm -rqf .
# The stubs' own $* and $STUB_LOG must stay unexpanded here.
# shellcheck disable=SC2016
for stub in auto-merge.sh fix-conflicts.sh stop-merged.sh next-tickets.sh pr-alerts.sh; do
  printf '#!/usr/bin/env bash\necho "%s $*" >>"$STUB_LOG"\n' "$stub" >"$work/stubs/$stub"
  chmod +x "$work/stubs/$stub"
done
export AFTER_MERGE_REPO="$work/repo" AFTER_MERGE_STATE="$work/state" \
  AFTER_MERGE_SCRIPTS="$work/stubs" STUB_LOG="$work/log"

"$script" run >/dev/null
check "with no project on, a pass only stops merged sessions" "stop-merged.sh " "$(cat "$work/log")"
check "with no project on, no tickets start" "0" "$(grep -c next-tickets "$work/log" || true)"
check "every pass sends PR alerts" "pr-alerts.sh" "$(cat "$work/log")"
check "with no project on auto-merge, nothing is merged" "0" "$(grep -c auto-merge "$work/log" || true)"

check "a project can be switched on" "On: alpha" "$("$script" on alpha)"
"$script" on beta >/dev/null
check "switching on twice says so" "alpha is already on." "$("$script" on alpha)"
check "an unknown project is refused" "no project gamma" "$("$script" on gamma 2>&1 || true)"

check "a project can be switched to auto-merge" "Auto-merge on: alpha" "$("$script" automerge on alpha)"
check "auto-merge twice says so" "alpha already merges by itself." "$("$script" automerge on alpha)"
check "auto-merge refuses an unknown project" "no project gamma" "$("$script" automerge on gamma 2>&1 || true)"

: >"$work/log"
"$script" run >/dev/null
log="$(cat "$work/log")"
check "a pass merges ready PRs first" "auto-merge.sh alpha" "$(head -1 "$work/log")"
check "then fixes conflicting PRs of the same projects" "fix-conflicts.sh alpha" "$(sed -n 2p "$work/log")"
check "then stops merged sessions" "stop-merged.sh " "$(sed -n 3p "$work/log")"
check "a pass starts alpha's next tickets" "next-tickets.sh alpha --yes" "$log"
check "a pass starts beta's next tickets" "next-tickets.sh beta --yes" "$log"
check "a pass sends PR alerts last" "pr-alerts.sh" "$(tail -1 "$work/log")"

"$script" off alpha >/dev/null
: >"$work/log"
"$script" run >/dev/null
log="$(cat "$work/log")"
if [[ $log == *"next-tickets.sh alpha"* ]]; then
  echo "FAIL a switched-off project still starts tickets"
  failures=$((failures + 1))
else
  echo "ok   a switched-off project no longer starts tickets"
fi
check "the other project still starts tickets" "next-tickets.sh beta --yes" "$log"

# shellcheck disable=SC2016
printf '#!/usr/bin/env bash\necho "stop-merged.sh $*" >>"$STUB_LOG"\nexit 1\n' >"$work/stubs/stop-merged.sh"
: >"$work/log"
status=0
"$script" run >/dev/null || status=$?
check "a failed stop still lets tickets start" "next-tickets.sh beta --yes" "$(cat "$work/log")"
check "a failed step fails the pass" "1" "$status"

check "status lists the switched-on projects" "Starts tickets for: beta" "$("$script" status)"
check "status lists the auto-merge projects" "Merges ticket PRs by itself for: alpha" "$("$script" status)"

check "auto-merge can be switched off" "Auto-merge off: alpha" "$("$script" automerge off alpha)"
: >"$work/log"
"$script" run >/dev/null || true
check "with auto-merge off, nothing is merged" "0" "$(grep -c auto-merge "$work/log" || true)"
check "with auto-merge off, no conflict is fixed" "0" "$(grep -c fix-conflicts "$work/log" || true)"

# Outside a checkout, with AFTER_MERGE_REPO unset, a command stops with a clear message instead of
# guessing a folder.
mkdir -p "$work/outside"
cp "$script" "$work/outside/after-merge.sh"
check "outside a checkout with AFTER_MERGE_REPO unset, a command says what to set" "set AFTER_MERGE_REPO" \
  "$(env -u AFTER_MERGE_REPO "$work/outside/after-merge.sh" status 2>&1 || true)"

if ((failures > 0)); then
  echo "$failures check(s) failed"
  exit 1
fi
echo "all checks passed"
