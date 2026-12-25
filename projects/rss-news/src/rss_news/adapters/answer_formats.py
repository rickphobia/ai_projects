"""What every language model is asked for scoring, Briefing sections and the Dictionary, and how
its answer is read: the prompts, the answer schemas and the parsing. Chat's are in chat_format.py
and the Simple summary's in simple_summary_format.py; the instructions are with each feature."""

import json
from collections.abc import Sequence
from typing import Any

from rss_news.briefings.briefing import BriefingFailed, SectionRequest, WrittenPoint
from rss_news.dictionary.lookup import DefinitionRequest, DictionaryFailed
from rss_news.scoring.instructions import MAX_IMPORTANCE, MIN_IMPORTANCE
from rss_news.scoring.item_scoring import (
    EXCERPT_CHARACTERS,
    ItemScore,
    ScoringFailed,
    UnscoredItem,
)
from rss_news.spending.ledger import AiUsage

SCORES_SCHEMA: dict[str, Any] = {
    "type": "object",
    "properties": {
        "scores": {
            "type": "array",
            "items": {
                "type": "object",
                "properties": {
                    "id": {"type": "integer"},
                    "importance": {
                        "type": "integer",
                        "enum": list(range(MIN_IMPORTANCE, MAX_IMPORTANCE + 1)),
                    },
                    "summary": {"type": "string"},
                    "stocks": {"type": "array", "items": {"type": "string"}},
                },
                "required": ["id", "importance", "summary", "stocks"],
                "additionalProperties": False,
            },
        }
    },
    "required": ["scores"],
    "additionalProperties": False,
}

POINTS_SCHEMA: dict[str, Any] = {
    "type": "object",
    "properties": {
        "points": {
            "type": "array",
            "items": {
                "type": "object",
                "properties": {
                    "text": {"type": "string"},
                    "item_ids": {"type": "array", "items": {"type": "integer"}},
                },
                "required": ["text", "item_ids"],
                "additionalProperties": False,
            },
        }
    },
    "required": ["points"],
    "additionalProperties": False,
}


DEFINITION_SCHEMA: dict[str, Any] = {
    "type": "object",
    "properties": {"definition": {"type": "string"}},
    "required": ["definition"],
    "additionalProperties": False,
}


def scoring_prompt(items: Sequence[UnscoredItem], stocks: Sequence[str]) -> str:
    listed = [
        {
            "id": item.id,
            "source": item.source_name,
            "title": item.title,
            "excerpt": item.excerpt[:EXCERPT_CHARACTERS],
        }
        for item in items
    ]
    return (
        f"The reader's stocks: {json.dumps(list(stocks))}\n"
        f"Score these Items:\n{json.dumps(listed, ensure_ascii=False)}"
    )


def section_prompt(section: SectionRequest) -> str:
    listed = [
        {
            "id": item.id,
            "source": item.source_name,
            "title": item.title,
            "importance": item.importance,
            "summary": item.summary,
            **({"full_text": item.full_text} if item.full_text is not None else {}),
        }
        for item in section.items
    ]
    return f"Write the {section.folder_name} section from these Items:\n" + json.dumps(
        listed, ensure_ascii=False
    )


def definition_prompt(request: DefinitionRequest) -> str:
    return json.dumps({"term": request.term, "context": request.context}, ensure_ascii=False)


def parse_scores(answer_text: str, usage: AiUsage) -> list[ItemScore]:
    try:
        answer = json.loads(answer_text)
        return [
            ItemScore(
                item_id=int(score["id"]),
                importance=int(score["importance"]),
                summary=" ".join(str(score["summary"]).split()),
                stocks=tuple(str(stock) for stock in score["stocks"]),
            )
            for score in answer["scores"]
        ]
    except (ValueError, KeyError, TypeError) as error:
        raise ScoringFailed(f"answer is not the scores JSON: {error}", usage) from error


def parse_points(answer_text: str, usage: AiUsage) -> list[WrittenPoint]:
    try:
        answer = json.loads(answer_text)
        return [
            WrittenPoint(
                text=" ".join(str(point["text"]).split()),
                item_ids=[int(item_id) for item_id in point["item_ids"]],
            )
            for point in answer["points"]
        ]
    except (ValueError, KeyError, TypeError) as error:
        raise BriefingFailed(f"answer is not the section JSON: {error}", usage) from error


def parse_definition(answer_text: str, usage: AiUsage) -> str:
    try:
        definition = " ".join(str(json.loads(answer_text)["definition"]).split())
    except (ValueError, KeyError, TypeError) as error:
        raise DictionaryFailed(f"answer is not the definition JSON: {error}", usage) from error
    if not definition:
        raise DictionaryFailed("the definition is empty", usage)
    return definition
