"""The agy LanguageModel against a stand-in helper on a real Unix socket: no agy, no network."""

import logging
from collections.abc import Callable, Iterator
from datetime import timedelta
from pathlib import Path

import pytest

from rss_news.adapters.agy_helper import AgyHelper
from rss_news.adapters.agy_language_model import AgyLanguageModel
from rss_news.briefings.briefing import BriefingFailed, SectionRequest, WrittenPoint
from rss_news.chat.conversation import ChatFailed
from rss_news.dictionary.lookup import DefinitionRequest, DictionaryFailed
from rss_news.scoring.instructions import AGY_SCORING_INSTRUCTIONS, SCORING_INSTRUCTIONS
from rss_news.scoring.item_scoring import (
    ItemScore,
    ScoringFailed,
    ScoringUnavailable,
    UnscoredItem,
)
from rss_news.simple_summaries.summarising import SimpleSummaryFailed, SimpleSummaryRequest
from tests.adapters.agy_questions import question
from tests.adapters.fake_agy_helper import (
    MODEL,
    FakeAgyHelper,
    answered,
    refused,
    running_helper,
)

ITEMS = [UnscoredItem(101, "Fed cuts rates", "The Federal Reserve...", "Reuters", 0)]
SCORES = {"scores": [{"id": 101, "importance": 5, "summary": "Rates  fell.", "stocks": ["NVDA"]}]}
SECTION = SectionRequest("World", [])
SUMMARY = SimpleSummaryRequest("Fed cuts rates", "Reuters", "The Federal Reserve...")
WORD = DefinitionRequest("basis point", "cut by 50 basis points")
UNAVAILABLE = ["no_quota", "busy", "timeout", "failed", "bad_request"]


@pytest.fixture
def helper() -> Iterator[FakeAgyHelper]:
    with running_helper() as fake:
        yield fake


@pytest.fixture
def model(helper: FakeAgyHelper) -> AgyLanguageModel:
    return language_model(helper.socket_path)


def language_model(socket_path: Path) -> AgyLanguageModel:
    return AgyLanguageModel(AgyHelper(socket_path=socket_path, timeout=timedelta(seconds=5)))


def test_scoring_sends_the_agy_instructions_and_gives_scores_and_usage(
    helper: FakeAgyHelper, model: AgyLanguageModel
) -> None:
    helper.replies = [answered(SCORES)]

    result = model.score_items(ITEMS, ["NVDA"])

    assert result.scores == [ItemScore(101, 5, "Rates fell.", ("NVDA",))]
    assert (result.usage.model, result.usage.input_tokens, result.usage.output_tokens) == (
        MODEL,
        1_200,
        90,
    )
    (sent,) = helper.requests
    assert sent["operation"] == "score_items"
    assert sent["system"] == AGY_SCORING_INSTRUCTIONS
    assert '"NVDA"' in sent["prompt"] and "Fed cuts rates" in sent["prompt"]
    assert sent["schema"]["required"] == ["scores"]
    assert (sent["timeout_seconds"], sent["web"]) == (5, False)


def test_the_agy_instructions_differ_from_claudes_only_in_what_a_5_is() -> None:
    claude, agy = SCORING_INSTRUCTIONS.splitlines(), AGY_SCORING_INSTRUCTIONS.splitlines()

    assert len(claude) == len(agy)
    changed = [pair for pair in zip(claude, agy, strict=True) if pair[0] != pair[1]]
    assert [(ours[:3], gemini[:3]) for ours, gemini in changed] == [("5: ", "5: ")]


def test_the_other_jobs_give_their_answers(helper: FakeAgyHelper, model: AgyLanguageModel) -> None:
    helper.replies = [
        answered({"points": [{"text": "Rates fell.", "item_ids": [101]}]}),
        answered({"definition": "A hundredth of a percent."}),
        answered({"gist": "Borrowing got cheaper.", "points": ["Loans cost less."]}),
    ]

    assert model.write_briefing_section(SECTION).points == [WrittenPoint("Rates fell.", [101])]
    assert model.define_word(WORD).definition == "A hundredth of a percent."
    assert model.summarise_simply(SUMMARY).summary.points == ["Loans cost less."]
    assert [sent["operation"] for sent in helper.requests] == [
        "write_briefing_section",
        "define_word",
        "summarise_simply",
    ]


@pytest.mark.parametrize("reason", UNAVAILABLE)
def test_scoring_is_unavailable_whenever_no_run_finished(
    helper: FakeAgyHelper,
    model: AgyLanguageModel,
    reason: str,
    caplog: pytest.LogCaptureFixture,
) -> None:
    helper.replies = [refused(reason)]

    with pytest.raises(ScoringUnavailable):
        model.score_items(ITEMS, [])

    (record,) = [record for record in caplog.records if record.levelno == logging.ERROR]
    assert (record.__dict__["reason"], record.__dict__["detail"]) == (reason, f"scripted {reason}")


def test_a_bad_answer_counts_against_the_items(
    helper: FakeAgyHelper, model: AgyLanguageModel
) -> None:
    helper.replies = [refused("bad_answer")]

    with pytest.raises(ScoringFailed):
        model.score_items(ITEMS, [])


@pytest.mark.parametrize("reply", [b"", b'{"ok": tr', b"[]"])
def test_a_broken_reply_means_unavailable(
    helper: FakeAgyHelper, model: AgyLanguageModel, reply: bytes
) -> None:
    helper.replies = [reply]

    with pytest.raises(ScoringUnavailable):
        model.score_items(ITEMS, [])


def test_a_missing_socket_means_unavailable(tmp_path: Path) -> None:
    with pytest.raises(ScoringUnavailable):
        language_model(tmp_path / "none.sock").score_items(ITEMS, [])


type Job = Callable[[AgyLanguageModel], object]
OWNER_JOBS: list[tuple[Job, type[Exception]]] = [
    (lambda model: model.write_briefing_section(SECTION), BriefingFailed),
    (lambda model: model.define_word(WORD), DictionaryFailed),
    (lambda model: model.summarise_simply(SUMMARY), SimpleSummaryFailed),
    (lambda model: model.continue_chat("", question()), ChatFailed),
]


@pytest.mark.parametrize(("job", "failure"), OWNER_JOBS)
@pytest.mark.parametrize("reason", [*UNAVAILABLE, "bad_answer"])
def test_the_owner_gets_a_plain_message(
    helper: FakeAgyHelper,
    model: AgyLanguageModel,
    job: Job,
    failure: type[Exception],
    reason: str,
) -> None:
    helper.replies = [refused(reason)]

    with pytest.raises(failure) as raised:
        job(model)

    said = {
        "no_quota": "the AI has no quota left right now. Try again later",
        "bad_answer": "the AI's answer couldn't be used. Try again",
    }
    assert str(raised.value) == said.get(reason, "the AI can't answer right now. Try again later")
