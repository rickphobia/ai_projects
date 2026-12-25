"""A stand-in for the agy helper on the host: a real Unix socket with scripted replies."""

import json
import shutil
import socket
import tempfile
import threading
from collections.abc import Iterator
from contextlib import contextmanager
from pathlib import Path
from typing import Any

MODEL = "gemini-helium-high"


def answered(answer: dict[str, Any], *, web_searches: int = 0) -> bytes:
    reply = {
        "ok": True,
        "answer": answer,
        "model": MODEL,
        "duration_ms": 9_000,
        "web_searches": web_searches,
        "input_tokens": 1_200,
        "output_tokens": 90,
    }
    return json.dumps(reply).encode() + b"\n"


def refused(reason: str) -> bytes:
    reply = {"ok": False, "reason": reason, "detail": f"scripted {reason}"}
    return json.dumps(reply).encode() + b"\n"


class FakeAgyHelper:
    def __init__(self, folder: Path) -> None:
        self.socket_path = folder / "agy.sock"
        # What each request is answered with, in turn. Empty bytes hang up without a reply.
        self.replies: list[bytes] = []
        self.requests: list[dict[str, Any]] = []
        self._listener = socket.socket(socket.AF_UNIX, socket.SOCK_STREAM)
        self._listener.bind(str(self.socket_path))
        self._listener.listen()
        self._thread = threading.Thread(target=self._serve, daemon=True)
        self._thread.start()

    def _serve(self) -> None:
        while True:
            try:
                connection, _ = self._listener.accept()
            except OSError:
                return
            with connection, connection.makefile("rb") as sent:
                self.requests.append(json.loads(sent.readline()))
                connection.sendall(self.replies.pop(0))

    def close(self) -> None:
        # Wakes accept(), which closing alone doesn't.
        self._listener.shutdown(socket.SHUT_RDWR)
        self._listener.close()
        self._thread.join(timeout=5)


@contextmanager
def running_helper() -> Iterator[FakeAgyHelper]:
    # Not tmp_path: a Unix socket's path may have at most 107 characters.
    folder = Path(tempfile.mkdtemp(prefix="agy-"))
    helper = FakeAgyHelper(folder)
    try:
        yield helper
    finally:
        helper.close()
        shutil.rmtree(folder)
