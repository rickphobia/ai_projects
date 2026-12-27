"""Every setting rss-news reads, loaded from the environment and validated once at startup."""

from collections.abc import Mapping
from dataclasses import dataclass, field
from datetime import timedelta
from decimal import Decimal
from pathlib import Path
from typing import Literal, cast
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError

from rss_news.alerts.rules import QuietHours
from rss_news.alerts.vapid_keys import VapidKey
from rss_news.auth.passwords import InvalidPasswordHash, PasswordHash, parse_password_hash
from rss_news.setting_formats import (
    ConfigError as ConfigError,
)
from rss_news.setting_formats import (
    model_prices,
    non_blank,
    priced_model,
    quiet_hours,
    usd,
    vapid_key,
    vapid_subject,
)
from rss_news.spending.ledger import ModelPrice

LOG_LEVELS = ("DEBUG", "INFO", "WARNING", "ERROR")
EFFORTS = ("low", "medium", "high")
type Effort = Literal["low", "medium", "high"]
type AiRoute = Literal["anthropic", "agy"]
_MIN_SESSION_SECRET_LENGTH = 32


@dataclass(frozen=True)
class NewsletterMailbox:
    imap_host: str
    address: str
    app_password: str = field(repr=False)


@dataclass(frozen=True)
class Settings:
    log_level: str
    host: str
    port: int
    # The public path prefix the host nginx serves the app under.
    root_path: str
    database_path: Path
    # The built PWA (index.html and its assets), served under the path prefix.
    pwa_dir: Path
    # The owner's time zone: windows like "last 24 hours" and shown times use it.
    timezone: ZoneInfo
    password_hash: PasswordHash = field(repr=False)
    session_secret: bytes = field(repr=False)
    session_lifetime: timedelta
    # Off only for local runs over plain http; the public site is https.
    secure_cookies: bool
    login_max_failures: int
    login_lockout: timedelta
    # How long after a successful fetch a Source is due again.
    fetch_interval: timedelta
    # Reddit refused most anonymous feed requests 10 seconds apart; 60 gets them all through.
    reddit_gap: timedelta
    reddit_interval: timedelta
    # Failing Sources back off by doubling their interval, up to this.
    fetch_max_backoff: timedelta
    fetch_timeout: timedelta
    # Sent with every feed request, so site owners can see who is asking.
    user_agent: str
    # Items that arrived longer ago than this are deleted.
    item_max_age: timedelta
    # Who does the AI jobs: the Anthropic API, or Gemini through the agy helper on the host.
    ai_route: AiRoute
    # The helper's Unix socket; None on the anthropic route.
    agy_socket: Path | None
    # One agy run with its retry; an agy run is slower than an API call.
    agy_timeout: timedelta
    # Blank on the agy route, which needs no key.
    anthropic_api_key: str = field(repr=False)
    anthropic_timeout: timedelta
    # Tries per AI call, the first included; network errors, 429 and 5xx are tried again.
    anthropic_max_attempts: int
    scoring_model: str
    # Items per scoring call; a call's prompt also stays under the token limit below.
    scoring_batch_size: int
    # Haiku costs 5x more for prompts over 100K tokens, so scoring calls stay under this.
    scoring_prompt_token_limit: int
    # Time between scoring rounds; zero scores on every tick.
    scoring_interval: timedelta
    briefing_model: str
    # How hard the Briefing model thinks; low keeps a Briefing at a few tens of cents.
    briefing_effort: Effort
    # Most estimated prompt tokens per Briefing section call.
    briefing_token_budget: int
    # 7 and 30 day Briefings only read Items with at least this Importance.
    briefing_importance_cutoff: int
    chat_model: str
    # How hard the Chat model thinks; low keeps a question at a few cents.
    chat_effort: Effort
    # Past this many prompt tokens the API summarises a Chat's older turns (compaction).
    chat_compaction_tokens: int
    # Defines selected words; a cheap model is plenty for a sentence or two.
    dictionary_model: str
    # Explains one Item in plain words; a cheap model is plenty for a short summary.
    simple_summary_model: str
    # USD per million input and output tokens, by model name. Every configured model needs one.
    model_prices: Mapping[str, ModelPrice]
    web_search_price_usd: Decimal
    # At 80% the app warns; at 100% Briefings stop, while scoring keeps running.
    monthly_limit_usd: Decimal
    # Signs Web Push messages. None leaves Alerts off; the rest of the app works without it.
    vapid_key: VapidKey | None = field(repr=False)
    # Who push services contact about our messages: a mailto: or https: URL.
    vapid_subject: str
    # No Alerts in these hours, in the owner's time zone; they're dropped, not sent later.
    alert_quiet_hours: QuietHours
    # Most Alerts a day for stock news of Importance 3 or 4, from midnight in the owner's time zone.
    alert_daily_cap: int
    # The newsletter Gmail inbox. None leaves newsletters off; the rest of the app works.
    newsletter_mailbox: NewsletterMailbox | None


def load_settings(environ: Mapping[str, str]) -> Settings:
    """Build Settings from `environ`, raising ConfigError that names the first bad variable."""
    prices = model_prices(environ, "RSS_NEWS_MODEL_PRICES", default=DEFAULT_MODEL_PRICES)
    route = _ai_route(environ, "RSS_NEWS_AI_ROUTE")
    on_agy = route == "agy"
    return Settings(
        log_level=_log_level(environ, "RSS_NEWS_LOG_LEVEL", default="INFO"),
        host=non_blank(environ, "RSS_NEWS_HOST", default="127.0.0.1"),
        port=_port(environ, "RSS_NEWS_PORT", default=8000),
        root_path=_root_path(environ, "RSS_NEWS_ROOT_PATH", default="/ai-projects/rss-news"),
        database_path=Path(
            non_blank(environ, "RSS_NEWS_DATABASE_PATH", default="data/rss-news.sqlite3")
        ),
        pwa_dir=_pwa_dir(environ, "RSS_NEWS_PWA_DIR", default="pwa/dist"),
        timezone=_timezone(environ, "RSS_NEWS_TIMEZONE", default="Asia/Kuala_Lumpur"),
        password_hash=_password_hash(environ, "RSS_NEWS_PASSWORD_HASH"),
        session_secret=_session_secret(environ, "RSS_NEWS_SESSION_SECRET"),
        session_lifetime=timedelta(
            days=_positive_int(environ, "RSS_NEWS_SESSION_DAYS", default=60)
        ),
        secure_cookies=_boolean(environ, "RSS_NEWS_SECURE_COOKIES", default=True),
        login_max_failures=_positive_int(environ, "RSS_NEWS_LOGIN_MAX_FAILURES", default=5),
        login_lockout=timedelta(
            minutes=_positive_int(environ, "RSS_NEWS_LOGIN_LOCKOUT_MINUTES", default=15)
        ),
        fetch_interval=timedelta(
            minutes=_positive_int(environ, "RSS_NEWS_FETCH_INTERVAL_MINUTES", default=15)
        ),
        reddit_gap=timedelta(
            seconds=_positive_int(environ, "RSS_NEWS_REDDIT_GAP_SECONDS", default=60)
        ),
        reddit_interval=timedelta(
            minutes=_positive_int(environ, "RSS_NEWS_REDDIT_INTERVAL_MINUTES", default=60)
        ),
        fetch_max_backoff=timedelta(
            hours=_positive_int(environ, "RSS_NEWS_FETCH_MAX_BACKOFF_HOURS", default=24)
        ),
        fetch_timeout=timedelta(
            seconds=_positive_int(environ, "RSS_NEWS_FETCH_TIMEOUT_SECONDS", default=20)
        ),
        user_agent=non_blank(
            environ,
            "RSS_NEWS_USER_AGENT",
            default="rss-news/0.1 (+https://rickphobia.com/ai-projects/rss-news/)",
        ),
        item_max_age=timedelta(
            days=_positive_int(environ, "RSS_NEWS_ITEM_MAX_AGE_DAYS", default=90)
        ),
        ai_route=route,
        agy_socket=Path(_required(environ, "RSS_NEWS_AGY_SOCKET")) if on_agy else None,
        agy_timeout=timedelta(
            seconds=_positive_int(environ, "RSS_NEWS_AGY_TIMEOUT_SECONDS", default=300)
        ),
        anthropic_api_key="" if on_agy else _required(environ, "RSS_NEWS_ANTHROPIC_API_KEY"),
        anthropic_timeout=timedelta(
            seconds=_positive_int(environ, "RSS_NEWS_ANTHROPIC_TIMEOUT_SECONDS", default=120)
        ),
        anthropic_max_attempts=_positive_int(environ, "RSS_NEWS_ANTHROPIC_MAX_ATTEMPTS", default=4),
        scoring_model=priced_model(
            environ, "RSS_NEWS_SCORING_MODEL", default="claude-haiku-5-5", prices=prices
        ),
        scoring_batch_size=_positive_int(environ, "RSS_NEWS_SCORING_BATCH_SIZE", default=100),
        scoring_prompt_token_limit=_positive_int(
            environ, "RSS_NEWS_SCORING_PROMPT_TOKEN_LIMIT", default=90_000
        ),
        scoring_interval=timedelta(
            minutes=_whole_number(
                environ, "RSS_NEWS_SCORING_INTERVAL_MINUTES", default=60 if on_agy else 0, least=0
            )
        ),
        briefing_model=priced_model(
            environ, "RSS_NEWS_BRIEFING_MODEL", default="claude-opus-5-5", prices=prices
        ),
        briefing_effort=_effort(environ, "RSS_NEWS_BRIEFING_EFFORT", default="low"),
        briefing_token_budget=_positive_int(
            environ, "RSS_NEWS_BRIEFING_TOKEN_BUDGET", default=40_000
        ),
        briefing_importance_cutoff=_importance(
            environ, "RSS_NEWS_BRIEFING_IMPORTANCE_CUTOFF", default=3
        ),
        chat_model=priced_model(
            environ, "RSS_NEWS_CHAT_MODEL", default="claude-opus-5-5", prices=prices
        ),
        chat_effort=_effort(environ, "RSS_NEWS_CHAT_EFFORT", default="low"),
        chat_compaction_tokens=_positive_int(
            environ, "RSS_NEWS_CHAT_COMPACTION_TOKENS", default=70_000
        ),
        dictionary_model=priced_model(
            environ, "RSS_NEWS_DICTIONARY_MODEL", default="claude-haiku-5-5", prices=prices
        ),
        simple_summary_model=priced_model(
            environ,
            "RSS_NEWS_SIMPLE_SUMMARY_MODEL",
            default="claude-haiku-5-5",
            prices=prices,
        ),
        model_prices=prices,
        web_search_price_usd=usd(environ, "RSS_NEWS_WEB_SEARCH_PRICE_USD", default="0.01"),
        monthly_limit_usd=usd(environ, "RSS_NEWS_MONTHLY_LIMIT_USD", default="100"),
        vapid_key=vapid_key(environ, "RSS_NEWS_VAPID_PRIVATE_KEY"),
        vapid_subject=vapid_subject(
            environ,
            "RSS_NEWS_VAPID_SUBJECT",
            default="https://rickphobia.com",
        ),
        alert_quiet_hours=quiet_hours(environ, "RSS_NEWS_ALERT_QUIET_HOURS", default="23:00-07:00"),
        alert_daily_cap=_positive_int(environ, "RSS_NEWS_ALERT_DAILY_CAP", default=10),
        newsletter_mailbox=_newsletter_mailbox(environ),
    )


def _newsletter_mailbox(environ: Mapping[str, str]) -> NewsletterMailbox | None:
    address = environ.get("RSS_NEWS_NEWSLETTER_ADDRESS", "").strip()
    # Gmail shows app passwords in groups of four; the spaces aren't part of it.
    app_password = "".join(environ.get("RSS_NEWS_NEWSLETTER_APP_PASSWORD", "").split())
    if not address and not app_password:
        return None
    if not address or not app_password:
        raise ConfigError(
            "RSS_NEWS_NEWSLETTER_ADDRESS and RSS_NEWS_NEWSLETTER_APP_PASSWORD go together: "
            "set both for newsletters, or neither"
        )
    return NewsletterMailbox(
        imap_host=non_blank(environ, "RSS_NEWS_NEWSLETTER_IMAP_HOST", default="imap.gmail.com"),
        address=address,
        app_password=app_password,
    )


# From the API price list as cached on 2026-10-06: input/output USD per million tokens.
DEFAULT_MODEL_PRICES = "claude-haiku-5-5=0.10/0.50,claude-sonnet-5-5=2/10,claude-opus-5-5=4/20"


def _required(environ: Mapping[str, str], name: str) -> str:
    value = environ.get(name, "").strip()
    if not value:
        raise ConfigError(f"{name} is required (see .env.example)")
    return value


def _log_level(environ: Mapping[str, str], name: str, *, default: str) -> str:
    value = environ.get(name, default).strip().upper()
    if value not in LOG_LEVELS:
        raise ConfigError(f"{name} must be one of {', '.join(LOG_LEVELS)}, got {value!r}")
    return value


def _effort(environ: Mapping[str, str], name: str, *, default: Effort) -> Effort:
    value = environ.get(name, default).strip().lower()
    if value not in EFFORTS:
        raise ConfigError(f"{name} must be one of {', '.join(EFFORTS)}, got {value!r}")
    return cast(Effort, value)


def _ai_route(environ: Mapping[str, str], name: str) -> AiRoute:
    value = environ.get(name, "anthropic").strip().lower()
    if value not in ("anthropic", "agy"):
        raise ConfigError(f"{name} must be anthropic or agy, got {value!r}")
    return cast(AiRoute, value)


def _positive_int(environ: Mapping[str, str], name: str, *, default: int) -> int:
    return _whole_number(environ, name, default=default, least=1)


def _whole_number(environ: Mapping[str, str], name: str, *, default: int, least: int) -> int:
    raw = environ.get(name, str(default)).strip()
    try:
        number = int(raw)
    except ValueError:
        raise ConfigError(f"{name} must be a whole number, got {raw!r}") from None
    if number < least:
        raise ConfigError(f"{name} must be at least {least}, got {number}")
    return number


def _importance(environ: Mapping[str, str], name: str, *, default: int) -> int:
    number = _positive_int(environ, name, default=default)
    if number > 5:
        raise ConfigError(f"{name} must be an Importance from 1 to 5, got {number}")
    return number


def _boolean(environ: Mapping[str, str], name: str, *, default: bool) -> bool:
    raw = environ.get(name, "true" if default else "false").strip().lower()
    if raw not in ("true", "false"):
        raise ConfigError(f"{name} must be true or false, got {raw!r}")
    return raw == "true"


def _password_hash(environ: Mapping[str, str], name: str) -> PasswordHash:
    try:
        return parse_password_hash(_required(environ, name))
    except InvalidPasswordHash as error:
        # The message describes the format only; the value itself stays out of logs.
        raise ConfigError(f"{name} is not a hash from `rss-news hash-password`: {error}") from None


def _session_secret(environ: Mapping[str, str], name: str) -> bytes:
    value = _required(environ, name)
    if len(value) < _MIN_SESSION_SECRET_LENGTH:
        raise ConfigError(
            f"{name} must be at least {_MIN_SESSION_SECRET_LENGTH} characters "
            "(make one with `openssl rand -hex 32`)"
        )
    return value.encode()


def _port(environ: Mapping[str, str], name: str, *, default: int) -> int:
    raw = environ.get(name, str(default)).strip()
    try:
        port = int(raw)
    except ValueError:
        raise ConfigError(f"{name} must be a whole number, got {raw!r}") from None
    if not 1 <= port <= 65535:
        raise ConfigError(f"{name} must be between 1 and 65535, got {port}")
    return port


def _root_path(environ: Mapping[str, str], name: str, *, default: str) -> str:
    value = environ.get(name, default).strip()
    if not value.startswith("/"):
        raise ConfigError(f"{name} must start with '/', got {value!r}")
    return value.rstrip("/")


def _pwa_dir(environ: Mapping[str, str], name: str, *, default: str) -> Path:
    path = Path(non_blank(environ, name, default=default))
    if not (path / "index.html").is_file():
        raise ConfigError(
            f"{name} must be a folder with the built PWA's index.html, but {path}/index.html "
            "is missing (run `npm run build` in pwa/)"
        )
    return path


def _timezone(environ: Mapping[str, str], name: str, *, default: str) -> ZoneInfo:
    value = non_blank(environ, name, default=default)
    try:
        return ZoneInfo(value)
    except (ZoneInfoNotFoundError, ValueError):
        raise ConfigError(
            f"{name} must be an IANA time zone name like Asia/Kuala_Lumpur, got {value!r}"
        ) from None
