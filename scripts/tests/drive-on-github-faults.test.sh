#!/usr/bin/env bash
# Round-2 regression tests for RickNotes drives on GitHub Actions.
# Run: scripts/tests/drive-on-github-faults.test.sh
set -euo pipefail

repo="$(CDPATH='' cd -- "$(dirname "$0")/../.." && pwd)"
runner="$repo/.github/scripts/ricknotes-drive-turn.py"
fake_gh_py="$repo/scripts/tests/drive_on_github_fake_gh.py"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

export HOME="$work/home" AFTER_MERGE_STATE="$work/state" EMU_LOCK_STATE="$work/turns"
export TMPDIR="$work/tmp" PATH="$work/bin:$PATH" DRIVE_POLL=0.05 EMU_LOCK_POLL=0.05
export ANDROID_HOME="$work/sdk" EMULATOR_LOCK_NAME="chat-r2" RICKNOTES_TABLET=github
export FAKE_GH_STATE="$work/gh/db.json" FAKE_GH_BARE="$work/origin.git"
export FAKE_GH_CHECKOUT="$work/runner-checkout" FAKE_GH_ARTIFACTS="$work/gh/artifacts"
export FAKE_GH_RUNNER="$runner" FAKE_GH_RUNNER_TEMP="$work/runner-temp"
mkdir -p "$work/bin" "$HOME" "$TMPDIR" "$work/gh" "$work/sdk/platform-tools"

real_git="$(command -v git)"
printf '#!/usr/bin/env bash\nexec python3 -S "%s" "$@"\n' "$fake_gh_py" >"$work/bin/gh"
cat >"$work/bin/adb" <<'STUB'
#!/usr/bin/env bash
case "$*" in
  *"exec-out screencap -p") printf '\x89PNG\r\n\x1a\nfake-png' ;;
  *"uiautomator dump"*) echo '<hierarchy><node text="OK"/></hierarchy>' ;;
  *"logcat -d -v time"*) echo 'D/RickNotes: r2 tablet' ;;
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
git clone -b feature "$FAKE_GH_BARE" "$FAKE_GH_CHECKOUT" >/dev/null 2>&1

drive_dir="$work/drives" ev_dir="$work/ev"
mkdir -p "$drive_dir" "$ev_dir"
export FAKE_GH_HOME_WT="$wt" FAKE_GH_DRIVE_DIR="$drive_dir" FAKE_GH_EV_DIR="$ev_dir"

failures=0
ok() { printf 'ok   %s\n' "$1"; }
fail() { printf 'FAIL %s\n     %s\n' "$1" "$2"; failures=$((failures + 1)); }
assert_eq() { if [[ $3 == "$2" ]]; then ok "$1"; else fail "$1" "expected '$2', got '$3'"; fi; }
assert_has() { if [[ $3 == *"$2"* ]]; then ok "$1"; else fail "$1" "expected '$2' in: $3"; fi; }
assert_lacks() { if [[ $3 != *"$2"* ]]; then ok "$1"; else fail "$1" "did not expect '$2' in: $3"; fi; }
run_split() { st=0; err="$work/last.err"; out="$("$@" 2>"$err")" || st=$?; errs="$(cat "$err")"; }

cd "$wt"

# --- Item 5: Refused file starts no run ---
echo "SECRET=1" >"$work/.env.local"
run_split env DRIVE_FILES="$work/.env.local" bash "$lock" run echo nope
assert_eq "refused before boot: exits 1" "1" "$st"
assert_has "refused before boot: dotenv message" "refusing dotenv file" "$errs"
assert_eq "refused before boot: no run started" "0" "$([[ -f $FAKE_GH_STATE ]] && echo 1 || echo 0)"

# --- Item 1: Run killed right after push; next run returns second command's output ---
run_split env EVIDENCE="$ev_dir" bash "$lock" run echo "warmup"
assert_eq "warmup run ok" "0" "$st"
run_split env EVIDENCE="$ev_dir" FAKE_GH_KILL_PARENT_AFTER_PUSH=1 bash "$lock" run echo "stale-first"
if [[ $st -ne 0 ]]; then ok "killed run exited non-zero ($st)"; else fail "killed run exited non-zero" "got 0"; fi
run_split env EVIDENCE="$ev_dir" bash "$lock" run echo "fresh-second"
assert_eq "post-kill run exits 0" "0" "$st"
assert_has "post-kill run gets second output" "fresh-second" "$out"
assert_lacks "post-kill run does not return stale output" "stale-first" "$out"

# --- Item 2: Transient run_status failures retry; persistent failure errors and keeps state ---
run_split env EVIDENCE="$ev_dir" FAKE_GH_STATUS_FAIL_COUNT=2 bash "$lock" run echo "after-hiccup"
assert_eq "transient status failure recovers" "0" "$st"
assert_has "transient status failure output" "after-hiccup" "$out"
dispatch_count="$(python3 -c 'import json, sys; print(len(json.load(open(sys.argv[1]))["runs"]))' "$FAKE_GH_STATE")"
assert_eq "transient status failure: no second dispatch" "1" "$dispatch_count"

state_file="$EMU_LOCK_STATE/github/chat-r2.json"
before_state="$(cat "$state_file")"
run_split env EVIDENCE="$ev_dir" FAKE_GH_STATUS_FAIL_COUNT=always DRIVE_STATUS_WAIT=0.15 bash "$lock" run echo "no"
assert_eq "persistent status failure exits 1" "1" "$st"
assert_has "persistent status failure message" "could not check GitHub tablet run" "$errs"
assert_eq "persistent status failure keeps state" "$before_state" "$(cat "$state_file")"

# --- Item 3: Run from another folder uses helper's worktree; drive cwd is that other folder ---
other_dir="$work/other-repo"
mkdir -p "$other_dir"
git -C "$other_dir" init -b wrong-branch >/dev/null
git -C "$other_dir" config user.email other@example.com
git -C "$other_dir" config user.name Other
echo hi >"$other_dir/f.txt"
git -C "$other_dir" add f.txt && git -C "$other_dir" commit -m "other" >/dev/null
(
  cd "$other_dir"
  run_split env EVIDENCE="$ev_dir" bash "$lock" run pwd
  printf '%s\n%s\n' "$st" "$out" >"$work/item3.out"
)
item3_st="$(sed -n '1p' "$work/item3.out")"
item3_pwd="$(sed -n '2p' "$work/item3.out")"
assert_eq "other folder run exits 0" "0" "$item3_st"
assert_eq "other folder drive cwd matches caller" "$other_dir" "$item3_pwd"

# --- Item 4: Too-wide folders excluded on both sides; warning for script straight in wide folder ---
cat >"$HOME/wide-drive.sh" <<'DRV'
#!/usr/bin/env bash
echo "wide-ran"
echo "should-stay" >"$HOME/wide-sibling.txt"
mkdir -p "$EVIDENCE"
echo "ev-kept" >"$EVIDENCE/wide-ev.txt"
DRV
chmod +x "$HOME/wide-drive.sh"
(
  cd "$HOME"
  run_split env EVIDENCE="$ev_dir" bash "$lock" run bash "$HOME/wide-drive.sh"
  printf '%s\n' "$st" >"$work/item4.st"
  cp "$err" "$work/item4.err"
)
assert_eq "wide script exits 0" "0" "$(cat "$work/item4.st")"
assert_has "wide script warns only EVIDENCE comes back" "only EVIDENCE comes back" "$(cat "$work/item4.err")"
assert_has "wide script returns 1 file (only EVIDENCE)" "1 file(s) came back" "$(cat "$work/item4.err")"
assert_eq "wide script evidence came back" "ev-kept" "$(cat "$ev_dir/wide-ev.txt")"
rm -f "$HOME/wide-sibling.txt"

wide_check="$(python3 - "$helpers" "$HOME" "$ev_dir" <<'PY'
import sys
from pathlib import Path
sys.path.insert(0, sys.argv[1])
from drive_pack import PackError, allowed_result_roots
from drive_unpack import unpack_results_tar
import io, tarfile

home, ev = Path(sys.argv[2]), Path(sys.argv[3])
roots = allowed_result_roots(home, [home / "wide-drive.sh"], {"EVIDENCE": str(ev)}, home)
root_strs = [str(r) for r in roots]
bad = [r for r in (Path("/"), Path("/tmp"), home, home.parent) if str(r) in root_strs]
buf = io.BytesIO()
with tarfile.open(fileobj=buf, mode="w:gz") as tar:
    data = b"pwn"
    info = tarfile.TarInfo(f"{str(home).lstrip('/')}/evil-home.txt")
    info.size = len(data)
    tar.addfile(info, io.BytesIO(data))
refused = False
try:
    unpack_results_tar(buf.getvalue(), roots, ev)
except PackError:
    refused = True
print(f"bad={bad} refused={refused}")
PY
)"
assert_eq "wide roots excluded and home rejects wide tar" "bad=[] refused=True" "$wide_check"

# --- Item 6: Hostile tar prints output, keeps captures, preserves non-zero drive exit code ---
hostile_tar="$work/hostile-exit.tar.gz"
python3 - "$hostile_tar" "$ev_dir" <<'PY'
import io, sys, tarfile
with tarfile.open(sys.argv[1], "w:gz") as tar:
    data = b"nope"
    info = tarfile.TarInfo("../escape.txt"); info.size = len(data); tar.addfile(info, io.BytesIO(data))
PY
cat >"$drive_dir/fail-drive.sh" <<'DRV'
#!/usr/bin/env bash
echo "drive-stdout-before-refusal"
exit 7
DRV
chmod +x "$drive_dir/fail-drive.sh"
run_split env EVIDENCE="$ev_dir" FAKE_GH_HOSTILE_TAR="$hostile_tar" bash "$lock" run bash "$drive_dir/fail-drive.sh"
assert_eq "hostile tar preserves non-zero exit code" "7" "$st"
assert_has "hostile tar prints drive output" "drive-stdout-before-refusal" "$out"
assert_has "hostile tar prints refusal message" "refusing unsafe path component" "$errs"
last_run_id="$(python3 -c 'import json, sys; print(json.load(open(sys.argv[1]))["run_id"])' "$state_file")"
last_turn="$(python3 -c 'import json, sys; print(json.load(open(sys.argv[1]))["last_turn"])' "$state_file")"
assert_eq "hostile tar keeps screen.png capture" "1" "$([[ -f "$ev_dir/github-$last_run_id-turn-$last_turn/screen.png" ]] && echo 1 || echo 0)"

# --- Item 7: Artifact list pagination (31 artifacts) ---
page_check="$(python3 - "$helpers" "$FAKE_GH_STATE" <<'PY'
import json, sys
from pathlib import Path
sys.path.insert(0, sys.argv[1])
from drive_github_api import find_artifact, gh_api

db_path = Path(sys.argv[2])
db = json.loads(db_path.read_text(encoding="utf-8"))
arts = [{"id": 500, "run_id": 777, "name": "tablet-ready", "expired": False}]
for i in range(1, 31):
    arts.append({"id": 500 + i, "run_id": 777, "name": f"turn-{i}", "expired": False})
db["artifacts"].extend(arts)
db_path.write_text(json.dumps(db), encoding="utf-8")
plain = gh_api("repos/owner/repo/actions/runs/777/artifacts")
oldest = find_artifact("owner/repo", 777, "tablet-ready")
newest = find_artifact("owner/repo", 777, "turn-30")
print(f"plain={len(plain['artifacts'])} oldest={oldest} newest={newest}")
PY
)"
assert_eq "31 artifacts: default caps at 30, find_artifact finds both ends" "plain=30 oldest=500 newest=530" "$page_check"

# --- Item 8: Runner uses ls-remote and skips fetch when SHA unchanged; sets GIT_TERMINAL_PROMPT=0 ---
git_log="$work/git-calls.log"
poll_bin="$work/poll-bin"
mkdir -p "$poll_bin"
cat >"$poll_bin/git" <<STUB
#!/usr/bin/env bash
printf 'prompt=%s args=%s\n' "\${GIT_TERMINAL_PROMPT:-unset}" "\$*" >>"$git_log"
if [[ \$* == *"ls-remote"* ]]; then
  echo "deadbeefdeadbeefdeadbeefdeadbeefdeadbeef	refs/ricknotes-drive/888"
  exit 0
fi
exit 1
STUB
chmod +x "$poll_bin/git"
idle_env="$work/poll.env"
PATH="$poll_bin:$PATH" DRIVE_REPO_URL="$FAKE_GH_BARE" DRIVE_RUN_ID=888 DRIVE_CHECKOUT="$FAKE_GH_CHECKOUT" \
  DRIVE_LAST_TURN=1 DRIVE_LAST_SHA="deadbeefdeadbeefdeadbeefdeadbeefdeadbeef" \
  DRIVE_IDLE_TIMEOUT_S=0.15 DRIVE_POLL_S=0.05 GITHUB_ENV="$idle_env" python3 "$runner"
assert_has "poll sets GIT_TERMINAL_PROMPT=0" "prompt=0" "$(cat "$git_log")"
assert_has "poll calls ls-remote" "ls-remote" "$(cat "$git_log")"
assert_lacks "poll skips fetch when sha unchanged" " fetch " "$(cat "$git_log")"

# --- Item 10: Runner exception includes traceback in output.txt ---
tb_check="$(python3 - "$repo/.github/scripts" "$work/tb-out" "$FAKE_GH_CHECKOUT" <<'PY'
import io, os, sys, tarfile
from pathlib import Path
sys.path.insert(0, sys.argv[1])
import importlib.util
spec = importlib.util.spec_from_file_location("rturn", Path(sys.argv[1]) / "ricknotes-drive-turn.py")
mod = importlib.util.module_from_spec(spec)
spec.loader.exec_module(mod)
os.environ["DRIVE_OUT_ROOT"] = sys.argv[2]
Path(sys.argv[2]).mkdir(parents=True, exist_ok=True)
buf = io.BytesIO()
with tarfile.open(fileobj=buf, mode="w:gz"):
    pass
req = {"turn": 1, "worktree": sys.argv[3], "cwd": sys.argv[3], "env": {}, "files": [], "cmd": None}
mod.execute_turn(req, buf.getvalue(), "abc", Path(sys.argv[3]), 5)
print((Path(sys.argv[2]) / "ricknotes-drive-turn-1" / "output.txt").read_text(encoding="utf-8"))
PY
)"
assert_has "runner exception includes traceback" "Traceback" "$tb_check"

cd "$repo"
if ((failures > 0)); then
  printf '%d check(s) failed (%d s)\n' "$failures" "$SECONDS"
  exit 1
fi
echo "all round-2 checks passed (${SECONDS} s)"
