"""GitHub API calls and polling for RickNotes drives on GitHub Actions."""

from __future__ import annotations

import base64
import contextlib
import json
import os
import re
import secrets
import subprocess
import time
from typing import Any
from urllib.parse import quote

WORKFLOW_FILE = "ricknotes-drive.yml"
ALIVE_STATES = frozenset({"queued", "in_progress", "waiting", "pending", "requested"})
TURN_WAIT_S = 1500
FIND_RUN_WAIT_S = 60
STATUS_RETRY_WAIT_S = 60
GH_TIMEOUT_S = 120
GH_DOWNLOAD_TIMEOUT_S = 300


class DriveApiError(Exception):
    """Raised when a GitHub API operation or wait fails."""


def poll_interval() -> float:
    return float(os.environ.get("DRIVE_POLL", "5"))


def gh_timeout() -> float:
    return float(os.environ.get("DRIVE_GH_TIMEOUT", str(GH_TIMEOUT_S)))


def gh_download_timeout() -> float:
    return float(os.environ.get("DRIVE_GH_DOWNLOAD_TIMEOUT", str(GH_DOWNLOAD_TIMEOUT_S)))


def gh_api(
    endpoint: str,
    *,
    method: str = "GET",
    body: dict[str, Any] | None = None,
    raw: bool = False,
    timeout: float | None = None,
) -> Any:
    cmd = ["gh", "api", "-X", method, endpoint]
    input_bytes: bytes | None = None
    if body is not None:
        cmd.extend(["--input", "-"])
        input_bytes = json.dumps(body).encode("utf-8")
    eff_timeout = gh_timeout() if timeout is None else timeout
    try:
        proc = subprocess.run(cmd, input=input_bytes, capture_output=True, timeout=eff_timeout, check=False)
    except subprocess.TimeoutExpired as exc:
        raise DriveApiError(f"gh api {method} {endpoint} timed out after {eff_timeout} s") from exc
    if proc.returncode != 0:
        err = (
            proc.stderr.decode("utf-8", errors="replace").strip()
            or proc.stdout.decode("utf-8", errors="replace").strip()
        )
        raise DriveApiError(f"gh api {method} {endpoint} failed: {err or f'exit {proc.returncode}'}")
    if raw:
        return proc.stdout
    text = proc.stdout.decode("utf-8", errors="replace").strip()
    return json.loads(text) if text else {}


def is_not_found_error(exc: DriveApiError) -> bool:
    return bool(re.search(r"\b404\b", str(exc)))


def cleanup_completed_refs(slug: str) -> None:
    try:
        refs = gh_api(f"repos/{slug}/git/matching-refs/ricknotes-drive/")
    except DriveApiError:
        return
    for item in refs if isinstance(refs, list) else []:
        ref = str(item.get("ref", ""))
        run_id = ref.rsplit("/", 1)[-1]
        if not ref.startswith("refs/ricknotes-drive/") or not run_id.isdigit():
            continue
        try:
            run = gh_api(f"repos/{slug}/actions/runs/{run_id}")
            if run.get("status") != "completed":
                continue
        except DriveApiError as exc:
            if not is_not_found_error(exc):
                continue
        with contextlib.suppress(DriveApiError):
            gh_api(f"repos/{slug}/git/refs/ricknotes-drive/{run_id}", method="DELETE")


def dispatch_run(name: str, slug: str, branch: str, head: str) -> dict[str, Any]:
    cleanup_completed_refs(slug)
    session = secrets.token_hex(6)
    resp = gh_api(
        f"repos/{slug}/actions/workflows/{WORKFLOW_FILE}/dispatches",
        method="POST",
        body={"ref": branch, "inputs": {"session": session}},
    )
    run_id = resp.get("workflow_run_id") if isinstance(resp, dict) else None
    run_url = ""
    if run_id:
        run_url = str(resp.get("html_url") or f"https://github.com/{slug}/actions/runs/{run_id}")
    else:
        wanted = f"ricknotes-drive {session}"
        deadline = time.monotonic() + FIND_RUN_WAIT_S
        while time.monotonic() < deadline:
            with contextlib.suppress(DriveApiError):
                runs = gh_api(
                    f"repos/{slug}/actions/workflows/{WORKFLOW_FILE}/runs?event=workflow_dispatch&per_page=20"
                )
                for run in runs.get("workflow_runs") or []:
                    if run.get("name") == wanted or run.get("display_title") == wanted:
                        run_id, run_url = run["id"], str(run.get("html_url") or "")
                        break
            if run_id:
                break
            time.sleep(min(poll_interval(), max(0.0, deadline - time.monotonic())))
    if not run_id:
        raise DriveApiError(f"dispatched {WORKFLOW_FILE} (session {session}) but could not find its run id")
    return {
        "name": name,
        "run_id": int(run_id),
        "run_url": run_url,
        "commit": head,
        "branch": branch,
        "session": session,
        "last_turn": 0,
    }


def run_status(slug: str, run_id: int) -> dict[str, Any]:
    return gh_api(f"repos/{slug}/actions/runs/{run_id}")


def run_status_or_none(
    slug: str,
    run_id: int,
    retry_wait_s: float | None = None,
    *,
    wait_for_appear: bool = False,
) -> dict[str, Any] | None:
    """Return run status, or None on 404 unless wait_for_appear is set.

    Retries transient errors (and 404 or missing head_sha when wait_for_appear is set).
    """
    wait_s = (
        float(os.environ.get("DRIVE_STATUS_WAIT", str(STATUS_RETRY_WAIT_S)))
        if retry_wait_s is None
        else retry_wait_s
    )
    deadline = time.monotonic() + wait_s
    last_err: str | None = None
    last_exc: DriveApiError | None = None
    while True:
        try:
            info = run_status(slug, run_id)
            if not wait_for_appear or info.get("head_sha"):
                return info
            last_err, last_exc = f"run {run_id} has no head_sha yet", None
        except DriveApiError as exc:
            if is_not_found_error(exc) and not wait_for_appear:
                return None
            last_err, last_exc = str(exc), exc
        remaining = deadline - time.monotonic()
        if remaining <= 0:
            raise DriveApiError(f"could not check GitHub tablet run {run_id}: {last_err}") from last_exc
        time.sleep(min(poll_interval(), remaining))


def find_artifact(slug: str, run_id: int, artifact_name: str) -> int | None:
    query = f"per_page=100&name={quote(artifact_name, safe='')}"
    data = gh_api(f"repos/{slug}/actions/runs/{run_id}/artifacts?{query}")
    for art in data.get("artifacts") or []:
        if art.get("name") == artifact_name and not art.get("expired"):
            return int(art["id"])
    return None


def wait_for_ready(slug: str, state: dict[str, Any], wait_s: float) -> bool:
    deadline = time.monotonic() + wait_s
    run_id = int(state["run_id"])
    while True:
        try:
            info = run_status(slug, run_id)
            if info.get("status") == "completed":
                url = info.get("html_url") or state.get("run_url")
                raise DriveApiError(f"GitHub tablet run ended ({info.get('conclusion') or 'unknown'}): {url}")
            if find_artifact(slug, run_id, "tablet-ready") is not None:
                return True
        except DriveApiError as exc:
            if "GitHub tablet run ended" in str(exc):
                raise
        remaining = deadline - time.monotonic()
        if remaining <= 0:
            return False
        time.sleep(min(poll_interval(), remaining))


def push_request_ref(slug: str, run_id: int, turn: int, payload: bytes) -> None:
    blob = gh_api(
        f"repos/{slug}/git/blobs",
        method="POST",
        body={"content": base64.b64encode(payload).decode(), "encoding": "base64"},
    )
    tree = gh_api(
        f"repos/{slug}/git/trees",
        method="POST",
        body={"tree": [{"path": "request.tar.gz", "mode": "100644", "type": "blob", "sha": blob["sha"]}]},
    )
    commit = gh_api(
        f"repos/{slug}/git/commits",
        method="POST",
        body={"message": f"ricknotes-drive turn {turn}", "tree": tree["sha"]},
    )
    ref = f"refs/ricknotes-drive/{run_id}"
    if turn > 1:
        try:
            gh_api(
                f"repos/{slug}/git/refs/ricknotes-drive/{run_id}",
                method="PATCH",
                body={"sha": commit["sha"], "force": True},
            )
            return
        except DriveApiError:
            pass
    try:
        gh_api(f"repos/{slug}/git/refs", method="POST", body={"ref": ref, "sha": commit["sha"]})
    except DriveApiError:
        gh_api(
            f"repos/{slug}/git/refs/ricknotes-drive/{run_id}",
            method="PATCH",
            body={"sha": commit["sha"], "force": True},
        )


def wait_for_turn_artifact(slug: str, state: dict[str, Any], turn: int) -> bytes:
    deadline = time.monotonic() + TURN_WAIT_S
    run_id = int(state["run_id"])
    url = state.get("run_url") or f"https://github.com/{slug}/actions/runs/{run_id}"
    while True:
        try:
            art_id = find_artifact(slug, run_id, f"turn-{turn}")
            if art_id is not None:
                return gh_api(f"repos/{slug}/actions/artifacts/{art_id}/zip", raw=True, timeout=gh_download_timeout())
            info = run_status(slug, run_id)
            if info.get("status") == "completed":
                art_id = find_artifact(slug, run_id, f"turn-{turn}")
                if art_id is not None:
                    return gh_api(f"repos/{slug}/actions/artifacts/{art_id}/zip", raw=True, timeout=gh_download_timeout())
                conclusion = info.get("conclusion") or "ended"
                raise DriveApiError(f"no result from turn {turn} (run {conclusion}): {info.get('html_url') or url}")
        except DriveApiError as exc:
            if f"no result from turn {turn}" in str(exc):
                raise
        remaining = deadline - time.monotonic()
        if remaining <= 0:
            raise DriveApiError(f"timed out waiting for turn {turn}: {url}")
        time.sleep(min(poll_interval(), remaining))
