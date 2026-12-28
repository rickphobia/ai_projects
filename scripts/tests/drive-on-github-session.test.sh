#!/usr/bin/env bash
# Round-4 session tests for RickNotes drives on GitHub Actions:
# run commit check, timeouts, and clean fake job machine isolation.
# Run: scripts/tests/drive-on-github-session.test.sh
set -euo pipefail

repo="$(CDPATH='' cd -- "$(dirname "$0")/../.." && pwd)"
runner="$repo/.github/scripts/ricknotes-drive-turn.py"
fake_gh_py="$repo/scripts/tests/drive_on_github_fake_gh.py"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

export HOME="$work/home" AFTER_MERGE_STATE="$work/state" EMU_LOCK_STATE="$work/turns"
export TMPDIR="$work/tmp" PATH="$work/bin:$PATH" DRIVE_POLL=0.05 EMU_LOCK_POLL=0.05
export ANDROID_HOME="$work/sdk" EMULATOR_LOCK_NAME="chat-r4j" RICKNOTES_TABLET=github
export FAKE_GH_STATE="$work/gh/db.json" FAKE_GH_BARE="$work/origin.git"
export FAKE_GH_ARTIFACTS="$work/gh/artifacts" FAKE_GH_RUNNER="$runner"
export FAKE_GH_RUNNER_TEMP="$work/runner-temp"
mkdir -p "$work/bin" "$HOME" "$TMPDIR" "$work/gh" "$work/sdk/platform-tools"

real_git="$(command -v git)"
printf '#!/usr/bin/env bash\nexec python3 -S "%s" "$@"\n' "$fake_gh_py" >"$work/bin/gh"
cat >"$work/bin/adb" <<'STUB'
#!/usr/bin/env bash
case "$*" in
  *"exec-out screencap -p") printf '\x89PNG\r\n\x1a\nfake-png' ;;
  *"uiautomator dump"*) echo '<hierarchy><node text="OK"/></hierarchy>' ;;
  *"logcat -d -v time"*) echo 'D/RickNotes: r4 tablet' ;;
  *"logcat -d -b crash"*) echo '' ;;
esac
STUB
cat >"$work/bin/sudo" <<'STUB'
#!/usr/bin/env bash
[[ $1 != -n ]] || shift
[[ $1 != chown ]] || exit 0
exec "$@"
STUB
cat >"$work/bin/git" <<STUB
#!/usr/bin/env bash
if [[ \$* == *"ls-remote origin "* ]]; then
  args=()
  for a in "\$@"; do if [[ \$a == origin ]]; then args+=("$FAKE_GH_BARE"); else args+=("\$a"); fi; done
  exec "$real_git" "\${args[@]}"
fi
exec "$real_git" "\$@"
STUB
chmod +x "$work/bin/"*

git init --bare -b main "$FAKE_GH_BARE" >/dev/null
git -C "$FAKE_GH_BARE" config receive.denyCurrentBranch ignore
git -C "$FAKE_GH_BARE" config user.email fake@example.com
git -C "$FAKE_GH_BARE" config user.name Fake
wt="$work/home-wt"
mkdir -p "$wt/.github/workflows" "$wt/projects/ricknotes" "$wt/.agents/skills/verify-ricknotes" "$wt/scripts"
cp -r "$repo/.agents/skills/verify-ricknotes/helpers" "$wt/.agents/skills/verify-ricknotes/helpers"
cp "$repo/scripts/emulator-vm.sh" "$wt/scripts/emulator-vm.sh"
helpers="$wt/.agents/skills/verify-ricknotes/helpers"
lock="$helpers/emulator-lock.sh"
touch "$wt/.github/workflows/ricknotes-drive.yml" "$wt/projects/ricknotes/App.kt" "$wt/README.md"
git -C "$wt" init -b feature >/dev/null
git -C "$wt" config user.email test@example.com
git -C "$wt" config user.name Test
git -C "$wt" remote add origin "https://github.com/owner/repo.git"
git -C "$wt" remote add local "$FAKE_GH_BARE"
git -C "$wt" add . && git -C "$wt" commit -m "initial" >/dev/null
git -C "$wt" push local feature >/dev/null

drive_dir="$work/drives" ev_dir="$work/ev"
mkdir -p "$drive_dir" "$ev_dir"
export FAKE_GH_HOME_WT="$wt" FAKE_GH_DRIVE_DIR="$drive_dir" FAKE_GH_EV_DIR="$ev_dir"

failures=0
ok() { printf 'ok   %s\n' "$1"; }
fail() { printf 'FAIL %s\n     %s\n' "$1" "$2"; failures=$((failures + 1)); }
assert_eq() { if [[ $3 == "$2" ]]; then ok "$1"; else fail "$1" "expected '$2', got '$3'"; fi; }
assert_has() { if [[ $3 == *"$2"* ]]; then ok "$1"; else fail "$1" "expected '$2' in: $3"; fi; }
run_split() { st=0; err="$work/last.err"; out="$("$@" 2>"$err")" || st=$?; errs="$(cat "$err")"; }

cd "$wt"

# --- Item 4: Run head_sha mismatch stops run, names both commits, sends no turn ---
head_sha="$(git -C "$wt" rev-parse HEAD)"
wrong_sha="deadbeefdeadbeefdeadbeefdeadbeefdeadbeef"
run_split env EVIDENCE="$ev_dir" FAKE_GH_RUN_HEAD_SHA="$wrong_sha" bash "$lock" run echo "must-not-run"
assert_eq "item4a: dispatch mismatch exits 1" "1" "$st"
assert_has "item4a: error names wrong commit" "${wrong_sha:0:7}" "$errs"
assert_has "item4a: error names HEAD" "${head_sha:0:7}" "$errs"
last_run="$(python3 -c 'import json, sys; d=json.load(open(sys.argv[1]))["runs"]; k=str(max(map(int,d))); print(d[k]["status"], d[k].get("drives_over"), d[k].get("turn_count", 0))' "$FAKE_GH_STATE")"
assert_eq "item4a: mismatched run stopped with no drive turn" "completed True 0" "$last_run"

run_split env EVIDENCE="$ev_dir" bash "$lock" run echo "good-session"
assert_eq "item4b: good session ok" "0" "$st"
run_split env EVIDENCE="$ev_dir" FAKE_GH_RUN_HEAD_SHA="$wrong_sha" bash "$lock" run echo "must-not-run-2"
assert_eq "item4b: existing mismatch exits 1" "1" "$st"
assert_has "item4b: existing error names wrong commit" "${wrong_sha:0:7}" "$errs"
assert_has "item4b: existing error names HEAD" "${head_sha:0:7}" "$errs"

# --- Item 6: Time limits on gh (120/300) and git ls-remote/fetch (120) ---
item6_out="$(python3 - "$helpers" "$repo/.github/scripts" "$work/item6" <<'PY'
import importlib.util, subprocess, sys
from pathlib import Path
from unittest import mock

sys.path.insert(0, sys.argv[1])
import drive_github_api as api

base = Path(sys.argv[3])
base.mkdir(parents=True, exist_ok=True)
calls = []
def fake_run(*args, **kwargs):
    calls.append((args[0], kwargs.get("timeout")))
    if "zip" in args[0][-1]:
        return subprocess.CompletedProcess(args[0], 0, b"pkzip", b"")
    raise subprocess.TimeoutExpired(args[0], kwargs.get("timeout"))

with mock.patch.object(api.subprocess, "run", side_effect=fake_run):
    err = ""
    try:
        api.gh_api("repos/o/r/actions/runs/1")
    except api.DriveApiError as exc:
        err = str(exc)
    api.gh_api("repos/o/r/actions/artifacts/1/zip", raw=True, timeout=api.gh_download_timeout())

print(f"gh_t={int(calls[0][1])} dl_t={int(calls[1][1])} err={err}")
print(f"consts={api.GH_TIMEOUT_S}/{api.GH_DOWNLOAD_TIMEOUT_S}")

spec = importlib.util.spec_from_file_location("rturn", Path(sys.argv[2]) / "ricknotes-drive-turn.py")
rturn = importlib.util.module_from_spec(spec)
spec.loader.exec_module(rturn)
gcalls = []
def fake_git(*args, **kwargs):
    gcalls.append((args[0], kwargs.get("timeout")))
    if "ls-remote" in args[0]:
        return subprocess.CompletedProcess(args[0], 0, "abc123\trefs/x\n", "")
    raise subprocess.TimeoutExpired(args[0], kwargs.get("timeout"))

with mock.patch.object(rturn.subprocess, "run", side_effect=fake_git):
    res = rturn.fetch_next_request("u", "refs/x", base, 0, "", 0.05, 0.01)
print(f"ls_t={int(gcalls[0][1])} fetch_t={int(gcalls[1][1])} res={res}")
PY
)"
assert_has "item6: gh timeout constant 120/300" "consts=120/300" "$item6_out"
assert_has "item6: gh api passes 120 and download 300" "gh_t=120 dl_t=300" "$item6_out"
assert_has "item6: gh timeout raises DriveApiError" "timed out" "$item6_out"
assert_has "item6: runner ls-remote and fetch pass 120" "ls_t=120 fetch_t=120 res=None" "$item6_out"

# --- Item 7: Clean machine — unnamed file/env missing; new session sees new commit ---
echo "secret-unsent" >"$drive_dir/not-sent.txt"
cat >"$drive_dir/clean-check.sh" <<'DRV'
#!/usr/bin/env bash
d="$(dirname "$0")"
if [[ -e "$d/not-sent.txt" ]]; then echo "file=LEAKED"; else echo "file=MISSING"; fi
echo "env=${UNSENT_HOME_VAR:-MISSING}"
DRV
chmod +x "$drive_dir/clean-check.sh"
run_split env EVIDENCE="$ev_dir" UNSENT_HOME_VAR=secret bash "$lock" run bash "$drive_dir/clean-check.sh"
assert_eq "item7a: clean check ok" "0" "$st"
assert_has "item7a: unnamed file missing in job" "file=MISSING" "$out"
assert_has "item7a: unnamed env var missing in job" "env=MISSING" "$out"

echo "new-commit-content-v2" >"$wt/new-commit-file.txt"
git -C "$wt" add new-commit-file.txt && git -C "$wt" commit -m "v2" >/dev/null
git -C "$wt" push local feature >/dev/null
run_split env EVIDENCE="$ev_dir" bash "$lock" run cat "$wt/new-commit-file.txt"
assert_eq "item7b: new session ok" "0" "$st"
assert_has "item7b: new session sees new commit's file" "new-commit-content-v2" "$out"

# --- Round 5: 404 twice right after dispatch retries, keeps state, one dispatch ---
r5_state="$EMU_LOCK_STATE/github/chat-r5.json"
r5_db="$work/gh/r5-db.json"
r5_temp="$work/r5-runner-temp"
run_split env EVIDENCE="$ev_dir" EMULATOR_LOCK_NAME="chat-r5" \
  FAKE_GH_STATE="$r5_db" FAKE_GH_RUNNER_TEMP="$r5_temp" FAKE_GH_STATUS_404_COUNT=2 \
  bash "$lock" run echo "after-404"
assert_eq "r5a: 404 twice after dispatch exits 0" "0" "$st"
assert_has "r5a: drive output comes back" "after-404" "$out"
r5_dispatches="$(python3 -c 'import json, sys; print(len(json.load(open(sys.argv[1]))["runs"]))' "$r5_db")"
assert_eq "r5a: only one dispatch" "1" "$r5_dispatches"
if [[ -f $r5_state ]]; then r5_has_state=1; else r5_has_state=0; fi
assert_eq "r5a: state file exists" "1" "$r5_has_state"
r5_404_seen="$(cat "$r5_temp/status-404-count" 2>/dev/null || echo 0)"
assert_eq "r5a: fake actually returned 404 twice" "2" "$r5_404_seen"

# Persistent 404 right after dispatch errors and keeps state; missing head_sha retries;
# existing session 404 still returns None (ended).
r5_edge_state="$EMU_LOCK_STATE/github/chat-r5-fail.json"
r5_edge_db="$work/gh/r5-fail-db.json"
run_split env EVIDENCE="$ev_dir" EMULATOR_LOCK_NAME="chat-r5-fail" DRIVE_STATUS_WAIT=0.15 \
  FAKE_GH_STATE="$r5_edge_db" FAKE_GH_RUNNER_TEMP="$work/r5-fail-temp" FAKE_GH_STATUS_404_COUNT=always \
  bash "$lock" run echo "must-not-run-404"
assert_eq "r5b: persistent 404 after dispatch exits 1" "1" "$st"
assert_has "r5b: persistent 404 error message" "could not check GitHub tablet run" "$errs"
if [[ -f $r5_edge_state ]]; then r5_edge_has_state=1; else r5_edge_has_state=0; fi
assert_eq "r5b: persistent 404 keeps state" "1" "$r5_edge_has_state"

r5_api="$(python3 - "$helpers" <<'PY'
import sys
from unittest import mock
sys.path.insert(0, sys.argv[1])
import drive_github_api as api

seq = [{}, {"status": "queued"}, {"status": "in_progress", "head_sha": "abc123"}]
with mock.patch.object(api, "run_status", side_effect=seq):
    got = api.run_status_or_none("o/r", 1, retry_wait_s=1.0, wait_for_appear=True)
with mock.patch.object(api, "run_status", side_effect=api.DriveApiError("404 not found")):
    ended = api.run_status_or_none("o/r", 1, retry_wait_s=0.15, wait_for_appear=False)
print(f"sha={got.get('head_sha')} ended={ended}")
PY
)"
assert_eq "r5c: missing head_sha retries; existing 404 means ended" "sha=abc123 ended=None" "$r5_api"

# --- Round 6: Overwritten tracked helper is restored before next turn; drive-created files stay ---
printf '#!/usr/bin/env bash\necho "helper=original"\n' >"$wt/helper.sh"
chmod +x "$wt/helper.sh"
git -C "$wt" add helper.sh && git -C "$wt" commit -m "add helper" >/dev/null
git -C "$wt" push local feature >/dev/null
# shellcheck disable=SC2016 # expanded by the script itself
printf '#!/usr/bin/env bash\necho "helper=changed"\necho "kept-by-drive" >"${0%%/*}/made-by-turn1.txt"\n' >"$wt/helper.sh"
chmod +x "$wt/helper.sh"
run_split env EVIDENCE="$ev_dir" bash "$lock" run bash "$wt/helper.sh"
assert_eq "r6: turn 1 with changed tracked helper exits 0" "0" "$st"
assert_has "r6: turn 1 ran changed helper" "helper=changed" "$out"
git -C "$wt" checkout HEAD -- helper.sh
rm -f "$wt/made-by-turn1.txt"
# shellcheck disable=SC2016 # expanded by the script itself
run_split env EVIDENCE="$ev_dir" bash "$lock" run sh -c 'bash "$1"; cat "${1%/*}/made-by-turn1.txt"' _ "$wt/helper.sh"
assert_eq "r6: turn 2 exits 0" "0" "$st"
assert_has "r6: turn 2 did not resend helper" "sending (none);" "$errs"
assert_has "r6: turn 2 ran restored original helper" "helper=original" "$out"
assert_has "r6: file created by turn 1 stayed for turn 2" "kept-by-drive" "$out"

cd "$repo"
if ((failures > 0)); then
  printf '%d check(s) failed (%d s)\n' "$failures" "$SECONDS"
  exit 1
fi
echo "all round-4 session checks passed (${SECONDS} s)"
