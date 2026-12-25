"""Chat over agy, which keeps no conversation: each step is one fresh run given the whole
conversation as text, and it answers either with searches to run or with the answer."""

import json
from typing import Any

from rss_news.adapters.chat_format import (
    ANSWER_SCHEMA,
    SEARCH_SCHEMA,
    STARTED_WITH_ANOTHER_AI,
    item_search,
    parse_answer,
    question_text,
    search_result_json,
    web_allowance,
)
from rss_news.chat.conversation import (
    ChatFailed,
    ChatInput,
    ModelAnswer,
    OwnerQuestion,
    SearchCall,
)
from rss_news.chat.instructions import CHAT_INSTRUCTIONS
from rss_news.spending.ledger import AiUsage

# Marks a saved Chat's context as this module's (decision 0008).
_FORMAT = "plain-1"

AGY_CHAT_INSTRUCTIONS = f"""{CHAT_INSTRUCTIONS}

How this works here: search_items isn't a tool you can call. To search the reader's Items, reply \
with action "search" and one or more searches (intro "" and items []); you are then asked again \
with the results. To answer, reply with action "answer", intro and items (searches []). For the \
web, use your own web search, and only when the last message allows it."""

STEP_SCHEMA: dict[str, Any] = {
    "type": "object",
    "properties": {
        "action": {"type": "string", "enum": ["search", "answer"]},
        "searches": {"type": "array", "items": SEARCH_SCHEMA},
        **ANSWER_SCHEMA["properties"],
    },
    "required": ["action", "searches", *ANSWER_SCHEMA["required"]],
    "additionalProperties": False,
}

# The same fields as any step, so an answer written as the instructions say always fits.
LAST_STEP_SCHEMA: dict[str, Any] = {
    **STEP_SCHEMA,
    "properties": {**STEP_SCHEMA["properties"], "action": {"type": "string", "enum": ["answer"]}},
}


class AgyConversation:
    """One Chat's conversation as plain entries: who said it, and the text."""

    def __init__(self, entries: list[dict[str, str]]) -> None:
        self._entries = entries

    @classmethod
    def load(cls, context: str) -> "AgyConversation":
        """Raises ChatFailed for a Chat another language model wrote."""
        if not context:
            return cls([])
        saved = json.loads(context)
        if not isinstance(saved, dict) or saved.get("format") != _FORMAT:
            raise ChatFailed(STARTED_WITH_ANOTHER_AI)
        return cls(list(saved["entries"]))

    def save(self) -> str:
        return json.dumps({"format": _FORMAT, "entries": self._entries}, ensure_ascii=False)

    def prompt(self) -> str:
        said = "\n\n".join(f"## {entry['from']}\n\n{entry['text']}" for entry in self._entries)
        return f"The conversation so far, oldest first. Reply to its last message.\n\n{said}"

    def add_input(self, given: ChatInput) -> None:
        if isinstance(given, OwnerQuestion):
            self._add("Reader", question_text(given))
            return
        results = [search_result_json(result) for _, result in given.results]
        after = (
            "No more searches: answer now."
            if given.last
            else web_allowance(given.web_searches_left)
        )
        self._add("Search results", f"{json.dumps(results, ensure_ascii=False)}\n\n{after}")

    def add_searches(self, searches: list[dict[str, Any]]) -> None:
        self._add("You searched", json.dumps(searches, ensure_ascii=False))

    def add_answer(self, answer: ModelAnswer) -> None:
        """A finished turn keeps its question and answer. Its search results go, so the prompt
        stays short; a follow-up that needs them searches again."""
        self._entries = [
            entry
            for entry in self._entries
            if entry["from"] not in ("You searched", "Search results")
        ]
        items = [{"item_id": e.item_id, "summary": e.summary} for e in answer.entries]
        text = json.dumps({"intro": answer.intro, "items": items}, ensure_ascii=False)
        self._add("You answered", text)

    def _add(self, sender: str, text: str) -> None:
        self._entries.append({"from": sender, "text": text})


def step_schema(given: ChatInput) -> dict[str, Any]:
    """After the last allowed search the model can only answer."""
    last = not isinstance(given, OwnerQuestion) and given.last
    return LAST_STEP_SCHEMA if last else STEP_SCHEMA


def read_step(answer_text: str, usage: AiUsage) -> tuple[list[dict[str, Any]], ModelAnswer | None]:
    """The searches asked for, or the answer."""
    step = json.loads(answer_text)
    if step.get("action") != "search":
        return [], parse_answer(answer_text, usage)
    if not step["searches"]:
        raise ChatFailed("the model chose to search but named no search", usage)
    return step["searches"], None


def search_calls(searches: list[dict[str, Any]]) -> list[SearchCall]:
    return [
        SearchCall(f"search-{number}", item_search(search))
        for number, search in enumerate(searches, start=1)
    ]
