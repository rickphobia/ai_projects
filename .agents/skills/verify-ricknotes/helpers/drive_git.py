"""Git readiness checks and remote helpers for RickNotes drives on GitHub Actions."""

from __future__ import annotations

import os
import re
import subprocess
from pathlib import Path

from drive_github_api import WORKFLOW_FILE

GIT_TIMEOUT_S = 120


class DriveGitError(Exception):
    """Raised when local git state is not ready for a GitHub drive."""


def git_timeout() -> float:
    return float(os.environ.get("DRIVE_GIT_TIMEOUT", str(GIT_TIMEOUT_S)))


def worktree_root(helpers_dir: Path) -> Path:
    res = subprocess.run(
        ["git", "-C", str(helpers_dir), "rev-parse", "--show-toplevel"],
        capture_output=True,
        text=True,
        check=False,
    )
    if res.returncode != 0 or not res.stdout.strip():
        raise DriveGitError(f"helper folder {helpers_dir} is not inside a git worktree")
    return Path(os.path.realpath(res.stdout.strip()))


def parse_owner_repo(remote_url: str) -> tuple[str, str]:
    url = remote_url.strip().rstrip("/")
    match = re.search(r"[:/]([^/:]+)/([^/]+?)(?:\.git)?$", url)
    if not match:
        raise DriveGitError(f"cannot parse GitHub owner/repo from origin URL: {remote_url}")
    return match.group(1), match.group(2)


def repo_slug(wt: Path) -> str:
    res = subprocess.run(
        ["git", "-C", str(wt), "remote", "get-url", "origin"], capture_output=True, text=True, check=False
    )
    if res.returncode != 0 or not res.stdout.strip():
        raise DriveGitError("cannot read git remote 'origin'")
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
        raise DriveGitError("HEAD is detached. Check out a branch and push it to origin first.")
    branch = branch_res.stdout.strip()
    if not (wt / ".github/workflows" / WORKFLOW_FILE).is_file():
        raise DriveGitError(f"this branch has no .github/workflows/{WORKFLOW_FILE}; merge main in first.")
    dirty = subprocess.run(
        ["git", "-C", str(wt), "status", "--porcelain", "--untracked-files=all", "--", "projects/ricknotes/"],
        capture_output=True,
        text=True,
        check=False,
    )
    if dirty.returncode != 0 or dirty.stdout.strip():
        raise DriveGitError("uncommitted or untracked changes under projects/ricknotes/; commit and push them first.")
    head = subprocess.run(
        ["git", "-C", str(wt), "rev-parse", "HEAD"], capture_output=True, text=True, check=True
    ).stdout.strip()
    timeout_s = git_timeout()
    try:
        remote = subprocess.run(
            ["git", "-C", str(wt), "ls-remote", "origin", f"refs/heads/{branch}"],
            capture_output=True,
            text=True,
            timeout=timeout_s,
            check=False,
        )
    except subprocess.TimeoutExpired as exc:
        raise DriveGitError(f"git ls-remote origin timed out after {timeout_s} s") from exc
    remote_sha = remote.stdout.split()[0] if remote.returncode == 0 and remote.stdout.strip() else ""
    if remote_sha != head:
        raise DriveGitError(
            f"HEAD ({head[:7]}) is not the pushed head of {branch} on origin ({remote_sha[:7] or 'missing'}). "
            f"Push it first: git push -u origin {branch}"
        )
    return branch, head
