"""Chat turns in the Messages API's terms: the `search_items` and web search tools, what the model
is sent for each ChatInput, and the searches it asks for."""

import json
from datetime import timedelta
from typing import Any

from anthropic.types.beta import BetaMessage

from rss_news.adapters.chat_format import (
    SEARCH_SCHEMA,
    item_search,
    question_text,
    search_result_json,
    web_allowance,
)
from rss_news.chat.chatting import WEB_SEARCHES_PER_QUESTION
from rss_news.chat.conversation import (
    ChatFailed,
    ChatInput,
    OwnerQuestion,
    SearchCall,
)
from rss_news.chat.instructions import SEARCH_ITEMS_DESCRIPTION, SEARCH_ITEMS_TOOL_NAME
from rss_news.spending.ledger import AiUsage

SEARCH_ITEMS_TOOL: dict[str, Any] = {
    "name": SEARCH_ITEMS_TOOL_NAME,
    "description": SEARCH_ITEMS_DESCRIPTION,
    "strict": True,
    "input_schema": SEARCH_SCHEMA,
}

# Always sent, so the tool list never changes within a Chat: a changed list would invalidate the
# cached prefix and the thinking blocks passed back. Whether the model may use it is said in
# each message instead (decision 0006).
WEB_SEARCH_TOOL: dict[str, Any] = {
    "type": "web_search_20260318",
    "name": "web_search",
    "max_uses": WEB_SEARCHES_PER_QUESTION,
}


def chat_input(given: ChatInput) -> list[dict[str, Any]]:
    if isinstance(given, OwnerQuestion):
        return [{"type": "text", "text": question_text(given)}]
    blocks: list[dict[str, Any]] = [
        {
            "type": "tool_result",
            "tool_use_id": call_id,
            "content": json.dumps(search_result_json(result), ensure_ascii=False),
            **({"is_error": True} if result.error is not None else {}),
        }
        for call_id, result in given.results
    ]
    if given.last:
        blocks.append({"type": "text", "text": "No more searches: answer now."})
    else:
        blocks.append({"type": "text", "text": web_allowance(given.web_searches_left)})
    return blocks


def search_calls(message: BetaMessage, usage: AiUsage) -> list[SearchCall]:
    calls = []
    for block in message.content:
        if block.type != "tool_use":
            continue
        if block.name != SEARCH_ITEMS_TOOL_NAME:
            raise ChatFailed(f"the model called an unknown tool {block.name!r}", usage)
        given: dict[str, Any] = block.input if isinstance(block.input, dict) else {}
        calls.append(SearchCall(block.id, item_search(given)))
    if not calls:
        raise ChatFailed("the model stopped to use a tool but called none", usage)
    return calls


def chat_usage(
    message: BetaMessage, model: str, duration: timedelta, *, before: AiUsage | None
) -> AiUsage:
    """What a Chat call used, added to `before` when it resumes a paused call. Compaction's
    own tokens are reported only in `iterations`, so they are added here to be paid for.
    `model` is the name asked for, as the prices are keyed by it."""
    reported = message.usage
    compaction = [entry for entry in reported.iterations or [] if entry.type == "compaction"]
    input_tokens = sum(
        entry.input_tokens + entry.cache_read_input_tokens + entry.cache_creation_input_tokens
        for entry in compaction
    ) + (
        reported.input_tokens
        + (reported.cache_read_input_tokens or 0)
        + (reported.cache_creation_input_tokens or 0)
    )
    output_tokens = reported.output_tokens + sum(entry.output_tokens for entry in compaction)
    server_tools = reported.server_tool_use
    web_searches = server_tools.web_search_requests if server_tools else 0
    if before is not None:
        input_tokens += before.input_tokens
        output_tokens += before.output_tokens
        web_searches += before.web_searches
    return AiUsage(
        model=model,
        input_tokens=input_tokens,
        output_tokens=output_tokens,
        web_searches=web_searches,
        duration=duration,
    )
