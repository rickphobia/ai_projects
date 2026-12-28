"""Safely reads returned GitHub turn artifacts, saves captures, and unpacks result files."""

from __future__ import annotations

import io
import os
import subprocess
import tarfile
import zipfile
from pathlib import Path, PurePosixPath

from drive_pack import PackError, is_inside

CAPTURE_FILES = ("screen.png", "screen.xml", "logcat.txt")


def git_tracked_paths(worktree: Path) -> set[Path]:
    res = subprocess.run(
        ["git", "-C", str(worktree), "ls-files", "-z"],
        capture_output=True,
        check=False,
    )
    if res.returncode != 0:
        return set()
    wt_norm = Path(os.path.normpath(str(worktree)))
    return {
        Path(os.path.normpath(str(wt_norm / part)))
        for part in res.stdout.decode("utf-8", errors="surrogateescape").split("\0")
        if part
    }


def _check_no_symlink_components(dest: Path, root: Path) -> None:
    rel = dest.relative_to(root)
    cur = root
    for part in rel.parts:
        cur = cur / part
        if os.path.islink(cur):
            raise PackError(f"refusing symlink in result path: {cur}")


def unpack_results_tar(data: bytes, roots: list[Path], worktree: Path) -> tuple[int, list[Path]]:
    """Validate and write returned files. Skips git-tracked files; rejects hostile entries atomically."""
    tracked = git_tracked_paths(worktree)
    validated: list[tuple[Path, bytes, int]] = []
    skipped_tracked: list[Path] = []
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
            _check_no_symlink_components(dest, matched_root)
            if dest in tracked:
                skipped_tracked.append(dest)
                continue
            stream = tar.extractfile(member)
            if stream is None:
                raise PackError(f"cannot read result tar entry: {name}")
            validated.append((dest, stream.read(), member.mode & 0o777))
    for dest, payload, mode in validated:
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_bytes(payload)
        os.chmod(dest, mode or 0o644)
    return len(validated), skipped_tracked


def save_turn_outputs_and_captures(
    zip_bytes: bytes,
    name: str,
    turn: int,
    environ: dict[str, str],
) -> tuple[int, bytes, Path, bytes | None]:
    """Read exit code and drive output, save tablet captures, and return optional files.tar.gz bytes."""
    with zipfile.ZipFile(io.BytesIO(zip_bytes)) as zf:
        names = set(zf.namelist())
        if "exit-code.txt" not in names:
            raise PackError("turn artifact is missing exit-code.txt")
        exit_code = int(zf.read("exit-code.txt").decode("utf-8").strip())
        output = zf.read("output.txt") if "output.txt" in names else b""
        base = environ.get("EVIDENCE") or str(Path(environ.get("TMPDIR") or "/tmp") / f"ricknotes-drive-{name}")
        capture_dir = Path(base) / f"github-turn-{turn}"
        found_captures = [c for c in CAPTURE_FILES if c in names]
        if found_captures:
            capture_dir.mkdir(parents=True, exist_ok=True)
            for fname in found_captures:
                (capture_dir / fname).write_bytes(zf.read(fname))
        files_tar = zf.read("files.tar.gz") if "files.tar.gz" in names else None
    return exit_code, output, capture_dir, files_tar
