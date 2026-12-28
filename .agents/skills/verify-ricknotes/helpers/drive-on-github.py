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
import sys
import tempfile
from pathlib import Path
from typing import Any

HELPERS_DIR = Path(__file__).resolve().parent
if str(HELPERS_DIR) not in sys.path:
    sys.path.insert(0, str(HELPERS_DIR))

from drive_git import DriveGitError, check_git_ready, repo_slug, worktree_root  # noqa: E402
from drive_github_api import (  # noqa: E402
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


def stop_session_best_effort(slug: str, state: dict[str, Any]) -> None:
    try:
        turn = int(state.get("last_turn", 0)) + 1
        push_request_ref(slug, int(state["run_id"]), turn, pack_stop_request(turn))
    except (DriveError, DriveApiError, PackError) as exc:
        print(f"warning: could not send stop to run {state.get('run_id')}: {exc}", file=sys.stderr)


def verify_run_commit(
    name: str,
    slug: str,
    state: dict[str, Any],
    head: str,
    info: dict[str, Any] | None = None,
    *,
    wait_for_appear: bool = False,
) -> None:
    run_id = int(state["run_id"])
    if info is None:
        info = run_status_or_none(slug, run_id, wait_for_appear=wait_for_appear)
    if info is None:
        raise DriveError(f"could not read run {run_id} to verify its commit against HEAD {head[:7]}")
    run_sha = str(info.get("head_sha") or "")
    if run_sha != head:
        stop_session_best_effort(slug, state)
        remove_state(name)
        shown = run_sha[:7] if run_sha else "missing"
        raise DriveError(
            f"GitHub tablet run {run_id} is on commit {shown} ({run_sha or 'missing'}), "
            f"not HEAD {head[:7]} ({head}); stopped it."
        )


def ensure_session(name: str, slug: str, branch: str, head: str, wait_s: float) -> dict[str, Any]:
    state = load_state(name)
    if state is not None:
        old_commit = str(state.get("commit", ""))
        info = run_status_or_none(slug, int(state["run_id"]))
        ended = info is None or info.get("status") == "completed"
        if not ended and old_commit == head:
            verify_run_commit(name, slug, state, head, info=info)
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
    verify_run_commit(name, slug, state, head, wait_for_appear=True)
    if wait_for_ready(slug, state, wait_s):
        return state
    raise DriveError(f"still starting (run {state['run_id']}: {state.get('run_url')}); ask again to keep waiting.")


def cmd_acquire(name: str, wait_s: float) -> int:
    wt = worktree_root(HELPERS_DIR)
    branch, head = check_git_ready(wt)
    state = ensure_session(name, repo_slug(wt), branch, head, wait_s)
    print(f"github tablet ready: run {state['run_id']} ({state.get('run_url')})")
    return 0


def cmd_run(name: str, cmd: list[str]) -> int:
    if not cmd:
        raise DriveError("run requires a command")
    wt = worktree_root(HELPERS_DIR)
    cwd = Path(os.path.realpath(os.getcwd()))
    environ = dict(os.environ)
    prepared = prepare_run_request(cmd, cwd, wt, environ, name=name)
    branch, head = check_git_ready(wt)
    slug = repo_slug(wt)
    state = ensure_session(name, slug, branch, head, RUN_WAIT_S)
    run_id = int(state["run_id"])
    turn = int(state.get("last_turn", 0)) + 1
    payload = build_run_request(turn, prepared)
    # Persist turn number before push so a killed run never reuses a turn and reads stale output.
    state["last_turn"] = turn
    save_state(name, state)
    push_request_ref(slug, run_id, turn, payload)
    zip_bytes = wait_for_turn_artifact(slug, state, turn)
    exit_code, output, capture_dir, files_tar = save_turn_outputs_and_captures(
        zip_bytes, name, run_id, turn, environ, result_roots=prepared.result_roots
    )
    sys.stdout.buffer.write(output)
    sys.stdout.buffer.flush()
    label = f"github-{run_id}-turn-{turn}"
    try:
        count, skipped = unpack_results_tar(files_tar, prepared.result_roots, wt) if files_tar is not None else (0, [])
    except PackError as exc:
        print(f"error: {exc}", file=sys.stderr)
        print(f"{label}: 0 file(s) came back (refused); captures in {capture_dir}", file=sys.stderr)
        return exit_code if exit_code != 0 else 1
    for path, reason in skipped:
        if reason == "git-tracked file":
            print(f"warning: skipping git-tracked file: {path}", file=sys.stderr)
        else:
            print(f"warning: skipping {path} ({reason})", file=sys.stderr)
    print(f"{label}: {count} file(s) came back; captures in {capture_dir}", file=sys.stderr)
    return exit_code


def cmd_release(name: str) -> int:
    state = load_state(name)
    if state is None:
        return 0
    try:
        wt = worktree_root(HELPERS_DIR)
        stop_session_best_effort(repo_slug(wt), state)
    except (DriveError, DriveGitError) as exc:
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
    except (DriveError, DriveGitError, DriveApiError, PackError) as exc:
        print(f"error: {exc}", file=sys.stderr)
        raise SystemExit(1)
