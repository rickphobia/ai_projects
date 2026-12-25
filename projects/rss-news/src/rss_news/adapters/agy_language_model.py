"""The LanguageModel port over agy (Gemini), through the helper on the host."""

from collections.abc import Sequence

from rss_news.adapters.agy_chat import (
    AGY_CHAT_INSTRUCTIONS,
    AgyConversation,
    read_step,
    search_calls,
    step_schema,
)
from rss_news.adapters.agy_helper import AgyBadAnswer, AgyHelper, AgyUnavailable
from rss_news.adapters.answer_formats import (
    DEFINITION_SCHEMA,
    POINTS_SCHEMA,
    SCORES_SCHEMA,
    definition_prompt,
    parse_definition,
    parse_points,
    parse_scores,
    scoring_prompt,
    section_prompt,
)
from rss_news.adapters.simple_summary_format import (
    SIMPLE_SUMMARY_SCHEMA,
    parse_simple_summary,
    simple_summary_prompt,
)
from rss_news.briefings.briefing import BriefingFailed, SectionRequest, SectionResult
from rss_news.briefings.instructions import SECTION_INSTRUCTIONS
from rss_news.chat.conversation import ChatFailed, ChatInput, ChatStep
from rss_news.dictionary.instructions import DICTIONARY_INSTRUCTIONS
from rss_news.dictionary.lookup import DefinitionRequest, DefinitionResult, DictionaryFailed
from rss_news.scoring.instructions import AGY_SCORING_INSTRUCTIONS
from rss_news.scoring.item_scoring import (
    ScoringFailed,
    ScoringResult,
    ScoringUnavailable,
    UnscoredItem,
)
from rss_news.simple_summaries.instructions import SIMPLE_SUMMARY_INSTRUCTIONS
from rss_news.simple_summaries.summarising import (
    SimpleSummaryFailed,
    SimpleSummaryRequest,
    SimpleSummaryResult,
)


class AgyLanguageModel:
    def __init__(self, helper: AgyHelper) -> None:
        self._helper = helper

    def score_items(self, items: Sequence[UnscoredItem], stocks: Sequence[str]) -> ScoringResult:
        try:
            answer = self._helper.ask(
                "score_items",
                system=AGY_SCORING_INSTRUCTIONS,
                prompt=scoring_prompt(items, stocks),
                schema=SCORES_SCHEMA,
            )
        except AgyBadAnswer as error:
            raise ScoringFailed(str(error)) from error
        except AgyUnavailable as error:
            raise ScoringUnavailable(str(error)) from error
        return ScoringResult(parse_scores(answer.text, answer.usage), answer.usage)

    def write_briefing_section(self, section: SectionRequest) -> SectionResult:
        try:
            answer = self._helper.ask(
                "write_briefing_section",
                system=SECTION_INSTRUCTIONS,
                prompt=section_prompt(section),
                schema=POINTS_SCHEMA,
            )
        except (AgyBadAnswer, AgyUnavailable) as error:
            raise BriefingFailed(str(error)) from error
        return SectionResult(parse_points(answer.text, answer.usage), answer.usage)

    def define_word(self, request: DefinitionRequest) -> DefinitionResult:
        try:
            answer = self._helper.ask(
                "define_word",
                system=DICTIONARY_INSTRUCTIONS,
                prompt=definition_prompt(request),
                schema=DEFINITION_SCHEMA,
            )
        except (AgyBadAnswer, AgyUnavailable) as error:
            raise DictionaryFailed(str(error)) from error
        return DefinitionResult(parse_definition(answer.text, answer.usage), answer.usage)

    def summarise_simply(self, request: SimpleSummaryRequest) -> SimpleSummaryResult:
        try:
            answer = self._helper.ask(
                "summarise_simply",
                system=SIMPLE_SUMMARY_INSTRUCTIONS,
                prompt=simple_summary_prompt(request),
                schema=SIMPLE_SUMMARY_SCHEMA,
            )
        except (AgyBadAnswer, AgyUnavailable) as error:
            raise SimpleSummaryFailed(str(error)) from error
        return SimpleSummaryResult(parse_simple_summary(answer.text, answer.usage), answer.usage)

    def continue_chat(self, context: str, given: ChatInput) -> ChatStep:
        conversation = AgyConversation.load(context)
        conversation.add_input(given)
        try:
            reply = self._helper.ask(
                "continue_chat",
                system=AGY_CHAT_INSTRUCTIONS,
                prompt=conversation.prompt(),
                schema=step_schema(given),
                web=given.web_searches_left > 0,
            )
        except (AgyBadAnswer, AgyUnavailable) as error:
            raise ChatFailed(str(error)) from error
        searches, answer = read_step(reply.text, reply.usage)
        if answer is None:
            conversation.add_searches(searches)
        else:
            conversation.add_answer(answer)
        return ChatStep(conversation.save(), reply.usage, search_calls(searches), answer)

    def close(self) -> None:
        """Nothing stays open between calls."""
