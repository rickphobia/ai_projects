"""The whole app on the agy route: scoring once an hour, nothing charged, and Chats Claude wrote."""

from datetime import timedelta
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

from rss_news.adapters.agy_helper import AgyHelper
from rss_news.adapters.agy_language_model import AgyLanguageModel
from rss_news.config import Settings, load_settings
from rss_news.sources.catalog import StarterFolder, StarterSource
from rss_news.wiring import Wiring
from tests.adapters.fake_agy_helper import refused, running_helper
from tests.scoring.scored_feeds import feed, inbox
from tests.support import (
    OWNER_PASSWORD,
    PREFIX,
    FakeClock,
    FakeFeedFetcher,
    FakeLanguageModel,
    app_env,
    events,
    make_wiring,
)

FEED = "https://news.example/rss"
STARTER = (StarterFolder("World", (StarterSource("World News", FEED),)),)


@pytest.fixture
def settings(tmp_path: Path) -> Settings:
    return load_settings(
        app_env(tmp_path, RSS_NEWS_AI_ROUTE="agy", RSS_NEWS_AGY_SOCKET="/nowhere/agy.sock")
    )


def wire(
    settings: Settings,
    clock: FakeClock,
    fetcher: FakeFeedFetcher,
    model: FakeLanguageModel | AgyLanguageModel,
) -> Wiring:
    return make_wiring(
        settings, clock, feed_fetcher=fetcher, language_model=model, starter_folders=STARTER
    )


def signed_in(wiring: Wiring) -> TestClient:
    client = TestClient(wiring.app)
    client.post(f"{PREFIX}/api/login", json={"password": OWNER_PASSWORD})
    return client


def test_items_are_scored_once_an_hour_and_cost_nothing(settings: Settings) -> None:
    clock, fetcher, model = FakeClock(), FakeFeedFetcher(), FakeLanguageModel()
    wiring = wire(settings, clock, fetcher, model)
    fetcher.answers[FEED] = feed(clock, "First")
    wiring.tick.run()
    fetcher.answers[FEED] = feed(clock, "First", "Second")
    clock.advance(timedelta(minutes=30))
    wiring.tick.run()
    assert [len(call) for call in model.calls] == [1]

    clock.advance(timedelta(minutes=30))
    wiring.tick.run()

    assert [len(call) for call in model.calls] == [1, 1]
    assert [call.cost_usd for call in wiring.ledger.calls()] == [0, 0]


def test_a_round_of_250_items_takes_three_calls(settings: Settings) -> None:
    clock, fetcher, model = FakeClock(), FakeFeedFetcher(), FakeLanguageModel()
    wiring = wire(settings, clock, fetcher, model)
    fetcher.answers[FEED] = feed(clock, *(f"Item {number}" for number in range(250)))

    wiring.tick.run()

    assert [len(call) for call in model.calls] == [100, 100, 50]


def test_no_quota_holds_nothing_against_the_items(settings: Settings) -> None:
    clock, fetcher = FakeClock(), FakeFeedFetcher()
    fetcher.answers[FEED] = feed(clock, "First")
    with running_helper() as helper:
        helper.replies = [refused("no_quota")]
        agy = AgyHelper(socket_path=helper.socket_path, timeout=timedelta(seconds=5))
        wiring = wire(settings, clock, fetcher, AgyLanguageModel(agy))
        wiring.tick.run()
        assert [item["importance"] for item in inbox(signed_in(wiring))] == [None]

    model = FakeLanguageModel()
    wire(settings, clock, fetcher, model).tick.run()

    assert [[item.failed_attempts for item in call] for call in model.calls] == [[0]]


def test_the_owner_reads_a_plain_message_when_there_is_no_quota(settings: Settings) -> None:
    with running_helper() as helper:
        helper.replies = [refused("no_quota")]
        agy = AgyHelper(socket_path=helper.socket_path, timeout=timedelta(seconds=5))
        client = signed_in(wire(settings, FakeClock(), FakeFeedFetcher(), AgyLanguageModel(agy)))
        chat_id = client.post(f"{PREFIX}/api/chats").json()["chat"]["id"]

        answer = client.post(f"{PREFIX}/api/chats/{chat_id}/messages", json={"text": "What's new?"})

    assert events(answer.text)[-1] == (
        "failed",
        {
            "detail": "The Chat couldn't answer: the AI has no quota left right now. "
            "Try again later."
        },
    )
