#!/usr/bin/env bash
# Offline end-to-end tests for RickNotes drives on GitHub Actions.
# Uses a fake `gh` over a local bare git repo, a fake `adb`, and the real runner script.
# Run: scripts/tests/drive-on-github.test.sh
set -euo pipefail

repo="$(CDPATH='' cd -- "$(dirname "$0")/../.." && pwd)"
helpers="$repo/.agents/skills/verify-ricknotes/helpers"
lock="$helpers/emulator-lock.sh"
runner="$repo/.github/scripts/ricknotes-drive-turn.py"
fake_gh_py="$repo/scripts/tests/drive_on_github_fake_gh.py"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

export HOME="$work/home" AFTER_MERGE_STATE="$work/state" EMU_LOCK_STATE="$work/turns"
export TMPDIR="$work/tmp" PATH="$work/bin:$PATH" DRIVE_POLL=0.05 EMU_LOCK_POLL=0.05
export ANDROID_HOME="$work/sdk" EMULATOR_LOCK_NAME="chat-one"
export FAKE_GH_STATE="$work/gh/db.json" FAKE_GH_BARE="$work/origin.git"
export FAKE_GH_CHECKOUT="$work/runner-checkout" FAKE_GH_ARTIFACTS="$work/gh/artifacts"
export FAKE_GH_RUNNER="$runner" FAKE_GH_RUNNER_TEMP="$work/runner-temp"
config="$HOME/.config/ai-projects"
mkdir -p "$work/bin" "$config" "$TMPDIR" "$work/gh" "$work/sdk/platform-tools"

real_git="$(command -v git)"
printf '#!/usr/bin/env bash\nexec python3 -S "%s" "$@"\n' "$fake_gh_py" >"$work/bin/gh"
cat >"$work/bin/adb" <<STUB
#!/usr/bin/env bash
[[ ! -f "$work/adb-fail" ]] || exit 1
case "\$*" in
  devices) echo "List of devices attached" ;;
  start-server) exit 0 ;;
  *"exec-out screencap -p") printf '\x89PNG\r\n\x1a\nfake-png' ;;
  *"uiautomator dump"*) echo '<hierarchy><node text="OK"/></hierarchy>' ;;
  *"logcat -d -v time"*) echo 'D/RickNotes: hello from fake tablet' ;;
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
cp -r "$helpers" "$wt/.agents/skills/verify-ricknotes/helpers"
cp "$repo/scripts/emulator-vm.sh" "$wt/scripts/emulator-vm.sh"
helpers="$wt/.agents/skills/verify-ricknotes/helpers"
lock="$helpers/emulator-lock.sh"
touch "$wt/.github/workflows/ricknotes-drive.yml" "$wt/projects/ricknotes/App.kt" "$wt/README.md"
printf 'ignored\n' >"$wt/projects/ricknotes/.gitignore"
git -C "$wt" init -b feature >/dev/null
git -C "$wt" config user.email test@example.com
git -C "$wt" config user.name Test
git -C "$wt" remote add origin "https://github.com/owner/repo.git"
git -C "$wt" remote add local "$FAKE_GH_BARE"
git -C "$wt" add . && git -C "$wt" commit -m "initial" >/dev/null
git -C "$wt" push local feature >/dev/null
git clone -b feature "$FAKE_GH_BARE" "$FAKE_GH_CHECKOUT" >/dev/null 2>&1

failures=0
ok() { printf 'ok   %s\n' "$1"; }
fail() { printf 'FAIL %s\n     %s\n' "$1" "$2"; failures=$((failures + 1)); }
assert_eq() { if [[ $3 == "$2" ]]; then ok "$1"; else fail "$1" "expected '$2', got '$3'"; fi; }
assert_has() { if [[ $3 == *"$2"* ]]; then ok "$1"; else fail "$1" "expected '$2' in: $3"; fi; }
run() { st=0; out="$("$@" 2>&1)" || st=$?; }
run_split() { st=0; err="$work/last.err"; out="$("$@" 2>"$err")" || st=$?; errs="$(cat "$err")"; }
vm_cfg() { printf 'EMULATOR_VM_INSTANCE=%s\nEMULATOR_VM_ZONE=z\nEMULATOR_VM_PROJECT=p\n%s' "$1" "$2"; }
check_routing() { run bash -c "source '$helpers/emulator-lock.sh'; tablets_on_github"; }

# --- 1. Routing: tablets_on_github ---
rm -f "$config/emulator-vm"*.env
check_routing; assert_eq "no config: not GitHub" "1" "$st"
vm_cfg a "" >"$config/emulator-vm.env"
check_routing; assert_eq "no start check: stays on VM" "1" "$st"
vm_cfg a $'EMULATOR_VM_START_CHECK="exit 1"\n' >"$config/emulator-vm.env"
vm_cfg b $'EMULATOR_VM_START_CHECK="exit 0"\n' >"$config/emulator-vm-2.env"
check_routing; assert_eq "one no and one yes: stays on VM" "1" "$st"
vm_cfg b $'EMULATOR_VM_START_CHECK="exit 1"\n' >"$config/emulator-vm-2.env"
check_routing; assert_eq "both checks say no: goes to GitHub" "0" "$st"
vm_cfg b $'EMULATOR_VM_START_CHECK="sleep 2"\n' >"$config/emulator-vm-2.env"
run env EMULATOR_VM_CHECK_TIMEOUT=1 bash -c "source '$helpers/emulator-lock.sh'; tablets_on_github"
assert_eq "timed-out check (124): stays on VM" "1" "$st"
vm_cfg b $'EMULATOR_VM_START_CHECK="exit 0"\n' >"$config/emulator-vm-2.env"
mkdir -p "$EMU_LOCK_STATE/ricknotes-tablet" "$EMU_LOCK_STATE/ricknotes-tablet-2"
echo failed | tee "$EMU_LOCK_STATE/ricknotes-tablet/emulator.refused" >"$EMU_LOCK_STATE/ricknotes-tablet-2/emulator.refused"
check_routing; assert_eq "emulator.refused mark is not a no" "1" "$st"
rm -f "$config/emulator-vm-2.env"
run env RICKNOTES_TABLET=github bash -c "source '$helpers/emulator-lock.sh'; tablets_on_github"
assert_eq "RICKNOTES_TABLET=github forces GitHub" "0" "$st"

# Held VM tablet stays on VM even with RICKNOTES_TABLET=github.
mkdir -p "$EMU_LOCK_STATE/emulator.lock"
echo "chat-one" >"$EMU_LOCK_STATE/emulator.lock/owner"
run env RICKNOTES_TABLET=github bash "$lock" acquire chat-one 0
assert_has "held VM tablet stays on acquire" "already yours: ricknotes-tablet" "$out"
run env RICKNOTES_TABLET=github bash "$lock" run echo "still-vm"
assert_has "held VM tablet stays on run" "still-vm" "$out"

# Lone tablet whose start check says no gives back its turn at boot.
vm_cfg a $'EMULATOR_VM_START_CHECK="echo nope; exit 1"\n' >"$config/emulator-vm.env"
run bash "$helpers/boot-emulator.sh"
assert_eq "lone tablet start check no: exits 3" "3" "$st"
assert_eq "lone tablet start check no: turn released" "" "$(cat "$EMU_LOCK_STATE/emulator.lock/owner" 2>/dev/null || true)"
rm -rf "$EMU_LOCK_STATE/emulator.lock" "$EMU_LOCK_STATE/emulator.holder"
run bash -c "source '$lock'; require_emulator_lock"
assert_has "require_emulator_lock mentions GitHub script flow" "no Cloud machine may start" "$out"
assert_has "require_emulator_lock gives run command" "emulator-lock.sh run bash my-drive.sh" "$out"

# --- 2. Three runs on one session, args with spaces, exit code, files back, env stripped ---
export RICKNOTES_TABLET=github
drive_dir="$work/drives" ev_dir="$work/ev"
mkdir -p "$drive_dir" "$ev_dir"
export FAKE_GH_HOME_WT="$wt" FAKE_GH_DRIVE_DIR="$drive_dir" FAKE_GH_EV_DIR="$ev_dir"
echo "before" >"$drive_dir/sibling.txt"
cat >"$drive_dir/drive.sh" <<'DRV'
#!/usr/bin/env bash
set -euo pipefail
echo "arg1=[$1] turn=$TURN_NUM gh=${GITHUB_TOKEN:-unset} serial=$ANDROID_SERIAL"
echo "changed" >"$(dirname "$0")/sibling.txt"
mkdir -p "$EVIDENCE"
echo "shot-$TURN_NUM" >"$EVIDENCE/shot-$TURN_NUM.txt"
exit "${TURN_EXIT:-0}"
DRV
chmod +x "$drive_dir/drive.sh"

cd "$wt"
run_split env EVIDENCE="$ev_dir" DRIVE_ENV=TURN_NUM,TURN_EXIT TURN_NUM=1 TURN_EXIT=0 \
  bash "$lock" run bash "$drive_dir/drive.sh" "hello world"
assert_eq "turn 1 exit 0" "0" "$st"
assert_has "turn 1 output and spaces and stripped GITHUB_TOKEN" "arg1=[hello world] turn=1 gh=unset serial=emulator-5554" "$out"
assert_has "turn 1 public warning names file" "Public repo: sending $drive_dir/drive.sh" "$errs"
assert_has "turn 1 stderr summary" "github-100-turn-1:" "$errs"
assert_eq "sibling file came back" "changed" "$(cat "$drive_dir/sibling.txt")"
assert_eq "evidence file came back" "shot-1" "$(cat "$ev_dir/shot-1.txt")"
assert_eq "screen.png captured" $'\x89PNG\r\n\x1a\nfake-png' "$(cat "$ev_dir/github-100-turn-1/screen.png")"
assert_has "screen.xml captured" "OK" "$(cat "$ev_dir/github-100-turn-1/screen.xml")"
assert_has "logcat.txt captured" "hello from fake tablet" "$(cat "$ev_dir/github-100-turn-1/logcat.txt")"

touch "$work/adb-fail"
run_split env EVIDENCE="$ev_dir" DRIVE_ENV=TURN_NUM,TURN_EXIT TURN_NUM=2 TURN_EXIT=7 \
  bash "$lock" run bash "$drive_dir/drive.sh" "second arg"
rm -f "$work/adb-fail"
assert_eq "turn 2 exit code passes through" "7" "$st"
assert_has "turn 2 output says tablet capture failed" "tablet capture" "$out"
assert_eq "turn 2 evidence came back" "shot-2" "$(cat "$ev_dir/shot-2.txt")"

run_split env EVIDENCE="$ev_dir" DRIVE_ENV=TURN_NUM,TURN_EXIT TURN_NUM=3 TURN_EXIT=0 \
  bash "$lock" run bash "$drive_dir/drive.sh" "third"
assert_eq "turn 3 exit 0" "0" "$st"
assert_has "turn 3 stderr summary" "github-100-turn-3:" "$errs"
run_split env EVIDENCE="$ev_dir" bash "$lock" run echo "$wt/README.md"
assert_eq "tracked unchanged arg: exit 0" "0" "$st"
assert_has "tracked unchanged arg: not sent" "sending (none);" "$errs"

dispatch_count="$(python3 -c 'import json, sys; print(len(json.load(open(sys.argv[1]))["runs"]))' "$FAKE_GH_STATE")"
assert_eq "runs used one dispatch" "1" "$dispatch_count"
run bash "$lock" who
assert_has "who lists github session" "github (chat-one): run 100" "$out"
assert_has "who shows turn 4" "turn 4" "$out"

# --- 3. Refusals: secret files, secret vars, folders, symlinks, git state ---
echo "SECRET=1" >"$work/.env.local"
mkdir -p "$HOME/.ssh" "$HOME/.config" "$HOME/keys"
echo k | tee "$HOME/.ssh/id_rsa" "$HOME/.config/token" >"$HOME/keys/k.pem"
ln -s "$drive_dir/sibling.txt" "$drive_dir/link.txt"
for pair in \
  "dotenv:$work/.env.local:refusing dotenv file" \
  "ssh folder:$HOME/.ssh/id_rsa:refusing file under secret folder" \
  "config folder:$HOME/.config/token:refusing file under secret folder" \
  "keys folder:$HOME/keys/k.pem:refusing file under secret folder" \
  "folder:$drive_dir:DRIVE_FILES entry is not a regular file" \
  "symlink:$drive_dir/link.txt:refusing symlink"; do
  IFS=: read -r label path want <<<"$pair"
  run env DRIVE_FILES="$path" bash "$lock" run echo hi
  assert_has "$label refused" "1 error: $want" "$st $out"
done
run env DRIVE_ENV=MY_API_TOKEN MY_API_TOKEN=abc bash "$lock" run echo hi
assert_has "secret env var refused" "1 error: refusing to send secret-looking variable" "$st $out"

echo "dirty" >"$wt/projects/ricknotes/untracked.kt"
run bash "$lock" run echo hi
assert_has "untracked file in projects/ricknotes refused" "1 error: uncommitted or untracked changes" "$st $out"
rm "$wt/projects/ricknotes/untracked.kt"
echo "ignored" >"$wt/projects/ricknotes/ignored"
run_split env EVIDENCE="$ev_dir" bash "$lock" run echo ignored-ok
assert_eq "ignored file in projects/ricknotes allowed" "0" "$st"
rm "$wt/projects/ricknotes/ignored"
git -C "$wt" checkout --detach HEAD >/dev/null 2>&1
run bash "$lock" run echo hi
assert_has "detached HEAD refused" "1 error: HEAD is detached" "$st $out"
git -C "$wt" checkout feature >/dev/null 2>&1
mv "$wt/.github/workflows/ricknotes-drive.yml" "$work/wf.bak"
run bash "$lock" run echo hi
assert_has "missing workflow refused" "1 error: this branch has no .github/workflows/ricknotes-drive.yml" "$st $out"
mv "$work/wf.bak" "$wt/.github/workflows/ricknotes-drive.yml"
echo "change" >"$wt/README.md"
git -C "$wt" add README.md && git -C "$wt" commit -m "unpushed" >/dev/null
run bash "$lock" run echo hi
assert_has "unpushed HEAD refused" "1 error: HEAD" "$st $out"
git -C "$wt" push local feature >/dev/null

# --- 4. HEAD moved: starts a new session naming both commits ---
run_split env EVIDENCE="$ev_dir" bash "$lock" run echo moved-ok
assert_eq "HEAD moved runs on new session" "0" "$st"
assert_has "HEAD moved says app data is gone" "app data is gone" "$errs"
assert_has "HEAD moved mentions HEAD moved" "HEAD moved" "$errs"
dispatch_count="$(python3 -c 'import json, sys; print(len(json.load(open(sys.argv[1]))["runs"]))' "$FAKE_GH_STATE")"
assert_eq "HEAD moved created second dispatch" "2" "$dispatch_count"
first_status="$(python3 -c 'import json, sys; d=json.load(open(sys.argv[1]))["runs"]; print(d["100"]["status"], d["100"].get("drives_over"))' "$FAKE_GH_STATE")"
assert_eq "HEAD moved stopped first run" "completed True" "$first_status"

# --- 5. Hostile result tar writes nothing; tracked file skipped and rest kept ---
hostile_tar="$work/hostile.tar.gz"
for kind in dotdot abs symlink githook tracked; do
  python3 - "$kind" "$hostile_tar" "$wt" "$ev_dir" <<'PY'
import io, sys, tarfile
kind, out_path, wt, ev = sys.argv[1:5]
with tarfile.open(out_path, "w:gz") as tar:
    ok_bytes = b"should-not-write"
    ok_info = tarfile.TarInfo(f"{ev.lstrip('/')}/bad-batch-{kind}.txt"); ok_info.size = len(ok_bytes)
    tar.addfile(ok_info, io.BytesIO(ok_bytes))
    data = b"pwn"
    if kind == "dotdot":
        info = tarfile.TarInfo("../evil.txt"); info.size = len(data); tar.addfile(info, io.BytesIO(data))
    elif kind == "abs":
        info = tarfile.TarInfo("/tmp/evil-abs.txt"); info.size = len(data); tar.addfile(info, io.BytesIO(data))
    elif kind == "symlink":
        info = tarfile.TarInfo(f"{ev.lstrip('/')}/evil-link"); info.type = tarfile.SYMTYPE; info.linkname = "/etc/passwd"; tar.addfile(info)
    elif kind == "githook":
        info = tarfile.TarInfo(f"{wt.lstrip('/')}/.git/hooks/x"); info.size = len(data); tar.addfile(info, io.BytesIO(data))
    elif kind == "tracked":
        info = tarfile.TarInfo(f"{wt.lstrip('/')}/README.md"); info.size = len(data); tar.addfile(info, io.BytesIO(data))
PY
  run_split env FAKE_GH_HOSTILE_TAR="$hostile_tar" EVIDENCE="$ev_dir" bash "$lock" run echo "out-$kind"
  if [[ $kind == tracked ]]; then
    assert_eq "tracked tar: exit 0" "0" "$st"
    assert_eq "tracked tar: tracked file untouched" "change" "$(cat "$wt/README.md")"
    assert_eq "tracked tar: other file came back" "should-not-write" "$(cat "$ev_dir/bad-batch-tracked.txt")"
    assert_has "tracked tar: names skipped file" "README.md" "$errs"
  else
    assert_eq "hostile tar ($kind): refused" "1" "$st"
    assert_eq "hostile tar ($kind): writes nothing" "0" "$([[ -e "$ev_dir/bad-batch-$kind.txt" ]] && echo 1 || echo 0)"
    assert_has "hostile tar ($kind): prints drive output" "out-$kind" "$out"
  fi
done

# --- 6. Job died -> exit 1 with URL ---
run env FAKE_GH_KILL_JOB=1 bash "$lock" run echo dead
assert_eq "killed job: exit 1" "1" "$st"
assert_has "killed job: prints run URL" "https://github.com/owner/repo/actions/runs/" "$out"

# --- 7. Stop (release) ends job; idle runner ends job ---
run env EVIDENCE="$ev_dir" bash "$lock" run echo alive
assert_eq "fresh session alive" "0" "$st"
run bash "$lock" release chat-one
assert_eq "release exits 0" "0" "$st"
last_status="$(python3 -c 'import json, sys; d=json.load(open(sys.argv[1]))["runs"]; k=str(max(map(int,d))); print(d[k]["status"], d[k].get("drives_over"))' "$FAKE_GH_STATE")"
assert_eq "release sent stop and ended job" "completed True" "$last_status"

idle_env="$work/idle.env"
DRIVE_REPO_URL="$FAKE_GH_BARE" DRIVE_RUN_ID=999 DRIVE_CHECKOUT="$FAKE_GH_CHECKOUT" \
  DRIVE_IDLE_TIMEOUT_S=0.2 DRIVE_POLL_S=0.05 GITHUB_ENV="$idle_env" python3 "$runner"
assert_has "idle runner sets DRIVES_OVER=1" "DRIVES_OVER=1" "$(cat "$idle_env")"

cd "$repo"
if ((failures > 0)); then
  printf '%d check(s) failed (%d s)\n' "$failures" "$SECONDS"
  exit 1
fi
echo "all checks passed (${SECONDS} s)"
