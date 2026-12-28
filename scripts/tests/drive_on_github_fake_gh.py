"""Offline fake `gh api` backed by a local bare git repo that runs the real ricknotes-drive-turn.py."""

from __future__ import annotations

import base64
import io
import json
import os
import re
import signal
import subprocess
import sys
import zipfile
from pathlib import Path
from typing import Any
from urllib.parse import parse_qs

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

from drive_on_github_fake_env import (  # noqa: E402
    ensure_run_checkout,
    isolate_home_paths,
    load_db,
    minimal_runner_env,
    parse_kv,
    req_is_drive_turn,
    restore_home_paths,
    save_db,
    zip_dir,
)


def run_real_turn(
    run_id: int, db: dict[str, Any], bare: Path, art_dir: Path, runner: Path, runner_temp: Path
) -> None:
    run_info = db["runs"][str(run_id)]
    if os.environ.get("FAKE_GH_KILL_JOB") == "1":
        run_info["status"], run_info["conclusion"] = "completed", "cancelled"
        return
    if req_is_drive_turn(bare, f"refs/ricknotes-drive/{run_id}"):
        run_info["turn_count"] = int(run_info.get("turn_count", 0)) + 1
    run_root = runner_temp / f"run-{run_id}"
    run_fs = run_root / "fs"
    runner_home = run_root / "home"
    runner_home.mkdir(parents=True, exist_ok=True)
    checkout = ensure_run_checkout(bare, run_root, str(run_info.get("branch") or "feature"), run_info)
    env_file, out_file = run_root / "gh-env", run_root / "gh-out"
    out_file.unlink(missing_ok=True)
    child_env = minimal_runner_env(bare, run_id, checkout, run_root, runner_home, env_file, out_file)
    saved_cwd = Path.cwd()
    os.chdir("/")
    moved = isolate_home_paths(run_fs)
    try:
        proc = subprocess.run([sys.executable, str(runner)], env=child_env, check=False)
    finally:
        restore_home_paths(moved, run_fs)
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


def handle_dispatch(
    body: dict[str, Any], db: dict[str, Any], bare: Path, art_dir: Path, runner_temp: Path, state_file: Path
) -> int:
    run_id = db["next_run"]
    db["next_run"] += 1
    branch = str(body.get("ref") or "feature")
    session = body.get("inputs", {}).get("session", "")
    failed = os.environ.get("FAKE_GH_FAIL_RUN") == "1"
    real_sha = git_out(bare, "rev-parse", f"refs/heads/{branch}", check=False)
    head_sha = os.environ.get("FAKE_GH_RUN_HEAD_SHA") or real_sha
    run_info: dict[str, Any] = {
        "id": run_id,
        "name": f"ricknotes-drive {session}",
        "display_title": f"ricknotes-drive {session}",
        "branch": branch,
        "checkout_sha": real_sha,
        "head_sha": head_sha,
        "turn_count": 0,
        "status": "completed" if failed else "in_progress",
        "conclusion": "failure" if failed else None,
        "html_url": f"https://github.com/owner/repo/actions/runs/{run_id}",
    }
    db["runs"][str(run_id)] = run_info
    if not failed:
        ensure_run_checkout(bare, runner_temp / f"run-{run_id}", branch, run_info)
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
    for env_key, counter_name, msg in (
        ("FAKE_GH_STATUS_404_COUNT", "status-404-count", "404 not found"),
        ("FAKE_GH_STATUS_FAIL_COUNT", "status-fail-count", "500 server error"),
    ):
        spec = os.environ.get(env_key, "")
        if not spec:
            continue
        if spec == "always":
            print(msg, file=sys.stderr)
            return True
        counter_file = runner_temp / counter_name
        seen = int(counter_file.read_text(encoding="utf-8")) if counter_file.is_file() else 0
        if seen < int(spec):
            counter_file.write_text(str(seen + 1), encoding="utf-8")
            print(msg, file=sys.stderr)
            return True
    return False


def main() -> int:
    if len(sys.argv) < 2 or sys.argv[1] != "api":
        print(f"unexpected gh args: {sys.argv}", file=sys.stderr)
        return 2
    method, path, query, body = parse_args(sys.argv[2:])
    state_file, bare = Path(os.environ["FAKE_GH_STATE"]), Path(os.environ["FAKE_GH_BARE"])
    art_dir, runner = Path(os.environ["FAKE_GH_ARTIFACTS"]), Path(os.environ["FAKE_GH_RUNNER"])
    runner_temp = Path(os.environ["FAKE_GH_RUNNER_TEMP"])
    art_dir.mkdir(parents=True, exist_ok=True)
    runner_temp.mkdir(parents=True, exist_ok=True)
    db = load_db(state_file)

    if method == "POST" and path.endswith("/actions/workflows/ricknotes-drive.yml/dispatches"):
        return handle_dispatch(body, db, bare, art_dir, runner_temp, state_file)
    if method == "GET" and path.endswith("/actions/workflows/ricknotes-drive.yml/runs"):
        print(json.dumps({"workflow_runs": list(db["runs"].values())}))
        return 0
    if m := re.match(r"repos/[^/]+/[^/]+/actions/runs/(\d+)$", path):
        if maybe_fail_status(runner_temp):
            return 1
        if (rid := m.group(1)) not in db["runs"]:
            print("404 not found", file=sys.stderr)
            return 1
        run_out = dict(db["runs"][rid])
        if override := os.environ.get("FAKE_GH_RUN_HEAD_SHA"):
            run_out["head_sha"] = override
        print(json.dumps(run_out))
        return 0
    if m := re.match(r"repos/[^/]+/[^/]+/actions/runs/(\d+)/artifacts$", path):
        rid = int(m.group(1))
        arts = [a for a in db["artifacts"] if a["run_id"] == rid]
        if name_filter := query.get("name"):
            arts = [a for a in arts if a["name"] == name_filter[0]]
        per_page = max(1, min(int(query["per_page"][0]) if "per_page" in query else 30, 100))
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
        print(json.dumps({"sha": git_out(bare, "hash-object", "-w", "--stdin", data=base64.b64decode(body["content"]))}))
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
        print(json.dumps([{"ref": r, "object": {"sha": s}} for r, s in (line.split() for line in out.splitlines())]))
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
        run_real_turn(int(ref.rsplit("/", 1)[-1]), db, bare, art_dir, runner, runner_temp)
        save_db(state_file, db)
        if os.environ.get("FAKE_GH_KILL_PARENT_AFTER_PUSH") == "1":
            os.kill(os.getppid(), signal.SIGKILL)
        print(json.dumps({"ref": ref, "object": {"sha": body["sha"]}}))
        return 0
    print(f"unhandled fake gh call: {method} {path}", file=sys.stderr)
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
