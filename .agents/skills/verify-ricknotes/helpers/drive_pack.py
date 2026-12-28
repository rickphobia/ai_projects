"""Validates and packs drive commands, files, and env vars for GitHub Actions runs."""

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
from dataclasses import dataclass
from pathlib import Path

MAX_TOTAL_BYTES = 30 * 1024 * 1024
SECRET_ENV_RE = re.compile(r"(TOKEN|KEY|SECRET|PASSWORD)", re.IGNORECASE)
STRIP_ENV_PREFIXES = ("GITHUB_", "ACTIONS_", "RUNNER_", "GH_")
SECRET_SUBDIRS = (".ssh", ".config", "keys")


class PackError(Exception):
    """Raised when a sent file, env var, or returned artifact fails safety checks."""


@dataclass(frozen=True)
class PreparedRequest:
    cmd: list[str]
    cwd: Path
    worktree: Path
    sent_files: list[Path]
    sent_env: dict[str, str]
    result_roots: list[Path]
    file_metas: list[dict[str, object]]
    file_blobs: list[tuple[str, bytes, int]]
    wide_warnings: list[str]


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def is_inside(child: Path, parent: Path) -> bool:
    return child == parent or parent in child.parents


def capture_base_dir(name: str, environ: dict[str, str]) -> Path:
    return Path(os.path.normpath(environ.get("EVIDENCE") or str(Path(environ.get("TMPDIR") or "/tmp") / f"ricknotes-drive-{name}")))


def check_no_symlink_components(dest: Path, root: Path) -> None:
    cur = root
    for part in dest.relative_to(root).parts:
        cur = cur / part
        if os.path.islink(cur):
            raise PackError(f"refusing symlink in result path: {cur}")


def check_result_roots_no_links(roots: list[Path], capture_base: Path | None = None) -> None:
    for root in roots:
        if os.path.islink(root):
            raise PackError(f"refusing symlink result folder: {root}")
    for inner in roots:
        for outer in roots:
            if inner != outer and is_inside(inner, outer):
                check_no_symlink_components(inner, outer)
    if capture_base is not None:
        if os.path.islink(capture_base):
            raise PackError(f"refusing symlink capture folder: {capture_base}")
        for outer in roots:
            if capture_base != outer and is_inside(capture_base, outer):
                check_no_symlink_components(capture_base, outer)


def is_dotenv_name(name: str) -> bool:
    return name.lower().startswith(".env")


def is_too_wide_root(folder: Path, home: Path) -> bool:
    """True when folder is /, /tmp, the home folder, or a parent of any of those."""
    norm = Path(os.path.normpath(str(folder)))
    real = Path(os.path.realpath(str(folder)))
    home_norm = Path(os.path.normpath(str(home)))
    home_real = Path(os.path.realpath(str(home)))
    tmp_norm = Path("/tmp")
    tmp_real = Path(os.path.realpath("/tmp"))
    for cand in (norm, real):
        if cand == cand.parent:
            return True
        if is_inside(home_norm, cand) or is_inside(home_real, cand):
            return True
        if cand in (tmp_norm, tmp_real):
            return True
    return False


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
        rel = str(abs_path.relative_to(worktree))
    except ValueError:
        return False
    wt = str(worktree)
    tracked = subprocess.run(["git", "-C", wt, "ls-files", "--error-unmatch", "--", rel], capture_output=True, check=False)
    if tracked.returncode != 0:
        return False
    d1 = subprocess.run(["git", "-C", wt, "diff", "--quiet", "--", rel], capture_output=True, check=False)
    d2 = subprocess.run(["git", "-C", wt, "diff", "--cached", "--quiet", "--", rel], capture_output=True, check=False)
    return d1.returncode == 0 and d2.returncode == 0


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


def allowed_result_roots(
    cwd: Path, sent_files: list[Path], sent_env: dict[str, str], home: Path
) -> list[Path]:
    raw_roots: list[Path] = [Path(os.path.normpath(str(cwd)))]
    for key in ("EVIDENCE", "CLAUDE_JOB_DIR"):
        if (val := sent_env.get(key)) and val.startswith("/"):
            raw_roots.append(Path(os.path.normpath(val)))
    for fpath in sent_files:
        raw_roots.append(Path(os.path.normpath(str(fpath.parent))))
    roots: list[Path] = []
    seen: set[str] = set()
    for root in raw_roots:
        key = str(root)
        if key in seen or is_too_wide_root(root, home):
            continue
        seen.add(key)
        roots.append(root)
    return roots


def prepare_run_request(
    cmd: list[str], cwd: Path, worktree: Path, environ: dict[str, str], name: str = ""
) -> PreparedRequest:
    """Validate and read all sent env vars and files before starting a GitHub session."""
    home = Path(environ.get("HOME") or str(Path.home()))
    sent_env = collect_sent_env(environ)
    sent_files = collect_sent_files(cmd, cwd, worktree, environ)
    result_roots = allowed_result_roots(cwd, sent_files, sent_env, home)
    check_result_roots_no_links(result_roots, capture_base_dir(name, environ) if name else None)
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
    wide_warnings = [
        f"warning: {fpath} is in {Path(os.path.normpath(str(fpath.parent)))}; "
        "leaving that folder out of results, only EVIDENCE comes back."
        for fpath in sent_files
        if is_too_wide_root(fpath.parent, home)
    ]
    return PreparedRequest(
        cmd=cmd,
        cwd=Path(os.path.normpath(str(cwd))),
        worktree=Path(os.path.normpath(str(worktree))),
        sent_files=sent_files,
        sent_env=sent_env,
        result_roots=result_roots,
        file_metas=file_metas,
        file_blobs=file_blobs,
        wide_warnings=wide_warnings,
    )


def build_run_request(turn: int, prepared: PreparedRequest) -> bytes:
    names = ", ".join(str(p) for p in prepared.sent_files) if prepared.sent_files else "(none)"
    print(
        f"Public repo: sending {names}; the drive, its files and its results can be read by anyone.",
        file=sys.stderr,
    )
    for warning in prepared.wide_warnings:
        print(warning, file=sys.stderr)
    meta = {
        "version": 1,
        "kind": "run",
        "turn": turn,
        "cmd": prepared.cmd,
        "cwd": str(prepared.cwd),
        "worktree": str(prepared.worktree),
        "env": prepared.sent_env,
        "files": prepared.file_metas,
        "result_roots": [str(r) for r in prepared.result_roots],
    }
    return _build_request_tar(meta, prepared.file_blobs)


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
