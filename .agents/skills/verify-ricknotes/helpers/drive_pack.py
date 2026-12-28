#!/usr/bin/env python3
"""Packs drive commands, files, and env vars for GitHub runs, and unpacks returned artifacts safely."""

from __future__ import annotations

import hashlib
import io
import json
import os
import re
import stat
import subprocess
import sys
import tarfile
import zipfile
from pathlib import Path, PurePosixPath

MAX_TOTAL_BYTES = 30 * 1024 * 1024
SECRET_ENV_RE = re.compile(r"(TOKEN|KEY|SECRET|PASSWORD)", re.IGNORECASE)
STRIP_ENV_PREFIXES = ("GITHUB_", "ACTIONS_", "RUNNER_", "GH_")
SECRET_SUBDIRS = (".ssh", ".config", "keys")
CAPTURE_FILES = ("screen.png", "screen.xml", "logcat.txt")


class PackError(Exception):
    """Raised when a sent file, env var, or returned artifact fails safety checks."""


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def is_inside(child: Path, parent: Path) -> bool:
    return child == parent or parent in child.parents


def is_dotenv_name(name: str) -> bool:
    return name.lower().startswith(".env")


def is_secret_path(path: Path, home: Path) -> bool:
    candidates = (Path(os.path.normpath(str(path))), Path(os.path.realpath(str(path))))
    for subdir in SECRET_SUBDIRS:
        roots = (Path(os.path.normpath(str(home / subdir))), Path(os.path.realpath(str(home / subdir))))
        for cand in candidates:
            for root in roots:
                if is_inside(cand, root):
                    return True
    return False


def git_tracked_and_unchanged(worktree: Path, abs_path: Path) -> bool:
    try:
        rel = abs_path.relative_to(worktree)
    except ValueError:
        return False
    tracked = subprocess.run(
        ["git", "-C", str(worktree), "ls-files", "--error-unmatch", "--", str(rel)],
        capture_output=True,
        check=False,
    )
    if tracked.returncode != 0:
        return False
    d1 = subprocess.run(
        ["git", "-C", str(worktree), "diff", "--quiet", "--", str(rel)],
        capture_output=True,
        check=False,
    )
    d2 = subprocess.run(
        ["git", "-C", str(worktree), "diff", "--cached", "--quiet", "--", str(rel)],
        capture_output=True,
        check=False,
    )
    return d1.returncode == 0 and d2.returncode == 0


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


def collect_sent_env(environ: dict[str, str]) -> dict[str, str]:
    env: dict[str, str] = {}
    for key in ("EVIDENCE", "CLAUDE_JOB_DIR"):
        if key in environ:
            env[key] = environ[key]
    raw_names = environ.get("DRIVE_ENV", "")
    for item in raw_names.split(","):
        name = item.strip()
        if not name:
            continue
        if SECRET_ENV_RE.search(name):
            raise PackError(f"refusing to send secret-looking variable: {name}")
        if name.startswith(STRIP_ENV_PREFIXES):
            raise PackError(f"refusing to send runner variable: {name}")
        if name in environ:
            env[name] = environ[name]
    return env


def validate_file_entry(
    raw: str, cwd: Path, worktree: Path, home: Path, from_env: bool
) -> Path | None:
    if not raw:
        return None
    raw_path = Path(raw)
    abs_path = Path(os.path.normpath(str(raw_path if raw_path.is_absolute() else cwd / raw_path)))
    if not os.path.lexists(abs_path):
        if from_env:
            raise PackError(f"DRIVE_FILES entry does not exist: {raw}")
        return None
    real_path = Path(os.path.realpath(str(abs_path)))
    if is_dotenv_name(abs_path.name) or is_dotenv_name(real_path.name):
        raise PackError(f"refusing dotenv file: {raw}")
    if is_secret_path(abs_path, home) or is_secret_path(real_path, home):
        raise PackError(f"refusing file under secret folder: {raw}")
    if os.path.islink(abs_path):
        raise PackError(f"refusing symlink: {raw} -> {real_path}")
    wt_norm = Path(os.path.normpath(str(worktree)))
    wt_real = Path(os.path.realpath(str(worktree)))
    cwd_norm = Path(os.path.normpath(str(cwd)))
    cwd_real = Path(os.path.realpath(str(cwd)))
    if is_inside(abs_path, wt_norm) and not is_inside(real_path, wt_real):
        raise PackError(f"refusing path whose link escapes worktree: {raw} -> {real_path}")
    if is_inside(abs_path, cwd_norm) and not is_inside(real_path, cwd_real):
        raise PackError(f"refusing path whose link escapes cwd: {raw} -> {real_path}")
    st = os.lstat(abs_path)
    if not stat.S_ISREG(st.st_mode):
        if from_env:
            raise PackError(f"DRIVE_FILES entry is not a regular file: {raw}")
        return None
    if git_tracked_and_unchanged(wt_norm, abs_path):
        return None
    return abs_path


def collect_sent_files(
    cmd: list[str], cwd: Path, worktree: Path, environ: dict[str, str]
) -> list[Path]:
    home = Path(environ.get("HOME") or str(Path.home()))
    seen: set[str] = set()
    chosen: list[Path] = []
    candidates: list[tuple[str, bool]] = [(arg, False) for arg in cmd]
    raw_extra = environ.get("DRIVE_FILES", "")
    if raw_extra:
        candidates.extend((item, True) for item in raw_extra.split(":") if item)
    for raw, from_env in candidates:
        path = validate_file_entry(raw, cwd, worktree, home, from_env)
        if path is None:
            continue
        key = str(path)
        if key not in seen:
            seen.add(key)
            chosen.append(path)
    return chosen


def pack_run_request(
    turn: int, cmd: list[str], cwd: Path, worktree: Path, environ: dict[str, str]
) -> tuple[bytes, list[Path], dict[str, str]]:
    sent_env = collect_sent_env(environ)
    sent_files = collect_sent_files(cmd, cwd, worktree, environ)
    total = 0
    file_metas: list[dict[str, object]] = []
    file_blobs: list[tuple[str, bytes, int]] = []
    for idx, fpath in enumerate(sent_files):
        data = fpath.read_bytes()
        total += len(data)
        if total > MAX_TOTAL_BYTES:
            raise PackError(f"sent files exceed 30 MB limit ({total} bytes)")
        arcname = f"files/{idx}"
        mode = stat.S_IMODE(os.lstat(fpath).st_mode)
        file_metas.append({"path": str(fpath), "arcname": arcname, "mode": mode, "sha256": sha256_bytes(data)})
        file_blobs.append((arcname, data, mode))
    names = ", ".join(str(p) for p in sent_files) if sent_files else "(none)"
    print(
        f"Public repo: sending {names}; the drive, its files and its results can be read by anyone.",
        file=sys.stderr,
    )
    meta = {
        "version": 1,
        "kind": "run",
        "turn": turn,
        "cmd": cmd,
        "cwd": str(Path(os.path.normpath(str(cwd)))),
        "worktree": str(Path(os.path.normpath(str(worktree)))),
        "env": sent_env,
        "files": file_metas,
    }
    return _build_request_tar(meta, file_blobs), sent_files, sent_env


def pack_stop_request(turn: int) -> bytes:
    return _build_request_tar({"version": 1, "kind": "stop", "turn": turn}, [])


def _build_request_tar(meta: dict[str, object], file_blobs: list[tuple[str, bytes, int]]) -> bytes:
    buf = io.BytesIO()
    with tarfile.open(fileobj=buf, mode="w:gz") as tar:
        meta_bytes = json.dumps(meta).encode("utf-8")
        info = tarfile.TarInfo("request.json")
        info.size = len(meta_bytes)
        info.mode = 0o644
        tar.addfile(info, io.BytesIO(meta_bytes))
        for arcname, data, mode in file_blobs:
            finfo = tarfile.TarInfo(arcname)
            finfo.size = len(data)
            finfo.mode = mode
            tar.addfile(finfo, io.BytesIO(data))
    return buf.getvalue()


def allowed_result_roots(cwd: Path, sent_files: list[Path], sent_env: dict[str, str]) -> list[Path]:
    roots: list[Path] = [Path(os.path.normpath(str(cwd)))]
    for key in ("EVIDENCE", "CLAUDE_JOB_DIR"):
        if val := sent_env.get(key):
            if val.startswith("/"):
                roots.append(Path(os.path.normpath(val)))
    for fpath in sent_files:
        roots.append(Path(os.path.normpath(str(fpath.parent))))
    return roots


def _check_no_symlink_components(dest: Path, root: Path) -> None:
    rel = dest.relative_to(root)
    cur = root
    for part in rel.parts:
        cur = cur / part
        if os.path.islink(cur):
            raise PackError(f"refusing symlink in result path: {cur}")


def unpack_results_tar(data: bytes, roots: list[Path], worktree: Path) -> int:
    tracked = git_tracked_paths(worktree)
    validated: list[tuple[Path, bytes, int]] = []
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
                raise PackError(f"refusing to overwrite git-tracked file: {dest}")
            stream = tar.extractfile(member)
            if stream is None:
                raise PackError(f"cannot read result tar entry: {name}")
            validated.append((dest, stream.read(), member.mode & 0o777))
    for dest, payload, mode in validated:
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_bytes(payload)
        os.chmod(dest, mode or 0o644)
    return len(validated)


def extract_turn_artifact(
    zip_bytes: bytes,
    name: str,
    turn: int,
    roots: list[Path],
    worktree: Path,
    environ: dict[str, str],
) -> tuple[int, bytes, int, Path]:
    with zipfile.ZipFile(io.BytesIO(zip_bytes)) as zf:
        names = set(zf.namelist())
        if "exit-code.txt" not in names:
            raise PackError("turn artifact is missing exit-code.txt")
        exit_code = int(zf.read("exit-code.txt").decode("utf-8").strip())
        output = zf.read("output.txt") if "output.txt" in names else b""
        count = 0
        if "files.tar.gz" in names:
            count = unpack_results_tar(zf.read("files.tar.gz"), roots, worktree)
        base = environ.get("EVIDENCE") or str(Path(environ.get("TMPDIR") or "/tmp") / f"ricknotes-drive-{name}")
        capture_dir = Path(base) / f"github-turn-{turn}"
        found_captures = [c for c in CAPTURE_FILES if c in names]
        if found_captures:
            capture_dir.mkdir(parents=True, exist_ok=True)
            for fname in found_captures:
                (capture_dir / fname).write_bytes(zf.read(fname))
    return exit_code, output, count, capture_dir
