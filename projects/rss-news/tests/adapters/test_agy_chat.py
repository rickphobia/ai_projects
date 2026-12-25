"""Chat over agy: every step is a fresh run given the whole conversation as text."""

import json
from collections.abc import Iterator
from datetime import timedelta
from typing import Any

import pytest

from rss_news.adapters.agy_helper import AgyHelper
from rss_news.adapters.agy_language_model import AgyLanguageModel
from rss_news.chat.conversation import AnswerEntry, ChatFailed, ItemSearch, ModelAnswer
from tests.adapters.agy_questions import question, results
from tests.adapters.fake_agy_helper import FakeAgyHelper, answered, running_helper

SEARCH = {"folder": None, "since": "2026-12-21", "keyword": "rates", "min_importance": 3}
ANSWER = {"intro": "1 Item was about rates:", "items": [{"item_id": 101, "summary": "Cheaper."}]}


def searching(*searches: dict[str, Any]) -> bytes:
    return answered({"action": "search", "searches": list(searches), "intro": "", "items": []})


def answering() -> bytes:
    return answered({"action": "answer", "searches": [], **ANSWER})


@pytest.fixture
def helper() -> Iterator[FakeAgyHelper]:
    with running_helper() as fake:
        yield fake


@pytest.fixture
def model(helper: FakeAgyHelper) -> AgyLanguageModel:
    return AgyLanguageModel(AgyHelper(socket_path=helper.socket_path, timeout=timedelta(seconds=5)))


def test_a_search_then_an_answer(helper: FakeAgyHelper, model: AgyLanguageModel) -> None:
    helper.replies = [searching(SEARCH), answering()]

    first = model.continue_chat("", question())
    (call,) = first.searches
    second = model.continue_chat(first.context, results(call.call_id))

    assert call.search == ItemSearch(None, "2026-12-21", "rates", 3)
    assert first.answer is None
    assert second.searches == []
    assert second.answer == ModelAnswer("1 Item was about rates:", [AnswerEntry(101, "Cheaper.")])
    prompt = helper.requests[1]["prompt"]
    assert "What's new on rates?" in prompt
    assert '"keyword": "rates"' in prompt
    assert "Fed cuts rates" in prompt


def test_a_follow_up_sees_earlier_answers_but_not_their_search_results(
    helper: FakeAgyHelper, model: AgyLanguageModel
) -> None:
    helper.replies = [searching(SEARCH), answering(), answering()]
    first = model.continue_chat("", question())
    second = model.continue_chat(first.context, results("search-1"))

    model.continue_chat(second.context, question("And why?"))

    prompt = helper.requests[2]["prompt"]
    assert "What's new on rates?" in prompt and "And why?" in prompt
    assert "1 Item was about rates:" in prompt and '"item_id": 101' in prompt
    assert "Fed cuts rates" not in prompt


def test_after_the_last_search_the_model_can_only_answer(
    helper: FakeAgyHelper, model: AgyLanguageModel
) -> None:
    helper.replies = [searching(SEARCH), answered(ANSWER)]
    first = model.continue_chat("", question())

    step = model.continue_chat(first.context, results("search-1", last=True))

    first_schema, last_schema = (request["schema"] for request in helper.requests)
    assert first_schema["properties"]["action"]["enum"] == ["search", "answer"]
    assert last_schema["properties"]["action"]["enum"] == ["answer"]
    # The instructions ask for every field on every step, so the last step must take them too.
    assert last_schema["required"] == first_schema["required"]
    assert "No more searches: answer now." in helper.requests[1]["prompt"]
    assert step.answer is not None


def test_the_web_is_open_only_when_the_message_allows_it(
    helper: FakeAgyHelper, model: AgyLanguageModel
) -> None:
    helper.replies = [
        answering(),
        answered({"action": "answer", "searches": [], **ANSWER}, web_searches=2),
    ]

    closed = model.continue_chat("", question())
    opened = model.continue_chat("", question("Search the web", web_searches_left=5))

    assert [sent["web"] for sent in helper.requests] == [False, True]
    assert (closed.usage.web_searches, opened.usage.web_searches) == (0, 2)


def test_choosing_to_search_without_a_search_fails_with_its_usage(
    helper: FakeAgyHelper, model: AgyLanguageModel
) -> None:
    helper.replies = [searching()]

    with pytest.raises(ChatFailed, match="named no search") as failure:
        model.continue_chat("", question())
    assert failure.value.usage is not None


def test_a_chat_claude_wrote_cant_be_continued_and_says_so(
    helper: FakeAgyHelper, model: AgyLanguageModel
) -> None:
    claudes = json.dumps([{"role": "user", "content": [{"type": "text", "text": "Hi"}]}])

    with pytest.raises(ChatFailed, match="another AI, so it can be read but not continued"):
        model.continue_chat(claudes, question())
    assert helper.requests == []
