"""Which settings each AI route needs."""

from datetime import timedelta
from pathlib import Path

import pytest

from rss_news.config import ConfigError, load_settings
from tests.support import OWNER_PASSWORD_HASH, SESSION_SECRET, fake_pwa_build


@pytest.fixture
def pwa_dir(tmp_path: Path) -> Path:
    return fake_pwa_build(tmp_path / "pwa")


def on_agy(pwa_dir: Path, **more: str) -> dict[str, str]:
    return {
        "RSS_NEWS_PWA_DIR": str(pwa_dir),
        "RSS_NEWS_PASSWORD_HASH": OWNER_PASSWORD_HASH,
        "RSS_NEWS_SESSION_SECRET": SESSION_SECRET,
        "RSS_NEWS_AI_ROUTE": "agy",
        **more,
    }


def test_the_agy_route_needs_its_socket_and_no_anthropic_key(pwa_dir: Path) -> None:
    settings = load_settings(on_agy(pwa_dir, RSS_NEWS_AGY_SOCKET="/run/agy/agy.sock"))

    assert (settings.ai_route, settings.agy_socket) == ("agy", Path("/run/agy/agy.sock"))
    assert settings.anthropic_api_key == ""
    assert settings.scoring_interval == timedelta(hours=1)
    with pytest.raises(ConfigError, match="RSS_NEWS_AGY_SOCKET is required"):
        load_settings(on_agy(pwa_dir))


def test_the_anthropic_route_needs_its_key(pwa_dir: Path) -> None:
    env = {**on_agy(pwa_dir), "RSS_NEWS_AI_ROUTE": "anthropic"}

    with pytest.raises(ConfigError, match="RSS_NEWS_ANTHROPIC_API_KEY is required"):
        load_settings(env)


def test_an_unknown_ai_route_is_refused(pwa_dir: Path) -> None:
    with pytest.raises(ConfigError, match="RSS_NEWS_AI_ROUTE must be anthropic or agy"):
        load_settings({**on_agy(pwa_dir), "RSS_NEWS_AI_ROUTE": "gemini"})
