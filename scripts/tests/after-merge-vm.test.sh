#!/usr/bin/env bash
# Tests after-merge.sh's VM-stop step: runs even with both RickNotes opt-outs, installs
# stop-idle-vm.sh and emulator-vm.sh from the server-scripts tag (never main), refuses an
# incomplete tag, handles old tags and rollbacks, and keeps pr-alerts.sh running on failure.
# Run: scripts/tests/after-merge-vm.test.sh
set -euo pipefail

repo="$(cd "$(dirname "$0")/../.." && pwd)"
after_merge="$repo/scripts/after-merge.sh"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

export HOME="$work/home" AFTER_MERGE_STATE="$work/state" PATH="$work/bin:$PATH"
export LOG="$work/log" CLAUDE_LOG="$work/claude.log"
config="$HOME/.config/ai-projects/emulator-vm.env"
mkdir -p "$work/bin" "${config%/*}" "$work/seed/.github/workflows" "$work/seed/projects/ricknotes"
touch "$work/seed/projects/ricknotes/README.md"
echo 'jobs: {ricknotes: {}}' >"$work/seed/.github/workflows/ci.yml"

cat >"$work/bin/gcloud" <<'STUB'
#!/usr/bin/env bash
echo "gcloud $*" >>"$LOG"
STUB
cat >"$work/bin/tmux" <<'STUB'
#!/usr/bin/env bash
case $1 in
  has-session) [[ $3 == =emu-tunnel && -f $HOME/tunnel ]] ;;
  kill-session) [[ $3 == =emu-tunnel ]] && { echo "tmux $*" >>"$LOG"; rm -f "$HOME/tunnel"; } ;;
  *) exit 1 ;;
esac
STUB
cat >"$work/bin/claude" <<'STUB'
#!/usr/bin/env bash
echo "claude $*" >>"$CLAUDE_LOG"
if [[ ${FAKE_CLAUDE_FAIL:-0} == 1 ]]; then echo "auth expired" >&2; exit 1; fi
echo '[]'
STUB
chmod +x "$work/bin/"*

git init -q --bare -b main "$work/origin.git"
git -C "$work/seed" init -q -b main
seed() { git -C "$work/seed" -c user.name=t -c user.email=t@t "$@"; }
make_stubs() { # make_stubs <dir> <version> [skip_file]
  local dir=$1 ver=$2 skip=${3:-} stub
  mkdir -p "$dir"
  rm -f "$dir/"*.sh
  for stub in auto-merge.sh fix-conflicts.sh stop-merged.sh next-tickets.sh pr-alerts.sh; do
    # shellcheck disable=SC2016
    printf '#!/usr/bin/env bash\necho "%s@%s $*" >>"$LOG"\n' "$stub" "$ver" >"$dir/$stub"
  done
  cp "$repo/scripts/ticket-checks.sh" "$dir/"
  grep '^# after-merge:' "$repo/scripts/auto-merge.sh" >>"$dir/auto-merge.sh"
  if [[ $skip != old ]]; then
    [[ $skip == stop ]] || cp "$repo/scripts/stop-idle-vm.sh" "$dir/"
    [[ $skip == lib ]] || cp "$repo/scripts/emulator-vm.sh" "$dir/"
  fi
  chmod +x "$dir/"*.sh
}
tag_here() { seed tag -f server-scripts >/dev/null && seed push -qf "$work/origin.git" refs/tags/server-scripts; }
publish() { seed add -A && seed commit -qm "$1" && seed push -q "$work/origin.git" main; }

make_stubs "$work/seed/scripts" v1
publish v1
tag_here
git clone -q "$work/origin.git" "$work/repo"
export AFTER_MERGE_REPO="$work/repo"

failures=0
ok() { printf 'ok   %s\n' "$1"; }
fail() { printf 'FAIL %s\n     %s\n' "$1" "$2"; failures=$((failures + 1)); }
assert_eq() { if [[ $3 == "$2" ]]; then ok "$1"; else fail "$1" "expected '$2', got '$3'"; fi; }
assert_has() { if [[ $3 == *"$2"* ]]; then ok "$1"; else fail "$1" "expected '$2' in: $3"; fi; }

cat >"$config" <<'CONFIG'
EMULATOR_VM_INSTANCE=fixture
EMULATOR_VM_ZONE='test-zone'
EMULATOR_VM_PROJECT="test-project"
CONFIG

# 1. Both RickNotes opt-outs set; VM stop still installs from tag and runs on the pass.
"$after_merge" off ricknotes >/dev/null
"$after_merge" automerge off ricknotes >/dev/null
: >"$LOG"; touch "$HOME/tunnel"
st=0; out=$("$after_merge" run 2>&1) || st=$?
assert_eq "both opt-outs: pass exits 0" "0" "$st"
cmp "$repo/scripts/stop-idle-vm.sh" "$AFTER_MERGE_STATE/scripts/stop-idle-vm.sh"
cmp "$repo/scripts/emulator-vm.sh" "$AFTER_MERGE_STATE/scripts/emulator-vm.sh"
ok "tag installs both stop-idle-vm.sh and emulator-vm.sh"
log=$(cat "$LOG")
assert_has "both opt-outs: stops idle VM" "gcloud compute instances stop fixture --zone=test-zone --project=test-project -q" "$log"
assert_has "both opt-outs: closes tunnel" "tmux kill-session -t =emu-tunnel" "$log"
assert_eq "both opt-outs: does not start ricknotes" "0" "$(grep -c 'next-tickets' "$LOG" || true)"
assert_eq "both opt-outs: does not merge ricknotes" "0" "$(grep -c 'auto-merge' "$LOG" || true)"
assert_has "pr-alerts.sh runs last" "pr-alerts.sh@v1" "$(tail -1 "$LOG")"

# 2. Failed stop-idle-vm.sh fails the pass and still runs pr-alerts.sh.
: >"$LOG"; touch "$HOME/tunnel"
st=0; out=$(FAKE_CLAUDE_FAIL=1 "$after_merge" run 2>&1) || st=$?
assert_eq "failed VM stop: pass exits 1" "1" "$st"
assert_has "failed VM stop: logs failure" "stop-idle-vm.sh failed" "$out"
assert_eq "failed VM stop: does not stop VM" "0" "$(grep -c 'instances stop' "$LOG" || true)"
assert_has "failed VM stop: still runs pr-alerts.sh" "pr-alerts.sh@v1" "$(tail -1 "$LOG")"

# 3. A tag with stop-idle-vm.sh but missing emulator-vm.sh is refused completely.
make_stubs "$work/seed/scripts" half lib
publish half
tag_here
: >"$LOG"; touch "$HOME/tunnel"
st=0; out=$("$after_merge" run 2>&1) || st=$?
assert_has "incomplete tag: warns about missing emulator-vm.sh" "scripts/emulator-vm.sh" "$out"
assert_eq "incomplete tag: keeps v1 scripts" "1" "$(grep -c 'pr-alerts.sh@v1' "$LOG" || true)"
assert_eq "incomplete tag: never installs half release" "0" "$(grep -c '@half' "$LOG" || true)"

# 4. Rolling back to an old tag without stop-idle-vm.sh removes stale cached VM scripts and warns.
make_stubs "$work/seed/scripts" old old
publish old
tag_here
: >"$LOG"; touch "$HOME/tunnel"
st=0; out=$("$after_merge" run 2>&1) || st=$?
assert_eq "old tag rollback: pass exits 0" "0" "$st"
assert_has "old tag rollback: warns stop-idle-vm.sh missing" "no stop-idle-vm.sh" "$out"
assert_eq "old tag rollback: runs old scripts" "1" "$(grep -c 'pr-alerts.sh@old' "$LOG" || true)"
assert_eq "old tag rollback: does not stop VM via stale script" "0" "$(grep -c 'instances stop' "$LOG" || true)"
if [[ -e $AFTER_MERGE_STATE/scripts/stop-idle-vm.sh || -e $AFTER_MERGE_STATE/scripts/emulator-vm.sh ]]; then
  fail "old tag rollback: stale VM scripts removed" "still present in $AFTER_MERGE_STATE/scripts"
else
  ok "old tag rollback: stale VM scripts removed"
fi

# 5. A tag with emulator-vm.sh only (like f335931) also works as an old tag without failing.
make_stubs "$work/seed/scripts" libonly stop
publish libonly
tag_here
: >"$LOG"; touch "$HOME/tunnel"
st=0; out=$("$after_merge" run 2>&1) || st=$?
assert_eq "lib-only tag: pass exits 0" "0" "$st"
assert_has "lib-only tag: warns stop-idle-vm.sh missing" "no stop-idle-vm.sh" "$out"
assert_eq "lib-only tag: runs libonly scripts" "1" "$(grep -c 'pr-alerts.sh@libonly' "$LOG" || true)"

# 6. Never executes stop-idle-vm.sh from main when tag lacks it.
make_stubs "$work/seed/scripts" on-main
publish on-main
: >"$LOG"; touch "$HOME/tunnel"
st=0; out=$("$after_merge" run 2>&1) || st=$?
assert_eq "main ahead of tag: never stops VM from main" "0" "$(grep -c 'instances stop' "$LOG" || true)"
assert_eq "main ahead of tag: never runs main scripts" "0" "$(grep -c '@on-main' "$LOG" || true)"

if ((failures > 0)); then
  printf '%d check(s) failed\n' "$failures"
  exit 1
fi
echo "all checks passed"
