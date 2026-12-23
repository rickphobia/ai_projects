#!/usr/bin/env bash
# Run the installed copy with the environment from its unit, a local origin and fake systemd.
set -euo pipefail
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
export HOME="$work/home" AFTER_MERGE_STATE="$work/custom-state" PATH="$work/bin:$PATH"
unset AFTER_MERGE_REPO
mkdir -p "$work/bin" "$work/repo"/{.github/workflows,projects/{ricknotes,active},scripts}
cp scripts/ci-jobs.py scripts/{after-merge,stale-timer,auto-merge,ticket-checks}.sh "$work/repo/scripts/"
cd "$work/repo"
touch projects/{ricknotes,active}/README.md
echo 'jobs: {ricknotes: {}, active: {}}' >.github/workflows/ci.yml
git init -q -b main
git add .
git -c user.name=t -c user.email=t@t commit -qm seed
git remote add origin "$work/repo"
for stub in auto-merge fix-conflicts stop-merged next-tickets pr-alerts; do
  # shellcheck disable=SC2016
  printf '#!/usr/bin/env bash\necho "%s $*"\n' "$stub" >"$work/bin/$stub.sh"
done
cp scripts/ticket-checks.sh "$work/bin/"
grep '^# after-merge:' scripts/auto-merge.sh >>"$work/bin/auto-merge.sh"
cat >"$work/bin/systemctl" <<'STUB'
#!/usr/bin/env bash
set -eu
echo "systemctl $*"
if [[ $2 == start ]]; then
  unit="$HOME/.config/systemd/user/$4"
  unset AFTER_MERGE_STATE
  while read -r line; do
    case $line in
      Environment=*) export "${line#Environment=}" ;;
      ExecStart=*) command_line=${line#ExecStart=}
        "${command_line% run}" run ;;
    esac
  done <"$unit"
fi
STUB
chmod +x "$work/bin/"*
export AFTER_MERGE_SCRIPTS="$work/bin"
failures=0
check() {
  if [[ $2 == *"$3"* ]]; then echo "ok   $1"
  else echo "FAIL $1"; ((++failures)); fi
}

# A fresh install must name every project that will start and merge by default.
out=$(AFTER_MERGE_STATE="$work/fresh" scripts/after-merge.sh install 2>&1)
before=${out%%systemctl --user enable*}
for project in active ricknotes; do
  check "warn before enabling $project" "$before" "warning: $project"
  check "name the start opt-out for $project" "$before" "scripts/after-merge.sh off $project"
  check "name the merge opt-out for $project" "$before" "scripts/after-merge.sh automerge off $project"
done
check "each default warns once, even with the first pass" "$(grep -c 'warning:' <<<"$out" || true)" 4

# An explicit setting suppresses only the warning for that switch.
echo active >"$work/fresh/projects"
echo ricknotes >"$work/fresh/auto-merge.off"
out=$(AFTER_MERGE_STATE="$work/fresh" scripts/after-merge.sh install 2>&1)
before=${out%%systemctl --user enable*}
check "one explicit switch per project still warns for each defaulted switch" "$(grep -c 'warning:' <<<"$out" || true)" 2
check "explicit start on active still warns about auto-merge" "$before" "scripts/after-merge.sh automerge off active"
check "explicit start on active suppresses its start warning" "$(grep -c 'scripts/after-merge.sh off active' <<<"$before" || true)" 0
check "merge opt-out on ricknotes still warns about starting tickets" "$before" "scripts/after-merge.sh off ricknotes"
check "merge opt-out on ricknotes suppresses its merge warning" "$(grep -c 'scripts/after-merge.sh automerge off ricknotes' <<<"$before" || true)" 0

# Only start tickets set off warns about auto-merge only.
mkdir -p "$work/only-start-off"
printf 'active\nricknotes\n' >"$work/only-start-off/projects.off"
echo active >"$work/only-start-off/auto-merge.off"
out=$(AFTER_MERGE_STATE="$work/only-start-off" scripts/after-merge.sh install 2>&1)
before=${out%%systemctl --user enable*}
check "only start tickets off warns once" "$(grep -c 'warning:' <<<"$out" || true)" 1
check "only start tickets off warns about auto-merge" "$before" "scripts/after-merge.sh automerge off ricknotes"
check "only start tickets off omits the start opt-out" "$(grep -c 'scripts/after-merge.sh off ricknotes' <<<"$before" || true)" 0

# Only auto-merge set off warns about starting tickets only.
mkdir -p "$work/only-merge-off"
echo active >"$work/only-merge-off/projects.off"
printf 'active\nricknotes\n' >"$work/only-merge-off/auto-merge.off"
out=$(AFTER_MERGE_STATE="$work/only-merge-off" scripts/after-merge.sh install 2>&1)
before=${out%%systemctl --user enable*}
check "only auto-merge off warns once" "$(grep -c 'warning:' <<<"$out" || true)" 1
check "only auto-merge off warns about starting tickets" "$before" "scripts/after-merge.sh off ricknotes"
check "only auto-merge off omits the merge opt-out" "$(grep -c 'scripts/after-merge.sh automerge off ricknotes' <<<"$before" || true)" 0

# Explicit settings on both switches suppress both warnings.
echo active >"$work/fresh/auto-merge"
echo ricknotes >"$work/fresh/projects.off"
out=$(AFTER_MERGE_STATE="$work/fresh" scripts/after-merge.sh install 2>&1)
check "explicit decisions on both switches suppress the default warnings" "$(grep -c 'warning:' <<<"$out" || true)" 0

scripts/after-merge.sh off ricknotes
scripts/after-merge.sh automerge off ricknotes
out=$(scripts/after-merge.sh install)
echo "$out"
before=${out%%systemctl --user enable*}
check "the unit tells the merge guard which job it is" \
  "$(grep -Fx "Environment=BOARD_OWNER=job:ai-projects-after-merge" "$HOME/.config/systemd/user/ai-projects-after-merge.service" || true)" "BOARD_OWNER"
check "install lists starts before enabling the timer" "$before" "Starts tickets for: active"
check "install lists merges before enabling the timer" "$before" "Merges ticket PRs by itself for: active"
check "the installed service starts the active CI project" "$out" "next-tickets active --yes"
check "the installed service merges the active CI project" "$out" "auto-merge active"
check "neither list nor first pass enables RickNotes" "$(grep -c ricknotes <<<"$out" || true)" 0

scripts/after-merge.sh uninstall
out=$(scripts/after-merge.sh install)
check "uninstall keeps both RickNotes opt-outs on reinstall" "$(grep -c ricknotes <<<"$out" || true)" 0
check "reinstall runs a pass" "$out" "next-tickets active --yes"
scripts/after-merge.sh uninstall --purge
out=$(scripts/after-merge.sh install)
check "purge restores default starts" "$out" "next-tickets ricknotes --yes"
check "purge restores default merges" "$out" "auto-merge active ricknotes"

# The first app-tested gate trusted the committer date, even on a later push.
sed -i '/^# after-merge:/d' "$work/bin/auto-merge.sh"
echo '# after-merge: needs-owner app-tested' >>"$work/bin/auto-merge.sh"
out=$(scripts/after-merge.sh run 2>&1)
paused=$(scripts/after-merge.sh install 2>&1)
check "install warns even if an old tag temporarily pauses defaults" "${paused%%systemctl --user enable*}" "warning: ricknotes"
check "the paused install does not start CI defaults" "$(grep -c '^next-tickets ' <<<"$paused" || true)" 0
check "a committer-date gate cannot merge" "$(grep -c '^auto-merge ' <<<"$out" || true)" 0

# The previous tag knew needs-owner but would merge a PR without app evidence.
sed -i '/^# after-merge:/d' "$work/bin/auto-merge.sh"
echo '# after-merge: needs-owner' >>"$work/bin/auto-merge.sh"
out=$(scripts/after-merge.sh run 2>&1)
check "a pre-app-tested merge script pauses merging" "$(grep -c '^auto-merge ' <<<"$out" || true)" 0
check "the pause names the missing app-tested gate" "$out" "app-tested"

# A reviewed tag must supply the checks alongside the five commands.
unset AFTER_MERGE_SCRIPTS
grep '^# after-merge:' scripts/auto-merge.sh >>"$work/bin/auto-merge.sh"
cp "$work/bin/"*.sh scripts/
git add scripts
git -c user.name=t -c user.email=t@t commit -qm reviewed
git tag server-scripts
out=$(scripts/after-merge.sh run)
check "the reviewed tag enables merges" "$out" "auto-merge active ricknotes"
cmp scripts/ticket-checks.sh "$AFTER_MERGE_STATE/scripts/ticket-checks.sh"
git rm -q scripts/ticket-checks.sh
git -c user.name=t -c user.email=t@t commit -qm incomplete
git tag incomplete
out=$(AFTER_MERGE_TAG=incomplete scripts/after-merge.sh run 2>&1)
check "a tag missing the required checks falls back to the complete install" "$out" "warning: could not read tag incomplete"

# An interrupted copy can leave the latest command beside an old shared gate.
echo '# stale copy' >"$AFTER_MERGE_STATE/scripts/ticket-checks.sh"
out=$(AFTER_MERGE_TAG=incomplete scripts/after-merge.sh run 2>&1)
check "an outdated cached check cannot authorize a merge" "$(grep -c '^auto-merge ' <<<"$out" || true)" 0
((failures == 0))
