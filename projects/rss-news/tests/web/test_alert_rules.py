"""Alert rules through the tick: which scored Items send an Alert, one per Item, quiet hours in
the owner's time zone, and the limits shown in the Alert set-up.

The fake clock starts at 12:00 UTC, which is 20:00 in Kuala Lumpur, the default time zone.
"""

import sqlite3
from datetime import timedelta
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

from rss_news.adapters.sqlite.database import MIGRATIONS, to_db_time
from rss_news.config import Settings, load_settings
from rss_news.spending.ledger import AiUsage, Feature
from rss_news.wiring import Wiring
from tests.scoring.scored_feeds import inbox, titles
from tests.support import (
    OWNER_PASSWORD,
    PREFIX,
    FakeClock,
    FakeFeedFetcher,
    FakePushSender,
    app_env,
    make_wiring,
)
from tests.web.alert_stories import (
    FEED,
    NEXT_FETCH,
    PHONE,
    PUSH,
    STARTER,
    alerts,
    arrive,
    at_local,
    build,
    subscribe,
)


@pytest.fixture
def clock() -> FakeClock:
    return FakeClock()


@pytest.fixture
def fetcher() -> FakeFeedFetcher:
    return FakeFeedFetcher()


@pytest.fixture
def sender() -> FakePushSender:
    return FakePushSender()


@pytest.fixture
def env(tmp_path: Path) -> dict[str, str]:
    return app_env(tmp_path)


@pytest.fixture
def settings(env: dict[str, str]) -> Settings:
    return load_settings(env)


@pytest.fixture
def wiring(
    settings: Settings, clock: FakeClock, fetcher: FakeFeedFetcher, sender: FakePushSender
) -> Wiring:
    return build(settings, clock, fetcher, sender)


@pytest.fixture
def client(wiring: Wiring) -> TestClient:
    client = TestClient(wiring.app)
    assert client.post(f"{PREFIX}/api/login", json={"password": OWNER_PASSWORD}).status_code == 204
    return client


@pytest.fixture
def phone_on(client: TestClient) -> None:
    keys = {"p256dh": "BPhoneKey", "auth": "a"}
    response = client.post(f"{PUSH}/subscriptions", json={"endpoint": PHONE, "keys": keys})
    assert response.status_code == 204


@pytest.fixture
def watching_nvda(client: TestClient) -> None:
    response = client.post(f"{PREFIX}/api/stocks/watchlist", json={"ticker": "NVDA"})
    assert response.status_code < 300


@pytest.mark.usefixtures("phone_on", "watching_nvda")
def test_important_stock_news_and_items_with_importance_5_send_an_alert(
    client: TestClient,
    wiring: Wiring,
    clock: FakeClock,
    fetcher: FakeFeedFetcher,
    sender: FakePushSender,
) -> None:
    arrive(wiring, clock, fetcher, "Story 3 Nvidia earnings", "Story 5 war", "Story 4 rates")

    sent = alerts(sender)
    by_title = {item["title"]: item["id"] for item in inbox(client)}
    assert sorted(alert.item_id for alert in sent if alert.item_id is not None) == sorted(
        [by_title["Story 3 Nvidia earnings"], by_title["Story 5 war"]]
    )
    stock_alert = next(
        alert for alert in sent if alert.item_id == by_title["Story 3 Nvidia earnings"]
    )
    assert stock_alert.title == "NVDA: Story 3 Nvidia earnings"
    assert stock_alert.body == "Summary of Story 3 Nvidia earnings"


@pytest.mark.usefixtures("phone_on", "watching_nvda")
def test_an_item_matching_both_rules_sends_one_alert_and_only_once(
    wiring: Wiring, clock: FakeClock, fetcher: FakeFeedFetcher, sender: FakePushSender
) -> None:
    arrive(wiring, clock, fetcher, "Story 5 Nvidia halted")
    clock.advance(NEXT_FETCH)
    wiring.tick.run()

    assert [alert.title for alert in alerts(sender)] == ["NVDA: Story 5 Nvidia halted"]


@pytest.mark.usefixtures("phone_on")
def test_alerts_blocked_by_quiet_hours_are_dropped_but_the_item_stays_in_the_inbox(
    client: TestClient,
    wiring: Wiring,
    clock: FakeClock,
    fetcher: FakeFeedFetcher,
    sender: FakePushSender,
) -> None:
    at_local(clock, 23, 30)
    arrive(wiring, clock, fetcher, "Story 5 night news")
    at_local(clock, 7, 0, day=13)
    arrive(wiring, clock, fetcher, "Story 5 morning news", "Story 5 night news")

    assert [alert.title for alert in alerts(sender)] == ["Story 5 morning news"]
    assert "Story 5 night news" in titles(inbox(client))


@pytest.mark.usefixtures("phone_on")
def test_quiet_hours_end_at_their_end_time_not_before(
    wiring: Wiring, clock: FakeClock, fetcher: FakeFeedFetcher, sender: FakePushSender
) -> None:
    at_local(clock, 6, 59, day=13)
    arrive(wiring, clock, fetcher, "Story 5 just before seven")

    assert alerts(sender) == []


@pytest.mark.usefixtures("phone_on", "watching_nvda")
def test_stock_alerts_start_at_importance_three(
    wiring: Wiring,
    settings: Settings,
    clock: FakeClock,
    fetcher: FakeFeedFetcher,
    sender: FakePushSender,
) -> None:
    arrive(wiring, clock, fetcher, "Story 2 Nvidia mention", "Story 3 Nvidia results")

    assert [alert.title for alert in alerts(sender)] == ["NVDA: Story 3 Nvidia results"]
    with sqlite3.connect(settings.database_path) as connection:
        assert connection.execute(
            "SELECT alert FROM items WHERE title = 'Story 2 Nvidia mention'"
        ).fetchone() == ("no_rule",)


def test_alerts_keep_working_at_the_spending_limit(
    tmp_path: Path, clock: FakeClock, fetcher: FakeFeedFetcher, sender: FakePushSender
) -> None:
    wiring = build(
        load_settings(app_env(tmp_path, RSS_NEWS_MONTHLY_LIMIT_USD="1")), clock, fetcher, sender
    )
    subscribe(wiring)
    wiring.ledger.record(
        Feature.BRIEFINGS,
        AiUsage("claude-opus-5-5", 1_000_000, 0, 0, timedelta(seconds=1)),
    )

    arrive(wiring, clock, fetcher, "Story 5 big news")

    assert [alert.title for alert in alerts(sender)] == ["Story 5 big news"]


def test_without_a_vapid_key_the_tick_still_succeeds(
    settings: Settings, clock: FakeClock, fetcher: FakeFeedFetcher
) -> None:
    wiring = make_wiring(
        settings, clock, feed_fetcher=fetcher, alerts_off=True, starter_folders=STARTER
    )
    arrive(wiring, clock, fetcher, "Story 5 big news")

    assert wiring.tick.last_success() == clock.now()


def test_items_scored_before_alert_rules_existed_send_no_alert(
    settings: Settings, clock: FakeClock, fetcher: FakeFeedFetcher, sender: FakePushSender
) -> None:
    before_alert_rules = MIGRATIONS.index(next(m for m in MIGRATIONS if "items_alert" in m))
    now = to_db_time(clock.now())
    with sqlite3.connect(settings.database_path) as connection:
        connection.executescript(
            "".join(MIGRATIONS[:before_alert_rules])
            + f"PRAGMA user_version = {before_alert_rules};"
        )
        connection.execute("INSERT INTO folders (id, name, position) VALUES (1, 'News', 0)")
        connection.execute(
            "INSERT INTO sources (id, folder_id, name, url) VALUES (1, 1, 'News', ?)", (FEED,)
        )
        connection.execute(
            "INSERT INTO items (source_id, title, url, clean_url, excerpt, published_at, "
            "fetched_at, importance, summary, scored_at) "
            "VALUES (1, 'Story 5 old', 'https://news.example/old', 'https://news.example/old', "
            "'', ?, ?, 5, 'Old summary', ?)",
            (now, now, now),
        )

    wiring = build(settings, clock, fetcher, sender)
    subscribe(wiring)
    arrive(wiring, clock, fetcher, "Story 5 new")

    assert [alert.title for alert in alerts(sender)] == ["Story 5 new"]


def test_the_setup_shows_the_quiet_hours_and_the_daily_cap(client: TestClient) -> None:
    setup = client.get(PUSH).json()

    assert setup["quiet_hours"] == {"start": "23:00", "end": "07:00"}
    assert setup["daily_cap"] == 10
