"""File placement, worktree linking, and changed-file collection for RickNotes GitHub drive turns."""

from __future__ import annotations

import hashlib
import json
import os
import stat
import subprocess
import tarfile
from pathlib import Path, PurePosixPath
from typing import Any

SKIP_DIR_NAMES = frozenset({".git", ".gradle", "build"})


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(65536), b""):
            digest.update(chunk)
    return digest.hexdigest()


def ensure_dir(target: Path) -> None:
    """Create target (and missing parents), using sudo and chowning to this user when needed."""
    if target.is_dir():
        return
    try:
        target.mkdir(parents=True, exist_ok=True)
        return
    except PermissionError:
        pass
    missing: list[Path] = []
    cur = target
    while not cur.exists() and cur != cur.parent:
        missing.append(cur)
        cur = cur.parent
    uid_gid = f"{os.getuid()}:{os.getgid()}"
    subprocess.run(["sudo", "-n", "mkdir", "-p", str(target)], check=True)
    for folder in reversed(missing):
        subprocess.run(["sudo", "-n", "chown", uid_gid, str(folder)], check=True)


def check_no_escape_symlinks(path: Path, anchor: Path | None) -> None:
    """Ensure no existing component redirects destination outside its intended parent."""
    if anchor is not None:
        anchor_resolved = anchor.resolve()
        if path.resolve() != anchor_resolved and anchor_resolved not in path.resolve().parents:
            raise ValueError(f"path escapes checkout: {path}")
        return
    cur = Path("/")
    for part in path.parts[1:]:
        cur = cur / part
        if os.path.islink(cur):
            raise ValueError(f"refusing symlink component in destination path: {cur}")


def map_home_to_runner(home_path: Path, worktree: Path, checkout: Path) -> Path:
    norm_home = Path(os.path.normpath(str(home_path)))
    norm_wt = Path(os.path.normpath(str(worktree)))
    try:
        return checkout / norm_home.relative_to(norm_wt)
    except ValueError:
        return norm_home


def link_worktree(worktree: Path, checkout: Path) -> None:
    norm_wt = Path(os.path.normpath(str(worktree)))
    checkout_real = checkout.resolve()
    if norm_wt == checkout_real or os.path.normpath(str(worktree)) == str(checkout):
        return
    if os.path.islink(norm_wt):
        if norm_wt.resolve() == checkout_real:
            return
        raise ValueError(f"worktree path is a symlink to another location: {norm_wt}")
    if norm_wt.exists():
        raise ValueError(f"worktree path already exists and is not a link to checkout: {norm_wt}")
    ensure_dir(norm_wt.parent)
    os.symlink(str(checkout_real), str(norm_wt))


def _tracked_in_head(checkout: Path, rel_path: str) -> bool:
    res = subprocess.run(
        ["git", "-C", str(checkout), "ls-tree", "--name-only", "HEAD", "--", rel_path],
        stdin=subprocess.DEVNULL,
        capture_output=True,
        text=True,
        check=False,
    )
    return res.returncode == 0 and bool(res.stdout.strip())


def tracked_state_path(default_root: Path) -> Path:
    root = Path(os.environ.get("RUNNER_TEMP") or default_root)
    run_id = os.environ.get("DRIVE_RUN_ID") or os.environ.get("GITHUB_RUN_ID") or ""
    suffix = f"-{run_id}" if run_id else ""
    return root / f"ricknotes-drive-overwritten-tracked{suffix}.json"


def _read_tracked_list(state_file: Path) -> list[str]:
    if not state_file.is_file():
        return []
    data = json.loads(state_file.read_text(encoding="utf-8"))
    return [str(p) for p in data] if isinstance(data, list) else []


def record_overwritten_tracked(checkout: Path, dest: Path, state_file: Path) -> None:
    try:
        rel_path = dest.resolve().relative_to(checkout.resolve()).as_posix()
    except ValueError:
        return
    if not _tracked_in_head(checkout, rel_path):
        return
    paths = _read_tracked_list(state_file)
    if rel_path not in paths:
        paths.append(rel_path)
        state_file.parent.mkdir(parents=True, exist_ok=True)
        state_file.write_text(json.dumps(paths), encoding="utf-8")


def restore_overwritten_tracked(checkout: Path, state_file: Path) -> None:
    paths = _read_tracked_list(state_file)
    if not paths:
        return
    for rel_path in paths:
        res = subprocess.run(
            ["git", "-C", str(checkout), "checkout", "HEAD", "--", rel_path],
            stdin=subprocess.DEVNULL,
            capture_output=True,
            text=True,
            check=False,
        )
        if res.returncode != 0:
            raise RuntimeError(f"failed to restore {rel_path}: {res.stderr.strip()}")
    state_file.unlink(missing_ok=True)


def place_files(
    tar: tarfile.TarFile,
    files: list[dict[str, Any]],
    worktree: Path,
    checkout: Path,
    tracked_state: Path | None = None,
) -> dict[str, str]:
    """Extract sent files to their mapped paths and return {home_path: sha256}."""
    sent_hashes: dict[str, str] = {}
    members = {m.name: m for m in tar.getmembers()}
    for entry in files:
        raw_path = str(entry["path"])
        if "\0" in raw_path or not raw_path.startswith("/"):
            raise ValueError(f"invalid sent file path: {raw_path!r}")
        pure = PurePosixPath(raw_path)
        if ".." in pure.parts or ".git" in pure.parts:
            raise ValueError(f"refusing unsafe sent file path: {raw_path}")
        home_path = Path(os.path.normpath(raw_path))
        dest = map_home_to_runner(home_path, worktree, checkout)
        is_in_wt = dest != home_path
        ensure_dir(dest.parent)
        check_no_escape_symlinks(dest.parent, checkout if is_in_wt else None)
        if os.path.lexists(dest) and not stat.S_ISREG(os.lstat(dest).st_mode):
            raise ValueError(f"refusing to overwrite non-regular file: {dest}")
        arcname = str(entry["arcname"])
        member = members.get(arcname)
        if member is None or not member.isfile():
            raise ValueError(f"missing or non-regular tar member: {arcname}")
        stream = tar.extractfile(member)
        if stream is None:
            raise ValueError(f"cannot read tar member: {arcname}")
        data = stream.read()
        digest = hashlib.sha256(data).hexdigest()
        if digest != entry.get("sha256"):
            raise ValueError(f"checksum mismatch for {raw_path}")
        if tracked_state is not None:
            record_overwritten_tracked(checkout, dest, tracked_state)
        dest.write_bytes(data)
        os.chmod(dest, int(entry.get("mode", 0o644)) & 0o777)
        sent_hashes[str(home_path)] = digest
    return sent_hashes


def _iter_regular_files(roots: list[tuple[Path, Path]]) -> list[tuple[str, Path, os.stat_result]]:
    found: list[tuple[str, Path, os.stat_result]] = []
    seen: set[str] = set()
    for home_root, runner_root in roots:
        if not runner_root.is_dir():
            continue
        for dirpath, dirnames, filenames in os.walk(runner_root, topdown=True, followlinks=False):
            dirnames[:] = [d for d in dirnames if d not in SKIP_DIR_NAMES]
            base = Path(dirpath)
            rel_dir = base.relative_to(runner_root)
            for fname in filenames:
                fpath = base / fname
                try:
                    st = os.lstat(fpath)
                except OSError:
                    continue
                if not stat.S_ISREG(st.st_mode):
                    continue
                home_file = str(home_root / fname) if str(rel_dir) == "." else str(home_root / rel_dir / fname)
                if home_file in seen:
                    continue
                seen.add(home_file)
                found.append((home_file, fpath, st))
    return found


def snapshot_roots(roots: list[tuple[Path, Path]]) -> dict[str, tuple[int, int, int, int]]:
    return {
        home_file: (st.st_size, st.st_mtime_ns, st.st_ctime_ns, st.st_ino)
        for home_file, _fpath, st in _iter_regular_files(roots)
    }


def build_scan_roots(
    req_result_roots: list[Any] | None,
    home_cwd: Path,
    worktree: Path,
    checkout: Path,
    sent_env: dict[str, Any],
    sent_hashes: dict[str, str],
) -> list[tuple[Path, Path]]:
    if req_result_roots is not None:
        raw_roots = [
            Path(os.path.normpath(str(val)))
            for val in req_result_roots
            if str(val).startswith("/") and Path(os.path.normpath(str(val))) != Path("/")
        ]
    else:
        raw_roots = [home_cwd]
        for key in ("EVIDENCE", "CLAUDE_JOB_DIR"):
            if (val := sent_env.get(key)) and str(val).startswith("/"):
                raw_roots.append(Path(os.path.normpath(str(val))))
        for home_file in sent_hashes:
            raw_roots.append(Path(home_file).parent)
    seen: set[str] = set()
    scan_roots: list[tuple[Path, Path]] = []
    for home_root in raw_roots:
        key = str(home_root)
        if key not in seen:
            seen.add(key)
            scan_roots.append((home_root, map_home_to_runner(home_root, worktree, checkout)))
    return scan_roots


def collect_results_tar(
    tar_path: Path,
    roots: list[tuple[Path, Path]],
    before: dict[str, tuple[int, int, int, int]],
    sent_hashes: dict[str, str],
) -> int:
    """Write files created or modified during the turn (using home paths without leading '/')."""
    count = 0
    with tarfile.open(tar_path, "w:gz") as out:
        for home_file, fpath, st in _iter_regular_files(roots):
            sig = (st.st_size, st.st_mtime_ns, st.st_ctime_ns, st.st_ino)
            if before.get(home_file) == sig:
                continue
            if home_file in sent_hashes and sha256_file(fpath) == sent_hashes[home_file]:
                continue
            arcname = home_file.lstrip("/")
            parts = PurePosixPath(arcname).parts
            if not arcname or ".." in parts or ".git" in parts:
                continue
            out.add(str(fpath), arcname=arcname, recursive=False)
            count += 1
    return count
