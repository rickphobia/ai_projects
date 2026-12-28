"""Safely reads returned GitHub turn artifacts, saves captures, and unpacks result files."""

from __future__ import annotations

import io
import os
import subprocess
import tarfile
import zipfile
from pathlib import Path, PurePosixPath

from drive_pack import (
    PackError,
    capture_base_dir,
    check_no_symlink_components,
    check_result_roots_no_links,
    is_inside,
)

CAPTURE_FILES = ("screen.png", "screen.xml", "logcat.txt")
GIT_TIMEOUT_S = 30


def _nearest_existing_dir(folder: Path) -> Path:
    cur = folder
    while not cur.is_dir() and cur != cur.parent:
        cur = cur.parent
    return cur


def _repo_for_dir(
    folder: Path, repo_cache: dict[Path, tuple[str, Path | str | None]]
) -> tuple[str, Path | str | None]:
    probe = _nearest_existing_dir(folder)
    if probe in repo_cache:
        return repo_cache[probe]
    try:
        res = subprocess.run(
            ["git", "-C", str(probe), "rev-parse", "--show-toplevel"],
            capture_output=True,
            text=True,
            timeout=GIT_TIMEOUT_S,
            check=False,
        )
    except (OSError, subprocess.TimeoutExpired) as exc:
        entry: tuple[str, Path | str | None] = ("error", str(exc))
        repo_cache[probe] = entry
        return entry
    if res.returncode == 0 and res.stdout.strip():
        entry = ("repo", Path(os.path.realpath(res.stdout.strip())))
    elif "not a git repository" in res.stderr.lower():
        entry = ("none", None)
    else:
        msg = res.stderr.strip() or res.stdout.strip() or f"exit {res.returncode}"
        entry = ("error", msg)
    repo_cache[probe] = entry
    return entry


def _tracked_in_repo(
    toplevel: Path, tracked_cache: dict[Path, tuple[str, set[Path] | str]]
) -> tuple[str, set[Path] | str]:
    if toplevel in tracked_cache:
        return tracked_cache[toplevel]
    try:
        res = subprocess.run(
            ["git", "-C", str(toplevel), "ls-files", "-z"],
            capture_output=True,
            timeout=GIT_TIMEOUT_S,
            check=False,
        )
    except (OSError, subprocess.TimeoutExpired) as exc:
        entry: tuple[str, set[Path] | str] = ("error", str(exc))
        tracked_cache[toplevel] = entry
        return entry
    if res.returncode != 0:
        err = res.stderr.decode("utf-8", errors="replace").strip() or f"exit {res.returncode}"
        entry = ("error", err)
        tracked_cache[toplevel] = entry
        return entry
    paths = {
        Path(os.path.normpath(str(toplevel / part)))
        for part in res.stdout.decode("utf-8", errors="surrogateescape").split("\0")
        if part
    }
    entry = ("ok", paths)
    tracked_cache[toplevel] = entry
    return entry


def git_tracked_paths(worktree: Path) -> set[Path]:
    status, data = _tracked_in_repo(Path(os.path.realpath(str(worktree))), {})
    if status != "ok" or not isinstance(data, set):
        return set()
    return data


def unpack_results_tar(data: bytes, roots: list[Path], worktree: Path | None = None) -> tuple[int, list[tuple[Path, str]]]:
    """Validate and write returned files. Skips tracked or uncheckable files; rejects hostile entries atomically."""
    del worktree
    check_result_roots_no_links(roots)
    repo_cache: dict[Path, tuple[str, Path | str | None]] = {}
    tracked_cache: dict[Path, tuple[str, set[Path] | str]] = {}
    validated: list[tuple[Path, bytes, int]] = []
    skipped: list[tuple[Path, str]] = []
    with tarfile.open(fileobj=io.BytesIO(data), mode="r:gz") as tar:
        for member in tar.getmembers():
            if not member.isfile():
                raise PackError(f"refusing non-regular entry in result tar: {member.name}")
            name = member.name
            if not name or "\0" in name or name.startswith("/"):
                raise PackError(f"refusing unsafe path in result tar: {name!r}")
            pure = PurePosixPath(name)
            if any(part in ("..", ".git") for part in pure.parts):
                raise PackError(f"refusing unsafe path component in result tar: {name}")
            dest = Path(os.path.normpath(str(Path("/") / pure)))
            matched_root = next((r for r in roots if is_inside(dest, r) and dest != r), None)
            if matched_root is None:
                raise PackError(f"refusing result file outside allowed roots: {dest}")
            check_no_symlink_components(dest, matched_root)
            kind, repo_val = _repo_for_dir(dest.parent, repo_cache)
            if kind == "error":
                skipped.append((dest, f"git check failed: {repo_val}"))
                continue
            if kind == "repo" and isinstance(repo_val, Path):
                t_status, t_val = _tracked_in_repo(repo_val, tracked_cache)
                if t_status == "error":
                    skipped.append((dest, f"git ls-files failed: {t_val}"))
                    continue
                probe = _nearest_existing_dir(dest.parent)
                dest_real = Path(os.path.realpath(str(probe))) / dest.relative_to(probe)
                if isinstance(t_val, set) and dest_real in t_val:
                    skipped.append((dest, "git-tracked file"))
                    continue
            stream = tar.extractfile(member)
            if stream is None:
                raise PackError(f"cannot read result tar entry: {name}")
            validated.append((dest, stream.read(), member.mode & 0o777))
    for dest, payload, mode in validated:
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_bytes(payload)
        os.chmod(dest, mode or 0o644)
    return len(validated), skipped


def save_turn_outputs_and_captures(
    zip_bytes: bytes,
    name: str,
    run_id: int,
    turn: int,
    environ: dict[str, str],
    result_roots: list[Path] | None = None,
) -> tuple[int, bytes, Path, bytes | None]:
    """Read exit code and drive output, save tablet captures, and return optional files.tar.gz bytes."""
    with zipfile.ZipFile(io.BytesIO(zip_bytes)) as zf:
        names = set(zf.namelist())
        if "exit-code.txt" not in names:
            raise PackError("turn artifact is missing exit-code.txt")
        exit_code = int(zf.read("exit-code.txt").decode("utf-8").strip())
        output = zf.read("output.txt") if "output.txt" in names else b""
        base = capture_base_dir(name, environ)
        capture_dir = base / f"github-{run_id}-turn-{turn}"
        if os.path.islink(base):
            raise PackError(f"refusing symlink capture folder: {base}")
        if os.path.islink(capture_dir):
            raise PackError(f"refusing symlink capture folder: {capture_dir}")
        for root in result_roots or []:
            if capture_dir != root and is_inside(capture_dir, root):
                check_no_symlink_components(capture_dir, root)
        if capture_dir.exists():
            for fname in CAPTURE_FILES:
                if os.path.islink(capture_dir / fname):
                    raise PackError(f"refusing symlink in capture folder: {capture_dir / fname}")
            for fname in CAPTURE_FILES:
                (capture_dir / fname).unlink(missing_ok=True)
        found_captures = [c for c in CAPTURE_FILES if c in names]
        if found_captures:
            capture_dir.mkdir(parents=True, exist_ok=True)
            for fname in found_captures:
                (capture_dir / fname).write_bytes(zf.read(fname))
        files_tar = zf.read("files.tar.gz") if "files.tar.gz" in names else None
    return exit_code, output, capture_dir, files_tar
