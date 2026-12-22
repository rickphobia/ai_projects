#!/usr/bin/env bash
# Tests scripts/after-merge.sh's run, on, off and automerge with auto-merge.sh, fix-conflicts.sh,
# stop-merged.sh, next-tickets.sh and pr-alerts.sh replaced by stubs that log their arguments, so nothing real is
# merged, stopped or started; then where a pass installs those scripts from: the server-scripts tag
# of a local origin, never main.
# Run: scripts/tests/after-merge.test.sh
set -euo pipefail

script="$(cd "$(dirname "$0")/.." && pwd)/after-merge.sh"
work="$(mktemp -d)"
export HOME="$work/home" AFTER_MERGE_REPO="$work/repo" AFTER_MERGE_STATE="$work/state" \
  AFTER_MERGE_SCRIPTS="$work/stubs" STUB_LOG="$work/log"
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
# shellcheck disable=SC2016
for stub in auto-merge.sh fix-conflicts.sh stop-merged.sh next-tickets.sh pr-alerts.sh; do
  printf '#!/usr/bin/env bash\necho "%s $*" >>"$STUB_LOG"\n' "$stub" >"$work/stubs/$stub"
  chmod +x "$work/stubs/$stub"
done
# The stub proves project selection and order. Only auto-merge.test.sh checks PR eligibility.
cp "${script%/*}/ticket-checks.sh" "$work/stubs/"
grep '^# after-merge:' "${script%/*}/auto-merge.sh" >>"$work/stubs/auto-merge.sh"
printf '#!/usr/bin/env bash\nexit 1\n' >"$work/stubs/systemctl"
chmod +x "$work/stubs/systemctl"
export PATH="$work/stubs:$PATH"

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

# Where the five scripts come from when AFTER_MERGE_SCRIPTS is unset: the tag server-scripts,
# which the owner moves by hand, never main. Each stub release logs its name and version, and git
# is wrapped to log every command, so a fetch of main would show.
real_git=$(command -v git)
mkdir -p "$work/bin"
# shellcheck disable=SC2016 # the wrapper's own $* and $GIT_LOG stay unexpanded here
printf '#!/usr/bin/env bash\necho "git $*" >>"$GIT_LOG"\nexec %q "$@"\n' "$real_git" >"$work/bin/git"
chmod +x "$work/bin/git"
seed() { git -C "$work/seed" -c user.name=t -c user.email=t@t "$@"; }
release() { # release <version> [script to leave out]: commits stubs that log <version> to scripts/
  local stub
  mkdir -p "$work/seed/scripts"
  rm -f "$work/seed/scripts/"*.sh
  for stub in auto-merge.sh fix-conflicts.sh stop-merged.sh next-tickets.sh pr-alerts.sh; do
    [[ $stub == "${2:-}" ]] && continue
    # shellcheck disable=SC2016
    printf '#!/usr/bin/env bash\necho "%s@%s $*" >>"$STUB_LOG"\n' "$stub" "$1" >"$work/seed/scripts/$stub"
    chmod +x "$work/seed/scripts/$stub"
  done
  seed add -A
  seed commit -qm "$1"
}
tag_here() { seed tag -f server-scripts >/dev/null && seed push -qf "$work/origin.git" refs/tags/server-scripts; }
untag() { git -C "$work/origin.git" tag -d server-scripts >/dev/null; }
pass() { # pass <state folder>: one run as the timer does it, printing its output and errors
  : >"$work/log"
  : >"$work/git.log"
  env -u AFTER_MERGE_SCRIPTS PATH="$work/bin:$PATH" GIT_LOG="$work/git.log" AFTER_MERGE_STATE="$1" \
    "$script" run 2>&1
}
refute() { # refute <description> <unexpected substring> <actual text>
  if [[ $3 == *"$2"* ]]; then
    printf 'FAIL %s\n     did not expect: %s\n     got: %s\n' "$1" "$2" "$3"
    failures=$((failures + 1))
  else
    printf 'ok   %s\n' "$1"
  fi
}

release v1
seed push -q "$work/origin.git" main
tag_here
release on-main
seed push -q "$work/origin.git" main
mkdir -p "$work/pinned"
echo beta >"$work/pinned/projects"

out=$(pass "$work/pinned")
log=$(cat "$work/log")
check "with the tag present, a pass runs the tagged stop-merged.sh" "stop-merged.sh@v1" "$log"
check "with the tag present, a pass starts tickets with the tagged next-tickets.sh" "next-tickets.sh@v1 beta --yes" "$log"
refute "with the tag present, nothing from main runs" "@on-main" "$log"
check "it says which commit it installed from" "installed the scripts from tag server-scripts" "$out"
check "it fetches the tag" "server-scripts" "$(grep fetch "$work/git.log" || true)"
refute "it never fetches main" "main" "$(grep fetch "$work/git.log" || true)"
check "the fetch leaves the checkout's own tags alone" "0" "$(git -C "$work/repo" tag -l server-scripts | wc -l)"

untag
status=0
out=$(pass "$work/pinned") || status=$?
log=$(cat "$work/log")
check "with the tag missing, the pass still succeeds" "0" "$status"
check "with the tag missing, it warns and names the tag" "warning: could not read tag server-scripts" "$out"
check "the warning is one line" "1" "$(grep -c warning <<<"$out")"
check "with the tag missing, ticket sessions are still stopped" "stop-merged.sh@v1" "$log"
check "with the tag missing, tickets still start with the installed scripts" "next-tickets.sh@v1 beta --yes" "$log"
refute "with the tag missing, it does not fall back to main" "@on-main" "$log"
refute "with the tag missing, it never fetches main" "main" "$(grep fetch "$work/git.log" || true)"

release half pr-alerts.sh
tag_here
out=$(pass "$work/pinned")
log=$(cat "$work/log")
check "a tag missing one script is refused with a warning naming it" "scripts/pr-alerts.sh" "$out"
check "a refused tag installs none of its scripts" "stop-merged.sh@v1" "$log"
refute "a refused tag installs none of its scripts, not even the ones it has" "@half" "$log"

release v2
tag_here
pass "$work/pinned" >/dev/null
log=$(cat "$work/log")
check "a moved tag installs its scripts on the next pass" "next-tickets.sh@v2 beta --yes" "$log"
refute "a moved tag replaces every old script" "@v1" "$log"

echo alpha >"$work/pinned/auto-merge"
out=$(pass "$work/pinned")
refute "an older tag cannot merge even explicit opt-ins" "auto-merge.sh@" "$(cat "$work/log")"
check "incompatible scripts explain the pause" "needs-owner" "$out"
untag
pass "$work/pinned" >/dev/null
refute "cached pre-label scripts cannot merge either" "auto-merge.sh@" "$(cat "$work/log")"
status=0
out=$(pass "$work/fresh") || status=$?
check "with no tag and nothing installed, the pass fails" "1" "$status"
check "with no tag and nothing installed, it says how to make the tag" "git push -f origin server-scripts" "$out"

check "a tag name git would not take is refused" "not a tag name" \
  "$(AFTER_MERGE_TAG='bad..name' pass "$work/pinned" || true)"
check "after-merge.sh copies no script from main" "0" "$(grep -c 'origin/main:scripts' "$script" || true)"

# Use fresh switch state and restore the successful stop stub for CI discovery.
export AFTER_MERGE_STATE="$work/defaults"
sed -i '/^exit 1$/d' "$work/stubs/stop-merged.sh"
# Refresh from the local origin, even though the checkout has no projects or workflow.
mkdir -p "$work/seed/.github/workflows"
workflow="$work/seed/.github/workflows/ci.yml"
publish_jobs() {
  seed add .github/workflows/ci.yml
  seed commit -qm jobs
  seed push -q "$work/origin.git" main
}
printf 'jobs: {beta: {}}\n' >"$workflow"
publish_jobs
: >"$work/log"
"$script" run
check "the first workflow is picked up without a status call" "auto-merge.sh beta" "$(cat "$work/log")"
check "status shows the first CI project" "beta: tickets on (CI job), auto-merge on (CI job)" "$("$script" status)"
printf 'jobs:\n  alpha: {}\n  alpha-preview: {}\n  repo: {}\n  ci-gate: {}\n' >"$workflow"
publish_jobs
: >"$work/log"
"$script" run
check "the exact project job enables merging on the next pass" "auto-merge.sh alpha" "$(cat "$work/log")"
check "the project job also starts tickets" "next-tickets.sh alpha --yes" "$(cat "$work/log")"
check "no job leaves both switches off" "beta: tickets off (no CI job), auto-merge off (no CI job)" "$("$script" status)"
check "status explains both defaults" "alpha: tickets on (CI job), auto-merge on (CI job)" "$("$script" status)"
check "only a project can be merged" "1" "$(grep -cx 'auto-merge.sh alpha' "$work/log" || true)"
check "only one project starts" "1" "$(grep -c next-tickets "$work/log" || true)"

"$script" off alpha
: >"$work/log"
"$script" run
refute "off overrides a CI job" "next-tickets.sh alpha" "$(cat "$work/log")"
check "off leaves merging alone" "auto-merge.sh alpha" "$(cat "$work/log")"
"$script" automerge off alpha
: >"$work/log"
"$script" run
refute "neither switch restarts on the next pass" "alpha" "$(cat "$work/log")"
check "status explains both opt-outs" "alpha: tickets off (opt-out), auto-merge off (opt-out)" "$("$script" status)"

"$script" on alpha
: >"$work/log"
"$script" run
check "on cancels the ticket opt-out" "next-tickets.sh alpha --yes" "$(cat "$work/log")"
refute "on leaves the merge opt-out alone" "auto-merge.sh" "$(cat "$work/log")"
"$script" automerge on alpha
: >"$work/log"
"$script" run
check "automerge on cancels the merge opt-out" "auto-merge.sh alpha" "$(cat "$work/log")"

# Jobs can disappear or be added between passes. A nested key is not a job.
printf 'jobs: {beta: {env: {alpha: ignored}}}\n' >"$workflow"
publish_jobs
: >"$work/log"
"$script" run
refute "restoring CI defaults does not pin a removed job on" "alpha" "$(cat "$work/log")"
check "a newly added job merges on the very next pass" "auto-merge.sh beta" "$(cat "$work/log")"
check "a newly added job starts on the very next pass" "next-tickets.sh beta --yes" "$(cat "$work/log")"
"$script" on alpha
"$script" automerge on alpha
check "status distinguishes manual switches on a project without CI" \
  "alpha: tickets on (explicit), auto-merge on (explicit)" "$("$script" status)"

mv "$AFTER_MERGE_STATE/projects" "$work/saved-projects"
ln -s "$work/missing" "$AFTER_MERGE_STATE/projects"
check "unreadable opt-ins are diagnosed" "cannot read" "$("$script" status 2>&1 || true)"
mv -T "$work/saved-projects" "$AFTER_MERGE_STATE/projects"
"$script" automerge off beta
mv "$AFTER_MERGE_STATE/auto-merge.off" "$work/saved-opt-outs"
ln -s "$work/missing" "$AFTER_MERGE_STATE/auto-merge.off"
: >"$work/log"
status=0
"$script" run >/dev/null 2>&1 || status=$?
check "an unreadable merge opt-out list fails the pass" "1" "$status"
refute "a damaged opt-out list never permits merging" "auto-merge.sh" "$(cat "$work/log")"

help_out="$("$script" --help)"
check "--help starts with Usage:" "Usage: scripts/after-merge.sh <command>" "$(head -n 1 <<<"$help_out")"
check "--help includes install" "install" "$help_out"
check "--help includes uninstall" "uninstall" "$help_out"
check "--help includes on" "on <project>" "$help_out"
check "--help includes off" "off <project>" "$help_out"
check "--help includes automerge" "automerge on|off" "$help_out"
check "--help includes status" "status" "$help_out"
check "--help includes run" "run" "$help_out"
refute "--help does not leak lines above # Usage:" "cost tokens" "$help_out"

if ((failures > 0)); then
  echo "$failures check(s) failed"
  exit 1
fi
echo "all checks passed"
