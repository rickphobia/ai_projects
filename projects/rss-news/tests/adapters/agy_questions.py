"""Chat inputs for the agy tests."""

from datetime import datetime
from zoneinfo import ZoneInfo

from rss_news.chat.conversation import FoundItem, OwnerQuestion, SearchResult, SearchResults

KUALA_LUMPUR = ZoneInfo("Asia/Kuala_Lumpur")
ASKED_AT = datetime(2026, 12, 25, 20, 0, tzinfo=KUALA_LUMPUR)


def question(text: str = "What's new on rates?", *, web_searches_left: int = 0) -> OwnerQuestion:
    return OwnerQuestion(text, ASKED_AT, ["World", "Malaysia"], web_searches_left)


def results(call_id: str, *, last: bool = False, web_searches_left: int = 0) -> SearchResults:
    item = FoundItem(101, "Fed cuts rates", "Reuters", "World", ASKED_AT, 5, "Rates fell.")
    found = SearchResult("the last 24 hours", 1, [item])
    return SearchResults([(call_id, found)], last=last, web_searches_left=web_searches_left)
