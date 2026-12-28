#!/usr/bin/env python3
"""Home side of RickNotes drives on GitHub Actions.

Usage:
  drive-on-github.py acquire NAME WAIT_S
  drive-on-github.py run NAME CMD ARG...
  drive-on-github.py release NAME
  drive-on-github.py who
"""

from __future__ import annotations

import json
import os
import re
import subprocess
import sys
import tempfile
from pathlib import Path
from typing import Any

HELPERS_DIR = Path(__file__).resolve().parent
if str(HELPERS_DIR) not in sys.path:
    sys.path.insert(0, str(HELPERS_DIR))

from drive_github_api import (  # noqa: E402
    WORKFLOW_FILE,
    DriveApiError,
    dispatch_run,
    push_request_ref,
    run_status_or_none,
    wait_for_ready,
    wait_for_turn_artifact,
)
from drive_pack import (  # noqa: E402
    PackError,
    build_run_request,
    pack_stop_request,
    prepare_run_request,
)
from drive_unpack import (  # noqa: E402
    save_turn_outputs_and_captures,
    unpack_results_tar,
)

RUN_WAIT_S = 1800


class DriveError(Exception):
    """Raised for actionable failures."""


def lock_dir() -> Path:
    if explicit := os.environ.get("EMU_LOCK_STATE"):
        return Path(explicit)
    state = os.environ.get("AFTER_MERGE_STATE") or str(Path.home() / ".local/state/ai-projects-after-merge")
    return Path(state) / "emulator-lock"


def github_state_dir() -> Path:
    return lock_dir() / "github"


def state_path(name: str) -> Path:
    return github_state_dir() / f"{name}.json"


def load_state(name: str) -> dict[str, Any] | None:
    path = state_path(name)
    if not path.is_file():
        return None
    return json.loads(path.read_text(encoding="utf-8"))


def save_state(name: str, data: dict[str, Any]) -> None:
    sdir = github_state_dir()
    sdir.mkdir(parents=True, exist_ok=True)
    fd, tmp_name = tempfile.mkstemp(prefix=f".{name}-", suffix=".tmp", dir=str(sdir))
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as fh:
            json.dump(data, fh)
        os.replace(tmp_name, state_path(name))
    except BaseException:
        if os.path.exists(tmp_name):
            os.unlink(tmp_name)
        raise


def remove_state(name: str) -> None:
    state_path(name).unlink(missing_ok=True)


def worktree_root() -> Path:
    res = subprocess.run(
        ["git", "-C", str(HELPERS_DIR), "rev-parse", "--show-toplevel"],
        capture_output=True,
        text=True,
        check=False,
    )
    if res.returncode != 0 or not res.stdout.strip():
        raise DriveError(f"helper folder {HELPERS_DIR} is not inside a git worktree")
    return Path(res.stdout.strip())


def parse_owner_repo(remote_url: str) -> tuple[str, str]:
    url = remote_url.strip().rstrip("/")
    match = re.search(r"[:/]([^/:]+)/([^/]+?)(?:\.git)?$", url)
    if not match:
        raise DriveError(f"cannot parse GitHub owner/repo from origin URL: {remote_url}")
    return match.group(1), match.group(2)


def repo_slug(wt: Path) -> str:
    res = subprocess.run(
        ["git", "-C", str(wt), "remote", "get-url", "origin"], capture_output=True, text=True, check=False
    )
    if res.returncode != 0 or not res.stdout.strip():
        raise DriveError("cannot read git remote 'origin'")
    owner, repo = parse_owner_repo(res.stdout)
    return f"{owner}/{repo}"


def check_git_ready(wt: Path) -> tuple[str, str]:
    branch_res = subprocess.run(
        ["git", "-C", str(wt), "symbolic-ref", "--short", "-q", "HEAD"],
        capture_output=True,
        text=True,
        check=False,
    )
    if branch_res.returncode != 0 or not branch_res.stdout.strip():
        raise DriveError("HEAD is detached. Check out a branch and push it to origin first.")
    branch = branch_res.stdout.strip()
    if not (wt / ".github/workflows" / WORKFLOW_FILE).is_file():
        raise DriveError(f"this branch has no .github/workflows/{WORKFLOW_FILE}; merge main in first.")
    dirty = subprocess.run(
        ["git", "-C", str(wt), "status", "--porcelain", "--untracked-files=all", "--", "projects/ricknotes/"],
        capture_output=True,
        text=True,
        check=False,
    )
    if dirty.returncode != 0 or dirty.stdout.strip():
        raise DriveError("uncommitted or untracked changes under projects/ricknotes/; commit and push them first.")
    head = subprocess.run(
        ["git", "-C", str(wt), "rev-parse", "HEAD"], capture_output=True, text=True, check=True
    ).stdout.strip()
    remote = subprocess.run(
        ["git", "-C", str(wt), "ls-remote", "origin", f"refs/heads/{branch}"],
        capture_output=True,
        text=True,
        check=False,
    )
    remote_sha = remote.stdout.split()[0] if remote.returncode == 0 and remote.stdout.strip() else ""
    if remote_sha != head:
        raise DriveError(
            f"HEAD ({head[:7]}) is not the pushed head of {branch} on origin ({remote_sha[:7] or 'missing'}). "
            f"Push it first: git push -u origin {branch}"
        )
    return branch, head


def stop_session_best_effort(slug: str, state: dict[str, Any]) -> None:
    try:
        turn = int(state.get("last_turn", 0)) + 1
        push_request_ref(slug, int(state["run_id"]), turn, pack_stop_request(turn))
    except (DriveError, DriveApiError, PackError) as exc:
        print(f"warning: could not send stop to run {state.get('run_id')}: {exc}", file=sys.stderr)


def ensure_session(name: str, slug: str, branch: str, head: str, wait_s: float) -> dict[str, Any]:
    state = load_state(name)
    if state is not None:
        old_commit = str(state.get("commit", ""))
        info = run_status_or_none(slug, int(state["run_id"]))
        ended = info is None or info.get("status") == "completed"
        if not ended and old_commit == head:
            if wait_for_ready(slug, state, wait_s):
                return state
            raise DriveError(f"still starting (run {state['run_id']}: {state.get('run_url')}); ask again to keep waiting.")
        if not ended and old_commit != head:
            stop_session_best_effort(slug, state)
            print(
                f"HEAD moved ({old_commit[:7]} -> {head[:7]}); starting a new GitHub tablet (app data is gone).",
                file=sys.stderr,
            )
        else:
            print("Previous GitHub tablet session ended; starting a new one (app data is gone).", file=sys.stderr)
    state = dispatch_run(name, slug, branch, head)
    save_state(name, state)
    if wait_for_ready(slug, state, wait_s):
        return state
    raise DriveError(f"still starting (run {state['run_id']}: {state.get('run_url')}); ask again to keep waiting.")


def cmd_acquire(name: str, wait_s: float) -> int:
    wt = worktree_root()
    branch, head = check_git_ready(wt)
    state = ensure_session(name, repo_slug(wt), branch, head, wait_s)
    print(f"github tablet ready: run {state['run_id']} ({state.get('run_url')})")
    return 0


def cmd_run(name: str, cmd: list[str]) -> int:
    if not cmd:
        raise DriveError("run requires a command")
    wt = worktree_root()
    cwd = Path(os.getcwd())
    environ = dict(os.environ)
    prepared = prepare_run_request(cmd, cwd, wt, environ)
    branch, head = check_git_ready(wt)
    slug = repo_slug(wt)
    state = ensure_session(name, slug, branch, head, RUN_WAIT_S)
    turn = int(state.get("last_turn", 0)) + 1
    payload = build_run_request(turn, prepared)
    # Persist turn number before push so a killed run never reuses a turn and reads stale output.
    state["last_turn"] = turn
    save_state(name, state)
    push_request_ref(slug, int(state["run_id"]), turn, payload)
    zip_bytes = wait_for_turn_artifact(slug, state, turn)
    exit_code, output, capture_dir, files_tar = save_turn_outputs_and_captures(zip_bytes, name, turn, environ)
    sys.stdout.buffer.write(output)
    sys.stdout.buffer.flush()
    try:
        count, skipped = unpack_results_tar(files_tar, prepared.result_roots, wt) if files_tar is not None else (0, [])
    except PackError as exc:
        print(f"error: {exc}", file=sys.stderr)
        print(f"github-turn-{turn}: 0 file(s) came back (refused); captures in {capture_dir}", file=sys.stderr)
        return exit_code if exit_code != 0 else 1
    for path in skipped:
        print(f"warning: skipping git-tracked file: {path}", file=sys.stderr)
    print(f"github-turn-{turn}: {count} file(s) came back; captures in {capture_dir}", file=sys.stderr)
    return exit_code


def cmd_release(name: str) -> int:
    state = load_state(name)
    if state is None:
        return 0
    try:
        wt = worktree_root()
        stop_session_best_effort(repo_slug(wt), state)
    except DriveError as exc:
        print(f"warning: could not send stop to run {state.get('run_id')}: {exc}", file=sys.stderr)
    remove_state(name)
    print(f"released github tablet for {name}")
    return 0


def cmd_who() -> int:
    sdir = github_state_dir()
    if not sdir.is_dir():
        return 0
    for path in sorted(sdir.glob("*.json")):
        try:
            data = json.loads(path.read_text(encoding="utf-8"))
        except (OSError, json.JSONDecodeError):
            continue
        print(
            f"github ({data.get('name', path.stem)}): run {data.get('run_id')}, "
            f"commit {str(data.get('commit', ''))[:7]}, turn {data.get('last_turn', 0)}"
        )
    return 0


def main(argv: list[str]) -> int:
    if len(argv) < 2:
        raise DriveError("usage: drive-on-github.py acquire NAME WAIT_S | run NAME CMD ARG... | release NAME | who")
    action = argv[1]
    if action == "acquire" and len(argv) == 4:
        return cmd_acquire(argv[2], float(argv[3]))
    if action == "run" and len(argv) >= 4:
        return cmd_run(argv[2], argv[3:])
    if action == "release" and len(argv) == 3:
        return cmd_release(argv[2])
    if action == "who" and len(argv) == 2:
        return cmd_who()
    raise DriveError("usage: drive-on-github.py acquire NAME WAIT_S | run NAME CMD ARG... | release NAME | who")


if __name__ == "__main__":
    try:
        raise SystemExit(main(sys.argv))
    except (DriveError, DriveApiError, PackError) as exc:
        print(f"error: {exc}", file=sys.stderr)
        raise SystemExit(1)
