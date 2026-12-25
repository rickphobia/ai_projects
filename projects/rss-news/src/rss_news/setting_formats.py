"""Settings with a format of their own, each read from the environment and checked: model prices,
USD amounts, quiet hours and the keys that sign Alerts."""

import re
from collections.abc import Mapping
from datetime import time
from decimal import Decimal, InvalidOperation

from rss_news.alerts.rules import QuietHours
from rss_news.alerts.vapid_keys import InvalidVapidKey, VapidKey, parse_vapid_private_key
from rss_news.spending.ledger import ModelPrice


class ConfigError(Exception):
    """A setting is missing or has a value rss-news can't use."""


def non_blank(environ: Mapping[str, str], name: str, *, default: str) -> str:
    value = environ.get(name, default).strip()
    if not value:
        raise ConfigError(f"{name} must not be blank")
    return value


_QUIET_HOURS = re.compile(r"(\d{2}):(\d{2})-(\d{2}):(\d{2})")


def quiet_hours(environ: Mapping[str, str], name: str, *, default: str) -> QuietHours:
    value = non_blank(environ, name, default=default)
    match = _QUIET_HOURS.fullmatch(value)
    try:
        if match is None:
            raise ValueError(value)
        start_hour, start_minute, end_hour, end_minute = (int(part) for part in match.groups())
        return QuietHours(time(start_hour, start_minute), time(end_hour, end_minute))
    except ValueError:
        raise ConfigError(
            f"{name} must be two 24-hour times like 23:00-07:00, got {value!r}"
        ) from None


def model_prices(environ: Mapping[str, str], name: str, *, default: str) -> dict[str, ModelPrice]:
    raw = non_blank(environ, name, default=default)
    prices: dict[str, ModelPrice] = {}
    for entry in raw.split(","):
        model, _, price = entry.strip().partition("=")
        input_price, _, output_price = price.partition("/")
        try:
            parsed = ModelPrice(Decimal(input_price), Decimal(output_price))
        except InvalidOperation:
            parsed = None
        if not model or parsed is None or not parsed.is_valid():
            raise ConfigError(
                f"{name} must look like 'model=input/output,...' in USD per million tokens, "
                f"got {entry.strip()!r}"
            )
        prices[model] = parsed
    return prices


def priced_model(
    environ: Mapping[str, str], name: str, *, default: str, prices: Mapping[str, ModelPrice]
) -> str:
    model = non_blank(environ, name, default=default)
    if model not in prices:
        raise ConfigError(
            f"{name} is {model!r}, which has no price in RSS_NEWS_MODEL_PRICES; add one"
        )
    return model


def usd(environ: Mapping[str, str], name: str, *, default: str) -> Decimal:
    raw = environ.get(name, default).strip()
    try:
        amount = Decimal(raw)
    except InvalidOperation:
        raise ConfigError(f"{name} must be an amount in USD like 0.01, got {raw!r}") from None
    if not amount.is_finite() or amount < 0:
        raise ConfigError(f"{name} must be zero or more, got {raw!r}")
    return amount


def vapid_key(environ: Mapping[str, str], name: str) -> VapidKey | None:
    value = environ.get(name, "").strip()
    if not value:
        return None
    try:
        return parse_vapid_private_key(value)
    except InvalidVapidKey as error:
        # The message describes the format only; the key itself stays out of logs.
        raise ConfigError(f"{name} is not a key from `rss-news vapid-key`: {error}") from None


# The forms pywebpush accepts as the VAPID `sub` claim; it refuses to sign anything else, so a
# wrong subject would fail every send rather than here at startup.
_VAPID_MAILTO = re.compile(r"mailto:[^@\s]+@[\w-]+(\.[\w-]+)+", re.IGNORECASE)
_VAPID_HTTPS = re.compile(r"https://[\w-]+(\.[\w-]+)+", re.IGNORECASE)


def vapid_subject(environ: Mapping[str, str], name: str, *, default: str) -> str:
    value = non_blank(environ, name, default=default)
    if _VAPID_MAILTO.fullmatch(value) or _VAPID_HTTPS.fullmatch(value):
        return value
    if value.lower().startswith("https://"):
        raise ConfigError(f"{name} must be just the site, with no path or port, got {value!r}")
    raise ConfigError(
        f"{name} must be a mailto: address or an https:// site like https://example.com, "
        f"got {value!r}"
    )
