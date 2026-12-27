"""Stories for the Alert rule tests: a feed whose titles carry their Importance, and the Alerts
they send."""

from collections.abc import Sequence
from datetime import UTC, datetime, timedelta
from email.utils import format_datetime

from fastapi.testclient import TestClient

from rss_news.alerts.push import Alert
from rss_news.config import Settings
from rss_news.scoring.item_scoring import ItemScore, ScoringResult, UnscoredItem
from rss_news.sources.catalog import StarterFolder, StarterSource
from rss_news.sources.fetching import Fetched
from rss_news.wiring import Wiring
from tests.support import (
    OWNER_PASSWORD,
    PREFIX,
    FakeClock,
    FakeFeedFetcher,
    FakeLanguageModel,
    FakePushSender,
    make_wiring,
)

PUSH = f"{PREFIX}/api/push"
FEED = "https://news.example/rss"
PHONE = "https://fcm.googleapis.com/fcm/send/phone-token"
STARTER = (StarterFolder("News", (StarterSource("News", FEED),)),)
# Long enough for the feed to be due again.
NEXT_FETCH = timedelta(minutes=16)


def score_by_title(items: Sequence[UnscoredItem]) -> ScoringResult:
    """'Story <n> ...' gets Importance n; a title naming Nvidia mentions NVDA."""
    scores = [
        ItemScore(
            item.id,
            int(item.title.split()[1]),
            f"Summary of {item.title}",
            ("NVDA",) if "Nvidia" in item.title else (),
        )
        for item in items
    ]
    return ScoringResult(scores, FakeLanguageModel.USAGE)


def build(
    settings: Settings, clock: FakeClock, fetcher: FakeFeedFetcher, sender: FakePushSender
) -> Wiring:
    model = FakeLanguageModel()
    model.answer = score_by_title
    return make_wiring(
        settings,
        clock,
        feed_fetcher=fetcher,
        language_model=model,
        push_sender=sender,
        starter_folders=STARTER,
    )


def arrive(wiring: Wiring, clock: FakeClock, fetcher: FakeFeedFetcher, *story_titles: str) -> None:
    """The feed now holds these stories, and a tick fetches and scores the new ones. Each
    story's link comes from its title, so a story already fetched is a duplicate."""
    entries = "".join(
        f"<item><title>{title}</title><link>https://news.example/{title.replace(' ', '-')}"
        f"</link><pubDate>{format_datetime(clock.now(), usegmt=True)}</pubDate></item>"
        for title in story_titles
    )
    body = f'<rss version="2.0"><channel><title>t</title>{entries}</channel></rss>'
    fetcher.answers[FEED] = Fetched(
        body.encode(), "application/rss+xml", etag=None, last_modified=None
    )
    wiring.tick.run()


def alerts(sender: FakePushSender) -> list[Alert]:
    return [alert for _, alert in sender.delivered]


def at_local(clock: FakeClock, hour: int, minute: int = 0, *, day: int = 12) -> None:
    """Move the clock to this time of day in Kuala Lumpur (UTC+8) on 2026-10-<day>."""
    target = datetime(2026, 10, day, hour, minute, tzinfo=UTC) - timedelta(hours=8)
    assert target >= clock.now(), "the fake clock only moves forward"
    clock.advance(target - clock.now())


def subscribe(wiring: Wiring) -> None:
    client = TestClient(wiring.app)
    client.post(f"{PREFIX}/api/login", json={"password": OWNER_PASSWORD})
    keys = {"p256dh": "BPhoneKey", "auth": "a"}
    response = client.post(f"{PUSH}/subscriptions", json={"endpoint": PHONE, "keys": keys})
    assert response.status_code == 204
