"""The daily cap on Alerts: only stock news of Importance 3 or 4 uses it, counted from midnight in
the owner's time zone.

The fake clock starts at 12:00 UTC, which is 20:00 in Kuala Lumpur, the default time zone.
"""

from pathlib import Path

import pytest

from rss_news.config import load_settings
from tests.support import (
    FakeClock,
    FakeFeedFetcher,
    FakePushSender,
    app_env,
)
from tests.web.alert_stories import (
    NEXT_FETCH,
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


def test_importance_five_bypasses_a_full_stock_cap(
    tmp_path: Path, clock: FakeClock, fetcher: FakeFeedFetcher, sender: FakePushSender
) -> None:
    wiring = build(
        load_settings(app_env(tmp_path, RSS_NEWS_ALERT_DAILY_CAP="1")), clock, fetcher, sender
    )
    wiring.stocks.watch("NVDA")
    subscribe(wiring)
    arrive(wiring, clock, fetcher, "Story 3 Nvidia results")
    clock.advance(NEXT_FETCH)
    arrive(wiring, clock, fetcher, "Story 5 war", "Story 5 Nvidia halted")

    assert sorted(alert.title for alert in alerts(sender)) == [
        "NVDA: Story 3 Nvidia results",
        "NVDA: Story 5 Nvidia halted",
        "Story 5 war",
    ]


def test_importance_five_leaves_the_full_stock_cap_across_ticks(
    tmp_path: Path, clock: FakeClock, fetcher: FakeFeedFetcher, sender: FakePushSender
) -> None:
    wiring = build(
        load_settings(app_env(tmp_path, RSS_NEWS_ALERT_DAILY_CAP="2")), clock, fetcher, sender
    )
    wiring.stocks.watch("NVDA")
    subscribe(wiring)
    arrive(wiring, clock, fetcher, "Story 5 war", "Story 5 Nvidia halted")
    clock.advance(NEXT_FETCH)
    arrive(wiring, clock, fetcher, "Story 5 rates", "Story 3 Nvidia one", "Story 4 Nvidia two")

    assert sorted(alert.title for alert in alerts(sender)) == [
        "NVDA: Story 3 Nvidia one",
        "NVDA: Story 4 Nvidia two",
        "NVDA: Story 5 Nvidia halted",
        "Story 5 rates",
        "Story 5 war",
    ]


def test_alerts_past_the_daily_cap_are_dropped(
    tmp_path: Path, clock: FakeClock, fetcher: FakeFeedFetcher, sender: FakePushSender
) -> None:
    wiring = build(
        load_settings(app_env(tmp_path, RSS_NEWS_ALERT_DAILY_CAP="2")), clock, fetcher, sender
    )
    wiring.stocks.watch("NVDA")
    subscribe(wiring)
    arrive(
        wiring, clock, fetcher, "Story 4 Nvidia one", "Story 4 Nvidia two", "Story 4 Nvidia three"
    )
    clock.advance(NEXT_FETCH)
    arrive(wiring, clock, fetcher, "Story 4 Nvidia four")
    clock.advance(NEXT_FETCH)
    wiring.tick.run()

    assert len(alerts(sender)) == 2


def test_the_daily_cap_starts_again_at_midnight_in_the_owners_time_zone(
    tmp_path: Path, clock: FakeClock, fetcher: FakeFeedFetcher, sender: FakePushSender
) -> None:
    wiring = build(
        load_settings(
            app_env(
                tmp_path,
                RSS_NEWS_ALERT_DAILY_CAP="1",
                RSS_NEWS_ALERT_QUIET_HOURS="03:00-04:00",
                RSS_NEWS_FETCH_INTERVAL_MINUTES="5",
            )
        ),
        clock,
        fetcher,
        sender,
    )
    wiring.stocks.watch("NVDA")
    subscribe(wiring)
    at_local(clock, 23, 50)
    arrive(wiring, clock, fetcher, "Story 4 Nvidia late")
    # 23:59 local is still the same day there, though UTC moved on long ago.
    at_local(clock, 23, 59)
    arrive(wiring, clock, fetcher, "Story 4 Nvidia later", "Story 4 Nvidia late")
    at_local(clock, 0, 10, day=13)
    arrive(
        wiring,
        clock,
        fetcher,
        "Story 4 Nvidia new day",
        "Story 4 Nvidia later",
        "Story 4 Nvidia late",
    )

    assert [alert.title for alert in alerts(sender)] == [
        "NVDA: Story 4 Nvidia late",
        "NVDA: Story 4 Nvidia new day",
    ]


def test_without_a_phone_nothing_is_sent_and_the_cap_is_not_used_up(
    tmp_path: Path, clock: FakeClock, fetcher: FakeFeedFetcher, sender: FakePushSender
) -> None:
    wiring = build(
        load_settings(app_env(tmp_path, RSS_NEWS_ALERT_DAILY_CAP="1")), clock, fetcher, sender
    )
    wiring.stocks.watch("NVDA")
    arrive(wiring, clock, fetcher, "Story 4 Nvidia nobody listening")
    subscribe(wiring)
    clock.advance(NEXT_FETCH)
    arrive(wiring, clock, fetcher, "Story 4 Nvidia phone on", "Story 4 Nvidia nobody listening")

    assert [alert.title for alert in alerts(sender)] == ["NVDA: Story 4 Nvidia phone on"]
