"""Filesystem, checkout, and state helpers for the offline fake `gh api` test double."""

from __future__ import annotations

import hashlib
import io
import json
import os
import shutil
import subprocess
import tarfile
import zipfile
from pathlib import Path
from typing import Any


def load_db(path: Path) -> dict[str, Any]:
    if path.is_file():
        return json.loads(path.read_text(encoding="utf-8"))
    return {"next_run": 100, "next_art": 1, "runs": {}, "artifacts": []}


def save_db(path: Path, db: dict[str, Any]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(db), encoding="utf-8")


def parse_kv(path: Path) -> dict[str, str]:
    out: dict[str, str] = {}
    if path.is_file():
        for line in path.read_text(encoding="utf-8").splitlines():
            if "=" in line:
                k, v = line.split("=", 1)
                out[k] = v
    return out


def zip_dir(folder: Path) -> bytes:
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        for item in sorted(folder.rglob("*")):
            if item.is_file():
                zf.write(item, arcname=item.relative_to(folder).as_posix())
    return buf.getvalue()


def _slot_name(src: Path) -> str:
    return hashlib.sha1(str(src).encode("utf-8")).hexdigest()[:12]


def isolate_home_paths(run_fs: Path) -> list[tuple[Path, Path, bool]]:
    moved: list[tuple[Path, Path, bool]] = []
    targets: list[tuple[Path, bool]] = []
    for env_key, persist in (("FAKE_GH_HOME_WT", False), ("FAKE_GH_DRIVE_DIR", True), ("FAKE_GH_EV_DIR", True)):
        raw = os.environ.get(env_key)
        if raw and (src := Path(raw)).exists():
            targets.append((src, persist))
    for raw in (os.environ.get("FAKE_GH_ISOLATE_DIRS") or "").split(":"):
        if raw and (src := Path(raw)).exists():
            targets.append((src, True))
    for src, persist in targets:
        bak = src.with_name(src.name + ".home-bak")
        if bak.exists():
            shutil.rmtree(bak)
        src.rename(bak)
        if persist:
            runner_copy = run_fs / _slot_name(src)
            if runner_copy.exists():
                shutil.copytree(runner_copy, src)
        moved.append((src, bak, persist))
    return moved


def restore_home_paths(moved: list[tuple[Path, Path, bool]], run_fs: Path) -> None:
    run_fs.mkdir(parents=True, exist_ok=True)
    for src, bak, persist in moved:
        if persist and src.exists():
            runner_copy = run_fs / _slot_name(src)
            if runner_copy.exists():
                shutil.rmtree(runner_copy)
            shutil.copytree(src, runner_copy)
        if src.is_symlink() or src.is_file():
            src.unlink()
        elif src.is_dir():
            shutil.rmtree(src)
        bak.rename(src)


def req_is_drive_turn(bare: Path, ref: str) -> bool:
    shown = subprocess.run(["git", "-C", str(bare), "show", f"{ref}:request.tar.gz"], capture_output=True, check=False)
    if shown.returncode != 0 or not shown.stdout:
        return False
    try:
        with tarfile.open(fileobj=io.BytesIO(shown.stdout), mode="r:gz") as tar:
            stream = tar.extractfile(tar.getmember("request.json"))
            return stream is not None and json.loads(stream.read().decode("utf-8")).get("kind") != "stop"
    except (tarfile.TarError, KeyError, json.JSONDecodeError):
        return False


def ensure_run_checkout(bare: Path, run_root: Path, branch: str, run_info: dict[str, Any]) -> Path:
    checkout = run_root / "checkout"
    if not checkout.exists():
        run_root.mkdir(parents=True, exist_ok=True)
        subprocess.run(["git", "clone", "-q", str(bare), str(checkout)], check=True)
        sha = str(run_info.get("checkout_sha") or branch)
        subprocess.run(["git", "-C", str(checkout), "checkout", "-q", "--detach", sha], check=True)
    return checkout


def minimal_runner_env(
    bare: Path,
    run_id: int,
    checkout: Path,
    run_root: Path,
    runner_home: Path,
    env_file: Path,
    out_file: Path,
) -> dict[str, str]:
    kv = parse_kv(env_file)
    return {
        "PATH": os.environ.get("PATH", "/usr/bin:/bin"),
        "HOME": str(runner_home),
        "LANG": "C.UTF-8",
        "LC_ALL": "C.UTF-8",
        "TERM": "dumb",
        "ANDROID_HOME": os.environ.get("ANDROID_HOME", str(runner_home / "Android/Sdk")),
        "DRIVE_REPO_URL": str(bare),
        "DRIVE_RUN_ID": str(run_id),
        "DRIVE_CHECKOUT": str(checkout),
        "DRIVE_OUT_ROOT": str(run_root),
        "DRIVE_LAST_TURN": kv.get("DRIVE_LAST_TURN", "0"),
        "DRIVE_LAST_SHA": kv.get("DRIVE_LAST_SHA", ""),
        "DRIVE_IDLE_TIMEOUT_S": os.environ.get("FAKE_RUNNER_IDLE_S", "5"),
        "DRIVE_TURN_TIMEOUT_S": os.environ.get("FAKE_RUNNER_TIMEOUT_S", "10"),
        "DRIVE_POLL_S": "0.05",
        "GITHUB_ENV": str(env_file),
        "GITHUB_OUTPUT": str(out_file),
        "GITHUB_TOKEN": "super-secret-gh-token",
        "ACTIONS_RUNTIME_TOKEN": "super-secret-actions-token",
        "RUNNER_NAME": "fake-runner",
        "GH_TOKEN": "super-secret-gh-cli-token",
        "RUNNER_TEMP": str(run_root),
    }
