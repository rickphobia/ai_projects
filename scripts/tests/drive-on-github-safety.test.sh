#!/usr/bin/env bash
# Round-4 safety tests for RickNotes drives on GitHub Actions:
# tracked files of any repo, stale screen dump, stale captures, and symlink refusals.
# Run: scripts/tests/drive-on-github-safety.test.sh
set -euo pipefail

repo="$(CDPATH='' cd -- "$(dirname "$0")/../.." && pwd)"
runner="$repo/.github/scripts/ricknotes-drive-turn.py"
fake_gh_py="$repo/scripts/tests/drive_on_github_fake_gh.py"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

export HOME="$work/home" AFTER_MERGE_STATE="$work/state" EMU_LOCK_STATE="$work/turns"
export TMPDIR="$work/tmp" PATH="$work/bin:$PATH" DRIVE_POLL=0.05 EMU_LOCK_POLL=0.05
export ANDROID_HOME="$work/sdk" EMULATOR_LOCK_NAME="chat-r4s" RICKNOTES_TABLET=github
export FAKE_GH_STATE="$work/gh/db.json" FAKE_GH_BARE="$work/origin.git"
export FAKE_GH_ARTIFACTS="$work/gh/artifacts" FAKE_GH_RUNNER="$runner"
export FAKE_GH_RUNNER_TEMP="$work/runner-temp" FAKE_ADB_SDCARD="$work/sdcard"
mkdir -p "$work/bin" "$HOME" "$TMPDIR" "$work/gh" "$work/sdk/platform-tools" "$FAKE_ADB_SDCARD"

real_git="$(command -v git)"
printf '#!/usr/bin/env bash\nexec python3 -S "%s" "$@"\n' "$fake_gh_py" >"$work/bin/gh"
cat >"$work/bin/adb" <<STUB
#!/usr/bin/env bash
sd="$FAKE_ADB_SDCARD"
if [[ \$* == *"exec-out screencap -p"* ]]; then printf '\x89PNG\r\n\x1a\nfake-png'; exit 0; fi
if [[ \$* == *"logcat -d -v time"* ]]; then echo 'D/RickNotes: r4 tablet'; exit 0; fi
if [[ \$* == *"logcat -d -b crash"* ]]; then echo ''; exit 0; fi
if [[ \$1 == -s && \$3 == shell ]]; then
  script="\${4//\/sdcard/\$sd}"
  export dump_fail="$work/adb-dump-fail-exit0"
  uiautomator() {
    if [[ \$1 == dump && -n \${2:-} ]]; then
      if [[ -f \$dump_fail ]]; then return 0; fi
      printf '<hierarchy><node text="FRESH"/></hierarchy>\n' >"\$2"
      return 0
    fi
    return 1
  }
  export -f uiautomator
  bash -c "\$script"
  exit \$?
fi
exit 0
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
exists_bit() { if [[ -e $1 ]]; then echo 1; else echo 0; fi; }
run_split() { st=0; err="$work/last.err"; out="$("$@" 2>"$err")" || st=$?; errs="$(cat "$err")"; }

cd "$wt"

# --- Item 1: Tracked files of ANY repo are protected; git error skips ---
item1_out="$(python3 - "$helpers" "$work/item1" <<'PY'
import io, os, subprocess, sys, tarfile
from pathlib import Path
sys.path.insert(0, sys.argv[1])
from drive_unpack import unpack_results_tar

base = Path(sys.argv[2])
wt, other, plain = base / "wt", base / "other", base / "plain"
for d in (wt, other, plain):
    d.mkdir(parents=True)
for r in (wt, other):
    subprocess.run(["git", "-C", str(r), "init", "-q", "-b", "main"], check=True)
    subprocess.run(["git", "-C", str(r), "config", "user.email", "t@e"], check=True)
    subprocess.run(["git", "-C", str(r), "config", "user.name", "T"], check=True)
    (r / "tracked.txt").write_text("orig\n")
    subprocess.run(["git", "-C", str(r), "add", "tracked.txt"], check=True)
    subprocess.run(["git", "-C", str(r), "commit", "-q", "-m", "init"], check=True)

buf = io.BytesIO()
with tarfile.open(fileobj=buf, mode="w:gz") as tar:
    for p, content in (
        (other / "tracked.txt", b"clobber"), (other / "newdir/untracked.txt", b"keep"),
        (other / "newdir/second.txt", b"keep2"), (plain / "ok.txt", b"plain-ok"),
    ):
        info = tarfile.TarInfo(str(p).lstrip("/")); info.size = len(content)
        tar.addfile(info, io.BytesIO(content))

count, skipped = unpack_results_tar(buf.getvalue(), [other, plain], wt)
print(f"count={count} tracked={(other / 'tracked.txt').read_text().strip()} skipped_len={len(skipped)}")

fakebin = base / "fakebin"
fakebin.mkdir()
(fakebin / "git").write_text("#!/usr/bin/env bash\necho 'fatal: detected dubious ownership' >&2\nexit 128\n")
(fakebin / "git").chmod(0o755)
old_path = os.environ["PATH"]
os.environ["PATH"] = f"{fakebin}:{old_path}"
try:
    buf2 = io.BytesIO()
    with tarfile.open(fileobj=buf2, mode="w:gz") as tar:
        data = b"should-skip"
        info = tarfile.TarInfo(str(plain / "blocked.txt").lstrip("/"))
        info.size = len(data)
        tar.addfile(info, io.BytesIO(data))
    c2, sk2 = unpack_results_tar(buf2.getvalue(), [plain], wt)
    print(f"err_count={c2} err_exists={(plain / 'blocked.txt').exists()} err_skipped={sk2}")
finally:
    os.environ["PATH"] = old_path
PY
)"
assert_has "item1: other repo tracked file protected" "tracked=orig" "$item1_out"
assert_has "item1: untracked in other repo and plain kept" "count=3" "$item1_out"
assert_has "item1: git error skips file" "err_count=0 err_exists=False" "$item1_out"

# --- Item 1b: rev-parse --show-toplevel is cached per nearest existing folder ---
cache_out="$(python3 - "$helpers" "$work/item1-cache" <<'PY'
import io, os, sys, tarfile
from pathlib import Path
sys.path.insert(0, sys.argv[1])
from drive_unpack import unpack_results_tar

base = Path(sys.argv[2])
target = base / "dir"
target.mkdir(parents=True)
log = base / "git.log"
fakebin = base / "fakebin"
fakebin.mkdir()
git_stub = fakebin / "git"
git_stub.write_text(f"#!/usr/bin/env bash\necho \"$*\" >> {log}\necho 'fatal: not a git repository' >&2\nexit 128\n")
git_stub.chmod(0o755)
old_path = os.environ["PATH"]
os.environ["PATH"] = f"{fakebin}:{old_path}"
try:
    buf = io.BytesIO()
    with tarfile.open(fileobj=buf, mode="w:gz") as tar:
        for name in ("a/1.txt", "a/2.txt", "b/3.txt"):
            info = tarfile.TarInfo(str(target / name).lstrip("/")); info.size = 1
            tar.addfile(info, io.BytesIO(b"x"))
    unpack_results_tar(buf.getvalue(), [target], base)
finally:
    os.environ["PATH"] = old_path
rev_calls = sum("rev-parse" in line for line in (log.read_text().splitlines() if log.exists() else []))
print(f"rev_calls={rev_calls}")
PY
)"
assert_eq "item1b: rev-parse cached per nearest existing folder" "rev_calls=1" "$cache_out"

# --- Item 2: Old /sdcard/ui.xml removed; own file name; dump exit 0 without file fails ---
printf '<hierarchy><node text="STALE-UI"/></hierarchy>\n' >"$FAKE_ADB_SDCARD/ui.xml"
printf '<hierarchy><node text="STALE-DRIVE"/></hierarchy>\n' >"$FAKE_ADB_SDCARD/ricknotes-drive.xml"
touch "$work/adb-dump-fail-exit0"
cap_out="$(python3 - "$repo/.github/scripts" "$work/cap-fail" <<'PY'
import importlib.util, os, sys
from pathlib import Path
spec = importlib.util.spec_from_file_location("rturn", Path(sys.argv[1]) / "ricknotes-drive-turn.py")
mod = importlib.util.module_from_spec(spec)
spec.loader.exec_module(mod)
out_dir = Path(sys.argv[2])
out_dir.mkdir(parents=True, exist_ok=True)
notes = []
mod.capture_tablet("adb", out_dir, dict(os.environ), notes)
print(f"xml_exists={(out_dir / 'screen.xml').exists()} notes={notes}")
PY
)"
rm -f "$work/adb-dump-fail-exit0"
assert_eq "item2: stale ui.xml removed" "0" "$(exists_bit "$FAKE_ADB_SDCARD/ui.xml")"
assert_eq "item2: stale ricknotes-drive.xml removed" "0" "$(exists_bit "$FAKE_ADB_SDCARD/ricknotes-drive.xml")"
assert_has "item2: failed dump exit 0 leaves no screen.xml" "xml_exists=False" "$cap_out"
assert_has "item2: failed dump adds note" "screen.xml failed" "$cap_out"

# --- Item 3: Capture folder carries run id and is emptied of old three captures ---
run_split env EVIDENCE="$ev_dir" bash "$lock" run echo "cap-check"
assert_eq "item3: run ok" "0" "$st"
assert_has "item3: stderr uses github-100-turn-1" "github-100-turn-1:" "$errs"
assert_eq "item3: capture saved under github-100-turn-1" "1" "$(exists_bit "$ev_dir/github-100-turn-1/screen.png")"

item3_stale="$(python3 - "$helpers" "$ev_dir" <<'PY'
import io, sys, zipfile
from pathlib import Path
sys.path.insert(0, sys.argv[1])
from drive_unpack import save_turn_outputs_and_captures

ev = Path(sys.argv[2])
cap = ev / "github-555-turn-2"
cap.mkdir(parents=True, exist_ok=True)
for f in ("screen.png", "screen.xml", "logcat.txt"):
    (cap / f).write_text("OLD")
buf = io.BytesIO()
with zipfile.ZipFile(buf, "w") as zf:
    zf.writestr("exit-code.txt", "0\n")
    zf.writestr("screen.png", b"NEW-PNG")
save_turn_outputs_and_captures(buf.getvalue(), "x", 555, 2, {"EVIDENCE": str(ev)})
print(f"png={(cap / 'screen.png').read_text()} xml={(cap / 'screen.xml').exists()} log={(cap / 'logcat.txt').exists()}")
PY
)"
assert_eq "item3: stale captures cleared before writing new" "png=NEW-PNG xml=False log=False" "$item3_stale"

# --- Item 5: Symlinked result/capture folder refused; symlinked cwd resolved ---
real_ev="$work/real-ev" link_ev="$work/link-ev"
mkdir -p "$real_ev"; ln -s "$real_ev" "$link_ev"
run_split env EVIDENCE="$link_ev" bash "$lock" run echo "link-ev"
assert_eq "item5a: symlinked EVIDENCE refused" "1" "$st"
assert_has "item5a: symlinked EVIDENCE message" "symlink" "$errs"

sub_real="$work/res-real"
mkdir -p "$sub_real/target/ev"
ln -s "$sub_real/target" "$sub_real/sublink"
(
  cd "$sub_real"
  run_split env EVIDENCE="$sub_real/sublink/ev" bash "$lock" run echo "below-link"
  printf '%s\n%s\n' "$st" "$(cat "$err")" >"$work/item5b.out"
)
assert_eq "item5b: result folder below link in result folder refused" "1" "$(sed -n '1p' "$work/item5b.out")"
assert_has "item5b: message mentions symlink" "symlink" "$(cat "$work/item5b.out")"

item5_cap="$(python3 - "$helpers" "$work/item5-cap" <<'PY'
import io, sys, zipfile
from pathlib import Path
sys.path.insert(0, sys.argv[1])
from drive_pack import PackError
from drive_unpack import save_turn_outputs_and_captures

base = Path(sys.argv[2])
real_cap, ev = base / "real-cap", base / "ev"
real_cap.mkdir(parents=True)
ev.mkdir(parents=True)
(real_cap / "screen.png").write_text("KEEP")
(ev / "github-99-turn-1").symlink_to(real_cap)
buf = io.BytesIO()
with zipfile.ZipFile(buf, "w") as zf:
    zf.writestr("exit-code.txt", "0\n")
    zf.writestr("screen.png", b"OVERWRITE")
try:
    save_turn_outputs_and_captures(buf.getvalue(), "x", 99, 1, {"EVIDENCE": str(ev)})
    print("allowed")
except PackError as exc:
    print(f"refused:{exc} kept={(real_cap / 'screen.png').read_text()}")
PY
)"
assert_has "item5c: symlinked capture folder refused" "refused:" "$item5_cap"
assert_has "item5c: symlinked capture folder untouched" "kept=KEEP" "$item5_cap"

real_cwd="$work/real-cwd" link_cwd="$work/link-cwd"
mkdir -p "$real_cwd"; ln -s "$real_cwd" "$link_cwd"
printf '#!/usr/bin/env bash\npwd\necho "from-cwd" >"cwd-out.txt"\n' >"$real_cwd/cwd-drive.sh"
chmod +x "$real_cwd/cwd-drive.sh"
(
  cd "$link_cwd"
  run_split env EVIDENCE="$ev_dir" bash "$lock" run bash ./cwd-drive.sh
  printf '%s\n%s\n' "$st" "$out" >"$work/item5d.out"
)
assert_eq "item5d: symlinked cwd succeeds" "0" "$(sed -n '1p' "$work/item5d.out")"
assert_eq "item5d: cwd resolved to real path" "$real_cwd" "$(sed -n '2p' "$work/item5d.out")"
assert_eq "item5d: result returned to real cwd" "from-cwd" "$(cat "$real_cwd/cwd-out.txt")"

cd "$repo"
if ((failures > 0)); then
  printf '%d check(s) failed (%d s)\n' "$failures" "$SECONDS"
  exit 1
fi
echo "all round-4 safety checks passed (${SECONDS} s)"
