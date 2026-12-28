"""Offline fake `gh api` backed by a local bare git repo that runs the real ricknotes-drive-turn.py."""

from __future__ import annotations

import base64
import io
import json
import os
import re
import shutil
import signal
import subprocess
import sys
import zipfile
from pathlib import Path
from typing import Any
from urllib.parse import parse_qs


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


def isolate_home_paths(runner_temp: Path) -> list[tuple[Path, Path, bool]]:
    moved: list[tuple[Path, Path, bool]] = []
    targets: list[tuple[Path, bool, bool]] = []
    for env_key, persist in (("FAKE_GH_HOME_WT", False), ("FAKE_GH_DRIVE_DIR", True), ("FAKE_GH_EV_DIR", True)):
        raw = os.environ.get(env_key)
        if raw and (src := Path(raw)).exists():
            targets.append((src, persist, env_key == "FAKE_GH_DRIVE_DIR"))
    for raw in (os.environ.get("FAKE_GH_ISOLATE_DIRS") or "").split(":"):
        if raw and (src := Path(raw)).exists():
            targets.append((src, True, True))
    for src, persist, seed in targets:
        bak = src.with_name(src.name + ".home-bak")
        if bak.exists():
            shutil.rmtree(bak)
        src.rename(bak)
        if persist:
            runner_copy = runner_temp / f"runner-{src.name}"
            if not runner_copy.exists() and seed:
                shutil.copytree(bak, runner_copy)
            if runner_copy.exists():
                shutil.copytree(runner_copy, src)
        moved.append((src, bak, persist))
    return moved


def restore_home_paths(moved: list[tuple[Path, Path, bool]], runner_temp: Path) -> None:
    for src, bak, persist in moved:
        if persist and src.exists():
            runner_copy = runner_temp / f"runner-{src.name}"
            if runner_copy.exists():
                shutil.rmtree(runner_copy)
            shutil.copytree(src, runner_copy)
        if src.is_symlink() or src.is_file():
            src.unlink()
        elif src.is_dir():
            shutil.rmtree(src)
        bak.rename(src)


def run_real_turn(
    run_id: int, db: dict[str, Any], bare: Path, checkout: Path, art_dir: Path, runner: Path, runner_temp: Path
) -> None:
    run_info = db["runs"][str(run_id)]
    if os.environ.get("FAKE_GH_KILL_JOB") == "1":
        run_info["status"], run_info["conclusion"] = "completed", "cancelled"
        return
    env_file, out_file = runner_temp / f"gh-env-{run_id}", runner_temp / f"gh-out-{run_id}"
    out_file.unlink(missing_ok=True)
    child_env = {
        **os.environ,
        "DRIVE_REPO_URL": str(bare),
        "DRIVE_RUN_ID": str(run_id),
        "DRIVE_CHECKOUT": str(checkout),
        "DRIVE_OUT_ROOT": str(runner_temp),
        "DRIVE_LAST_TURN": parse_kv(env_file).get("DRIVE_LAST_TURN", "0"),
        "DRIVE_LAST_SHA": parse_kv(env_file).get("DRIVE_LAST_SHA", ""),
        "DRIVE_IDLE_TIMEOUT_S": os.environ.get("FAKE_RUNNER_IDLE_S", "5"),
        "DRIVE_TURN_TIMEOUT_S": os.environ.get("FAKE_RUNNER_TIMEOUT_S", "10"),
        "DRIVE_POLL_S": "0.05",
        "GITHUB_ENV": str(env_file),
        "GITHUB_OUTPUT": str(out_file),
        "GITHUB_TOKEN": "super-secret-gh-token",
        "ACTIONS_RUNTIME_TOKEN": "super-secret-actions-token",
        "RUNNER_NAME": "fake-runner",
        "GH_TOKEN": "super-secret-gh-cli-token",
        "RUNNER_TEMP": str(runner_temp),
    }
    saved_cwd = Path.cwd()
    os.chdir("/")
    moved = isolate_home_paths(runner_temp)
    try:
        proc = subprocess.run([sys.executable, str(runner)], env=child_env, check=False)
    finally:
        restore_home_paths(moved, runner_temp)
        os.chdir(saved_cwd)
    if proc.returncode != 0:
        run_info["status"], run_info["conclusion"] = "completed", "failure"
        return
    outputs = parse_kv(out_file)
    if outputs.get("artifact_name") and outputs.get("out_dir"):
        art_id = db["next_art"]
        db["next_art"] += 1
        (art_dir / f"{art_id}.zip").write_bytes(zip_dir(Path(outputs["out_dir"])))
        db["artifacts"].append({"id": art_id, "run_id": run_id, "name": outputs["artifact_name"], "expired": False})
    if parse_kv(env_file).get("DRIVES_OVER") == "1":
        run_info.update({"status": "completed", "conclusion": "success", "drives_over": True})


def handle_dispatch(body: dict[str, Any], db: dict[str, Any], art_dir: Path, state_file: Path) -> int:
    run_id = db["next_run"]
    db["next_run"] += 1
    session = body.get("inputs", {}).get("session", "")
    failed = os.environ.get("FAKE_GH_FAIL_RUN") == "1"
    db["runs"][str(run_id)] = {
        "id": run_id,
        "name": f"ricknotes-drive {session}",
        "display_title": f"ricknotes-drive {session}",
        "status": "completed" if failed else "in_progress",
        "conclusion": "failure" if failed else None,
        "html_url": f"https://github.com/owner/repo/actions/runs/{run_id}",
    }
    if not failed and os.environ.get("FAKE_GH_NOT_READY") != "1":
        art_id = db["next_art"]
        db["next_art"] += 1
        buf = io.BytesIO()
        with zipfile.ZipFile(buf, "w") as zf:
            zf.writestr("tablet-ready.txt", "ready\n")
        (art_dir / f"{art_id}.zip").write_bytes(buf.getvalue())
        db["artifacts"].append({"id": art_id, "run_id": run_id, "name": "tablet-ready", "expired": False})
    save_db(state_file, db)
    print("{}" if os.environ.get("FAKE_GH_NO_RUN_ID") == "1" else json.dumps({"workflow_run_id": run_id}))
    return 0


def parse_args(argv: list[str]) -> tuple[str, str, dict[str, list[str]], dict[str, Any]]:
    method, endpoint, use_stdin, i = "GET", "", False, 0
    while i < len(argv):
        if argv[i] == "-X":
            method, i = argv[i + 1], i + 2
        elif argv[i] == "--input":
            use_stdin, i = argv[i + 1] == "-", i + 2
        else:
            endpoint, i = argv[i], i + 1
    path, _, qs = endpoint.partition("?")
    return method, path, parse_qs(qs), json.loads(sys.stdin.read()) if use_stdin else {}


def git_out(bare: Path, *args: str, data: bytes | None = None, check: bool = True) -> str:
    res = subprocess.run(["git", "-C", str(bare), *args], input=data, capture_output=True, check=check)
    return res.stdout.decode("utf-8").strip()


def maybe_fail_status(runner_temp: Path) -> bool:
    spec = os.environ.get("FAKE_GH_STATUS_FAIL_COUNT", "")
    if not spec:
        return False
    if spec == "always":
        print("500 server error", file=sys.stderr)
        return True
    counter_file = runner_temp / "status-fail-count"
    seen = int(counter_file.read_text(encoding="utf-8")) if counter_file.is_file() else 0
    if seen < int(spec):
        counter_file.write_text(str(seen + 1), encoding="utf-8")
        print("500 server error", file=sys.stderr)
        return True
    return False


def main() -> int:
    if len(sys.argv) < 2 or sys.argv[1] != "api":
        print(f"unexpected gh args: {sys.argv}", file=sys.stderr)
        return 2
    method, path, query, body = parse_args(sys.argv[2:])
    state_file, bare = Path(os.environ["FAKE_GH_STATE"]), Path(os.environ["FAKE_GH_BARE"])
    checkout, art_dir = Path(os.environ["FAKE_GH_CHECKOUT"]), Path(os.environ["FAKE_GH_ARTIFACTS"])
    runner, runner_temp = Path(os.environ["FAKE_GH_RUNNER"]), Path(os.environ["FAKE_GH_RUNNER_TEMP"])
    art_dir.mkdir(parents=True, exist_ok=True)
    runner_temp.mkdir(parents=True, exist_ok=True)
    db = load_db(state_file)

    if method == "POST" and path.endswith("/actions/workflows/ricknotes-drive.yml/dispatches"):
        return handle_dispatch(body, db, art_dir, state_file)
    if method == "GET" and path.endswith("/actions/workflows/ricknotes-drive.yml/runs"):
        print(json.dumps({"workflow_runs": list(db["runs"].values())}))
        return 0
    if m := re.match(r"repos/[^/]+/[^/]+/actions/runs/(\d+)$", path):
        if maybe_fail_status(runner_temp):
            return 1
        if (rid := m.group(1)) not in db["runs"]:
            print("404 not found", file=sys.stderr)
            return 1
        print(json.dumps(db["runs"][rid]))
        return 0
    if m := re.match(r"repos/[^/]+/[^/]+/actions/runs/(\d+)/artifacts$", path):
        rid = int(m.group(1))
        arts = [a for a in db["artifacts"] if a["run_id"] == rid]
        if name_filter := query.get("name"):
            arts = [a for a in arts if a["name"] == name_filter[0]]
        per_page = int(query["per_page"][0]) if "per_page" in query else 30
        per_page = max(1, min(per_page, 100))
        print(json.dumps({"total_count": len(arts), "artifacts": arts[:per_page]}))
        return 0
    if m := re.match(r"repos/[^/]+/[^/]+/actions/artifacts/(\d+)/zip$", path):
        art_file = art_dir / f"{m.group(1)}.zip"
        if not art_file.is_file():
            return 1
        data = art_file.read_bytes()
        if hostile := os.environ.get("FAKE_GH_HOSTILE_TAR"):
            buf = io.BytesIO()
            with zipfile.ZipFile(io.BytesIO(data), "r") as zin, zipfile.ZipFile(buf, "w") as zout:
                for name in zin.namelist():
                    zout.writestr(name, Path(hostile).read_bytes() if name == "files.tar.gz" else zin.read(name))
            data = buf.getvalue()
        sys.stdout.buffer.write(data)
        return 0
    if method == "POST" and path.endswith("/git/blobs"):
        sha = git_out(bare, "hash-object", "-w", "--stdin", data=base64.b64decode(body["content"]))
        print(json.dumps({"sha": sha}))
        return 0
    if method == "POST" and path.endswith("/git/trees"):
        lines = "".join(f"{e['mode']} {e['type']} {e['sha']}\t{e['path']}\n" for e in body["tree"])
        print(json.dumps({"sha": git_out(bare, "mktree", data=lines.encode())}))
        return 0
    if method == "POST" and path.endswith("/git/commits"):
        print(json.dumps({"sha": git_out(bare, "commit-tree", body["tree"], "-m", body["message"])}))
        return 0
    if method == "GET" and path.endswith("/git/matching-refs/ricknotes-drive/"):
        out = git_out(bare, "for-each-ref", "--format=%(refname) %(objectname)", "refs/ricknotes-drive/", check=False)
        items = [{"ref": r, "object": {"sha": s}} for r, s in (line.split() for line in out.splitlines())]
        print(json.dumps(items))
        return 0
    if method == "DELETE" and (m := re.match(r"repos/[^/]+/[^/]+/git/refs/(ricknotes-drive/\d+)$", path)):
        subprocess.run(["git", "-C", str(bare), "update-ref", "-d", f"refs/{m.group(1)}"], check=False)
        print("{}")
        return 0
    if method in ("POST", "PATCH"):
        if method == "POST" and path.endswith("/git/refs"):
            ref = body["ref"]
        elif m := re.match(r"repos/[^/]+/[^/]+/git/refs/(ricknotes-drive/\d+)$", path):
            ref = f"refs/{m.group(1)}"
        else:
            print(f"unsupported {method} {path}", file=sys.stderr)
            return 1
        exists = subprocess.run(["git", "-C", str(bare), "show-ref", "--verify", "--quiet", ref], check=False)
        if (method == "POST" and exists.returncode == 0) or (method == "PATCH" and exists.returncode != 0):
            print("ref conflict", file=sys.stderr)
            return 1
        subprocess.run(["git", "-C", str(bare), "update-ref", ref, body["sha"]], check=True)
        run_real_turn(int(ref.rsplit("/", 1)[-1]), db, bare, checkout, art_dir, runner, runner_temp)
        save_db(state_file, db)
        if os.environ.get("FAKE_GH_KILL_PARENT_AFTER_PUSH") == "1":
            os.kill(os.getppid(), signal.SIGKILL)
        print(json.dumps({"ref": ref, "object": {"sha": body["sha"]}}))
        return 0
    print(f"unhandled fake gh call: {method} {path}", file=sys.stderr)
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
