"""Chat turns, whichever language model answers them: the answer and search schemas, how a search
result is shown to the model, and how its answer and searches are read."""

import json
from typing import Any

from rss_news.chat.conversation import (
    AnswerEntry,
    ChatFailed,
    ItemSearch,
    ModelAnswer,
    OwnerQuestion,
    SearchResult,
)
from rss_news.spending.ledger import AiUsage

# A saved Chat's context is in the form of the model that wrote it (decision 0008).
STARTED_WITH_ANOTHER_AI = (
    "it was started with another AI, so it can be read but not continued. Start a new Chat"
)

ANSWER_SCHEMA: dict[str, Any] = {
    "type": "object",
    "properties": {
        "intro": {"type": "string"},
        "items": {
            "type": "array",
            "items": {
                "type": "object",
                "properties": {
                    "item_id": {"type": "integer"},
                    "summary": {"type": "string"},
                },
                "required": ["item_id", "summary"],
                "additionalProperties": False,
            },
        },
    },
    "required": ["intro", "items"],
    "additionalProperties": False,
}

SEARCH_SCHEMA: dict[str, Any] = {
    "type": "object",
    "properties": {
        "folder": {
            "type": ["string", "null"],
            "description": "One of the reader's Folders, by name",
        },
        "since": {
            "type": ["string", "null"],
            "description": "Start of the window: an ISO 8601 date, or date and time, in "
            "the reader's time zone, such as 2026-10-05",
        },
        "keyword": {
            "type": ["string", "null"],
            "description": "Words that must all appear in the title, excerpt or summary",
        },
        "min_importance": {
            "type": ["integer", "null"],
            "description": "Only Items with at least this Importance, 1 to 5",
        },
    },
    "required": ["folder", "since", "keyword", "min_importance"],
    "additionalProperties": False,
}


def question_text(given: OwnerQuestion) -> str:
    asked = f"{given.asked_at:%A %Y-%m-%d %H:%M} ({given.asked_at.tzname()})"
    folders = ", ".join(given.folder_names)
    return (
        f"Now: {asked}\nFolders: {folders}\n{web_allowance(given.web_searches_left)}\n\n"
        f"Question: {given.text}"
    )


def web_allowance(searches_left: int) -> str:
    if searches_left <= 0:
        return "Web search: not allowed now."
    return f"Web search: allowed, at most {searches_left} searches."


def search_result_json(result: SearchResult) -> dict[str, Any]:
    if result.error is not None:
        return {"error": result.error}
    return {
        "window": result.window,
        "count": result.count,
        "items": [
            {
                "id": item.id,
                "title": item.title,
                "source": item.source_name,
                "folder": item.folder_name,
                "published_at": item.published_at.isoformat(timespec="minutes"),
                "importance": item.importance,
                "summary": item.summary,
            }
            for item in result.items
        ],
    }


def item_search(given: dict[str, Any]) -> ItemSearch:
    """A search as the model asked for it; the Chat checks the values."""
    importance = given.get("min_importance")
    return ItemSearch(
        folder=_text_or_none(given.get("folder")),
        since=_text_or_none(given.get("since")),
        keyword=_text_or_none(given.get("keyword")),
        min_importance=importance if isinstance(importance, int) else None,
    )


def parse_answer(answer_text: str, usage: AiUsage) -> ModelAnswer:
    try:
        answer = json.loads(answer_text)
        return ModelAnswer(
            intro=" ".join(str(answer["intro"]).split()),
            entries=[
                AnswerEntry(int(entry["item_id"]), " ".join(str(entry["summary"]).split()))
                for entry in answer["items"]
            ],
        )
    except (ValueError, KeyError, TypeError) as error:
        raise ChatFailed(f"answer is not the Chat answer JSON: {error}", usage) from error


def _text_or_none(value: object) -> str | None:
    return value if isinstance(value, str) and value.strip() else None
