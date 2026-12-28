#!/usr/bin/env python3
"""Runner side of RickNotes drives on GitHub Actions.

Polls refs/ricknotes-drive/<run id> for the next turn, unpacks sent files to their home paths,
links the caller's worktree root to the checkout, runs the command with secrets stripped, and
writes exit code, combined output, changed files, and final tablet captures to an output folder.
"""

from __future__ import annotations

import contextlib
import io
import json
import os
import shutil
import signal
import subprocess
import sys
import tarfile
import tempfile
import time
import traceback
from pathlib import Path
from typing import Any

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

from drive_turn_files import (  # noqa: E402
    build_scan_roots,
    collect_results_tar,
    ensure_dir,
    link_worktree,
    map_home_to_runner,
    place_files,
    restore_overwritten_tracked,
    snapshot_roots,
    tracked_state_path,
)

STRIP_ENV_PREFIXES = ("GITHUB_", "ACTIONS_", "RUNNER_", "GH_")
INTERNAL_ENV_KEYS = (
    "DRIVE_REPO_URL",
    "DRIVE_RUN_ID",
    "DRIVE_CHECKOUT",
    "DRIVE_LAST_TURN",
    "DRIVE_LAST_SHA",
    "DRIVE_IDLE_TIMEOUT_S",
    "DRIVE_TURN_TIMEOUT_S",
    "DRIVE_POLL_S",
    "DRIVE_OUT_ROOT",
)
CAPTURE_TIMEOUT_S = 30
GIT_TIMEOUT_S = 120
DRIVE_DUMP_FILE = "/sdcard/ricknotes-drive.xml"


def write_kv(env_path: str | None, key: str, value: str) -> None:
    if not env_path:
        return
    with open(env_path, "a", encoding="utf-8") as fh:
        fh.write(f"{key}={value}\n")


def capture_tablet(adb_path: str, out_dir: Path, drive_env: dict[str, str], notes: list[str]) -> None:
    def run_adb(args: list[str]) -> subprocess.CompletedProcess[bytes] | None:
        try:
            return subprocess.run(
                [adb_path, "-s", "emulator-5554", *args],
                env=drive_env,
                stdin=subprocess.DEVNULL,
                capture_output=True,
                timeout=CAPTURE_TIMEOUT_S,
                check=False,
            )
        except (subprocess.TimeoutExpired, OSError) as exc:
            notes.append(f"tablet capture {args[0]} failed: {exc}")
            return None

    shot = run_adb(["exec-out", "screencap", "-p"])
    if shot is not None and shot.returncode == 0 and shot.stdout:
        (out_dir / "screen.png").write_bytes(shot.stdout)
    elif shot is not None:
        notes.append(f"tablet capture screen.png failed (exit {shot.returncode})")

    xml = run_adb([
        "shell",
        (
            f"rm -f /sdcard/ui.xml {DRIVE_DUMP_FILE} && uiautomator dump {DRIVE_DUMP_FILE} >/dev/null 2>&1 "
            f"&& test -s {DRIVE_DUMP_FILE} && cat {DRIVE_DUMP_FILE}"
        ),
    ])
    if xml is not None and xml.returncode == 0 and xml.stdout.strip():
        (out_dir / "screen.xml").write_bytes(xml.stdout)
    elif xml is not None:
        notes.append(f"tablet capture screen.xml failed (exit {xml.returncode})")

    log_main = run_adb(["logcat", "-d", "-v", "time", "RickNotes:D", "*:S"])
    log_crash = run_adb(["logcat", "-d", "-b", "crash"])
    parts: list[bytes] = []
    if log_main is not None and log_main.returncode == 0:
        parts.append(log_main.stdout)
    if log_crash is not None and log_crash.returncode == 0 and log_crash.stdout.strip():
        parts.append(b"\n--- crash buffer ---\n" + log_crash.stdout)
    if parts:
        (out_dir / "logcat.txt").write_bytes(b"".join(parts))
    elif log_main is not None or log_crash is not None:
        notes.append("tablet capture logcat.txt failed")


def build_drive_env(sent_env: dict[str, Any]) -> dict[str, str]:
    env = {k: v for k, v in os.environ.items() if not k.startswith(STRIP_ENV_PREFIXES)}
    for key in INTERNAL_ENV_KEYS:
        env.pop(key, None)
    for k, v in sent_env.items():
        if not k.startswith(STRIP_ENV_PREFIXES):
            env[k] = str(v)
    env["ANDROID_SERIAL"] = "emulator-5554"
    android_home = os.environ.get("ANDROID_HOME") or str(Path.home() / "Android/Sdk")
    env["ANDROID_HOME"] = android_home
    platform_tools = f"{android_home}/platform-tools"
    path_parts = [p for p in env.get("PATH", "").split(os.pathsep) if p]
    if platform_tools not in path_parts:
        env["PATH"] = os.pathsep.join([platform_tools, *path_parts])
    return env


def fetch_next_request(
    repo_url: str,
    ref: str,
    checkout: Path,
    last_turn: int,
    last_sha: str,
    idle_timeout_s: float,
    poll_s: float,
) -> tuple[dict[str, Any], bytes, str] | None:
    deadline = time.monotonic() + idle_timeout_s
    git_timeout_s = float(os.environ.get("DRIVE_GIT_TIMEOUT", str(GIT_TIMEOUT_S)))
    git_env = {**os.environ, "GIT_TERMINAL_PROMPT": "0"}
    seen_sha = last_sha
    while time.monotonic() < deadline:
        listed = None
        try:
            listed = subprocess.run(
                ["git", "-C", str(checkout), "ls-remote", repo_url, ref],
                env=git_env,
                capture_output=True,
                text=True,
                timeout=git_timeout_s,
                check=False,
            )
        except subprocess.TimeoutExpired:
            print(f"warning: git ls-remote timed out after {git_timeout_s} s", file=sys.stderr)
        remote_sha = listed.stdout.split()[0] if listed is not None and listed.returncode == 0 and listed.stdout.strip() else ""
        if remote_sha and remote_sha != seen_sha:
            fetched = None
            try:
                fetched = subprocess.run(
                    ["git", "-C", str(checkout), "fetch", "--no-tags", "--depth=1", repo_url, ref],
                    env=git_env,
                    capture_output=True,
                    timeout=git_timeout_s,
                    check=False,
                )
            except subprocess.TimeoutExpired:
                print(f"warning: git fetch timed out after {git_timeout_s} s", file=sys.stderr)
            if fetched is not None and fetched.returncode == 0:
                seen_sha = remote_sha
                shown = subprocess.run(
                    ["git", "-C", str(checkout), "show", "FETCH_HEAD:request.tar.gz"],
                    env=git_env,
                    capture_output=True,
                    check=False,
                )
                if shown.returncode == 0 and shown.stdout:
                    try:
                        with tarfile.open(fileobj=io.BytesIO(shown.stdout), mode="r:gz") as tar:
                            meta_stream = tar.extractfile(tar.getmember("request.json"))
                            if meta_stream is not None:
                                req = json.loads(meta_stream.read().decode("utf-8"))
                                if int(req.get("turn", 0)) > last_turn:
                                    return req, shown.stdout, remote_sha
                    except (tarfile.TarError, KeyError, json.JSONDecodeError, ValueError) as exc:
                        print(f"warning: unreadable turn request: {exc}", file=sys.stderr)
        remaining = deadline - time.monotonic()
        if remaining <= 0:
            break
        time.sleep(min(poll_s, remaining))
    return None


def execute_turn(
    req: dict[str, Any], payload: bytes, remote_sha: str, checkout: Path, turn_timeout_s: float
) -> None:
    turn = int(req["turn"])
    worktree = Path(os.path.normpath(str(req["worktree"])))
    home_cwd = Path(os.path.normpath(str(req["cwd"])))
    sent_env: dict[str, Any] = dict(req.get("env") or {})
    out_root = Path(os.environ.get("DRIVE_OUT_ROOT") or os.environ.get("RUNNER_TEMP") or tempfile.gettempdir())
    out_dir = out_root / f"ricknotes-drive-turn-{turn}"
    if out_dir.exists():
        shutil.rmtree(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    out_log = out_dir / "output.txt"

    drive_env = build_drive_env(sent_env)
    exit_code = 1
    sent_hashes: dict[str, str] = {}
    scan_roots: list[tuple[Path, Path]] = []
    before: dict[str, tuple[int, int, int, int]] = {}
    state_file = tracked_state_path(out_root)
    try:
        link_worktree(worktree, checkout)
        restore_overwritten_tracked(checkout, state_file)
        with tarfile.open(fileobj=io.BytesIO(payload), mode="r:gz") as tar:
            sent_hashes = place_files(tar, list(req.get("files") or []), worktree, checkout, state_file)
        run_cwd = map_home_to_runner(home_cwd, worktree, checkout)
        ensure_dir(run_cwd)
        req_roots = req.get("result_roots")
        scan_roots = build_scan_roots(req_roots, home_cwd, worktree, checkout, sent_env, sent_hashes)
        before = snapshot_roots(scan_roots)
        cmd = [str(part) for part in req["cmd"]]
        with out_log.open("wb") as log_fh:
            proc = subprocess.Popen(
                cmd,
                cwd=str(run_cwd),
                env=drive_env,
                stdin=subprocess.DEVNULL,
                stdout=log_fh,
                stderr=subprocess.STDOUT,
                start_new_session=True,
            )
            try:
                exit_code = proc.wait(timeout=turn_timeout_s)
            except subprocess.TimeoutExpired:
                exit_code = 124
                with contextlib.suppress(ProcessLookupError):
                    os.killpg(proc.pid, signal.SIGKILL)
                proc.wait()
    except OSError as exc:
        out_log.write_text(f"drive error: {exc}\n", encoding="utf-8")
        exit_code = 127
    except Exception:  # noqa: BLE001 - any fault here must reach the chat as the drive's output
        out_log.write_text(f"runner error:\n{traceback.format_exc()}", encoding="utf-8")
        exit_code = 1

    notes: list[str] = []
    adb_path = shutil.which("adb", path=drive_env["PATH"]) or "adb"
    capture_tablet(adb_path, out_dir, drive_env, notes)
    if notes:
        with out_log.open("a", encoding="utf-8") as log_fh:
            for note in notes:
                log_fh.write(f"\n[{note}]\n")

    file_count = collect_results_tar(out_dir / "files.tar.gz", scan_roots, before, sent_hashes)
    (out_dir / "exit-code.txt").write_text(f"{exit_code}\n", encoding="utf-8")
    (out_dir / "meta.json").write_text(
        json.dumps({"turn": turn, "exit_code": exit_code, "file_count": file_count}),
        encoding="utf-8",
    )
    write_kv(os.environ.get("GITHUB_ENV"), "DRIVE_LAST_TURN", str(turn))
    write_kv(os.environ.get("GITHUB_ENV"), "DRIVE_LAST_SHA", remote_sha)
    write_kv(os.environ.get("GITHUB_OUTPUT"), "artifact_name", f"turn-{turn}")
    write_kv(os.environ.get("GITHUB_OUTPUT"), "out_dir", str(out_dir))


def main() -> int:
    run_id = os.environ.get("DRIVE_RUN_ID") or os.environ["GITHUB_RUN_ID"]
    repo_url = os.environ.get("DRIVE_REPO_URL") or (
        f"{os.environ.get('GITHUB_SERVER_URL', 'https://github.com').rstrip('/')}/{os.environ['GITHUB_REPOSITORY']}.git"
    )
    checkout = Path(os.environ.get("DRIVE_CHECKOUT") or os.environ.get("GITHUB_WORKSPACE") or os.getcwd())
    last_turn = int(os.environ.get("DRIVE_LAST_TURN", "0"))
    last_sha = os.environ.get("DRIVE_LAST_SHA", "")
    idle_timeout_s = float(os.environ.get("DRIVE_IDLE_TIMEOUT_S", "900"))
    turn_timeout_s = float(os.environ.get("DRIVE_TURN_TIMEOUT_S", "1200"))
    poll_s = float(os.environ.get("DRIVE_POLL_S", "5"))

    found = fetch_next_request(
        repo_url, f"refs/ricknotes-drive/{run_id}", checkout, last_turn, last_sha, idle_timeout_s, poll_s
    )
    if found is None or found[0].get("kind") == "stop":
        if found is not None:
            write_kv(os.environ.get("GITHUB_ENV"), "DRIVE_LAST_SHA", found[2])
        write_kv(os.environ.get("GITHUB_ENV"), "DRIVES_OVER", "1")
        return 0
    execute_turn(found[0], found[1], found[2], checkout, turn_timeout_s)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
