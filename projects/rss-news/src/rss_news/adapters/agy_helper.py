"""The agy helper: a service on the host that runs one Gemini prompt at a time for the app, over a
Unix socket. One JSON request and one JSON reply per connection."""

import json
import logging
import socket
import threading
import time
from dataclasses import dataclass
from datetime import timedelta
from pathlib import Path
from typing import Any

from rss_news.spending.ledger import AiUsage

logger = logging.getLogger(__name__)

# On top of the request's own time limit: the helper's short wait for a run before this one, and
# the seconds it gives agy to stop.
_REPLY_MARGIN = timedelta(seconds=45)
_NO_QUOTA = "the AI has no quota left right now. Try again later"
_CANT_ANSWER = "the AI can't answer right now. Try again later"


class AgyUnavailable(Exception):
    """No run happened or it didn't finish (no quota, a timeout, no helper), whatever was asked.
    The message is for the owner; the reason is in the log."""


class AgyBadAnswer(Exception):
    """agy answered, but not with JSON that fits the schema."""


@dataclass(frozen=True)
class AgyAnswer:
    # The answer as JSON text, already checked against the schema.
    text: str
    usage: AiUsage


class AgyHelper:
    def __init__(self, *, socket_path: Path, timeout: timedelta) -> None:
        self._socket_path = socket_path
        self._timeout = timeout
        # The helper runs one prompt at a time and soon answers "busy", so the app's own calls
        # wait for each other here: a Chat question asked during scoring is answered after it.
        self._turn = threading.Lock()

    def ask(
        self, operation: str, *, system: str, prompt: str, schema: dict[str, Any], web: bool = False
    ) -> AgyAnswer:
        """Raises AgyUnavailable or AgyBadAnswer."""
        started = time.monotonic()
        request = {
            "operation": operation,
            "system": system,
            "prompt": prompt,
            "schema": schema,
            "timeout_seconds": int(self._timeout.total_seconds()),
            "web": web,
        }
        if not self._turn.acquire(timeout=self._timeout.total_seconds()):
            raise self._unavailable(operation, "busy", "another AI call took too long")
        try:
            reply = self._exchange(request)
        except (OSError, ValueError) as error:
            # No socket, a broken connection, no reply in time, or a reply cut short.
            detail = f"{type(error).__name__}: {error}"
            raise self._unavailable(operation, "no helper", detail) from error
        finally:
            self._turn.release()
        if reply.get("ok") is not True:
            reason, detail = str(reply.get("reason")), str(reply.get("detail"))
            if reason == "bad_answer":
                logger.error("ai call failed", extra=_failure(operation, reason, detail))
                raise AgyBadAnswer("the AI's answer couldn't be used. Try again")
            raise self._unavailable(operation, reason, detail)
        usage = AiUsage(
            model=str(reply.get("model")),
            input_tokens=int(reply.get("input_tokens", 0)),
            output_tokens=int(reply.get("output_tokens", 0)),
            web_searches=int(reply.get("web_searches", 0)),
            duration=timedelta(seconds=time.monotonic() - started),
        )
        return AgyAnswer(json.dumps(reply.get("answer"), ensure_ascii=False), usage)

    def _exchange(self, request: dict[str, Any]) -> dict[str, Any]:
        with socket.socket(socket.AF_UNIX, socket.SOCK_STREAM) as connection:
            connection.settimeout((self._timeout + _REPLY_MARGIN).total_seconds())
            connection.connect(str(self._socket_path))
            connection.sendall(json.dumps(request).encode() + b"\n")
            received = b""
            while chunk := connection.recv(65536):
                received += chunk
        reply = json.loads(received)
        if not isinstance(reply, dict):
            raise ValueError("the reply isn't a JSON object")
        return reply

    def _unavailable(self, operation: str, reason: str, detail: str) -> AgyUnavailable:
        logger.error("ai call failed", extra=_failure(operation, reason, detail))
        return AgyUnavailable(_NO_QUOTA if reason == "no_quota" else _CANT_ANSWER)


def _failure(operation: str, reason: str, detail: str) -> dict[str, str]:
    return {"operation": operation, "reason": reason, "detail": detail}
