"""What an error from the Anthropic Messages API means: whether to try again, how long to wait,
and whether this request caused it."""

import random

import anthropic

_MAX_RETRY_DELAY_SECONDS = 60.0
# The API reports an empty credit balance as a 400 "invalid_request_error", the same as a bad
# request; only its message tells them apart.
_NO_CREDIT = "Your credit balance is too low"


def is_retryable(error: anthropic.APIConnectionError | anthropic.APIStatusError) -> bool:
    if isinstance(error, anthropic.APIConnectionError):
        return True  # includes timeouts
    return error.status_code in (408, 409, 429) or error.status_code >= 500


def is_about_the_request(
    error: anthropic.APIConnectionError | anthropic.APIStatusError,
) -> bool:
    """True for errors this request's content caused (400, 413, 422); auth, a missing model, an
    empty credit balance, rate limits, outages and network errors would fail any request."""
    if not isinstance(error, anthropic.APIStatusError):
        return False
    return error.status_code in (400, 413, 422) and _NO_CREDIT not in str(error.message)


def retry_delay(error: Exception, attempt: int) -> float:
    delay = 2.0 ** (attempt - 1) + random.uniform(0, 1)
    if isinstance(error, anthropic.APIStatusError):
        retry_after = error.response.headers.get("retry-after", "")
        if retry_after.replace(".", "", 1).isdigit():
            delay = max(delay, float(retry_after))
    return min(delay, _MAX_RETRY_DELAY_SECONDS)


def detail(error: Exception) -> str:
    if isinstance(error, anthropic.APIStatusError):
        return f"HTTP {error.status_code} ({error.request_id}): {error.message}"
    return f"{type(error).__name__}: {error}"
