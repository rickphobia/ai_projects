"""The SQLite database file: opening connections and applying schema migrations."""

import logging
import sqlite3
from collections.abc import Iterator
from contextlib import contextmanager
from datetime import UTC, datetime
from pathlib import Path

logger = logging.getLogger(__name__)

# Each entry moves the schema one version up; PRAGMA user_version records how far a file got.
# Append new migrations; never edit one that has shipped.
MIGRATIONS: tuple[str, ...] = (
    """
    CREATE TABLE login_failures (
        id INTEGER PRIMARY KEY,
        failed_at TEXT NOT NULL  -- UTC, ISO 8601
    );
    CREATE INDEX login_failures_failed_at ON login_failures (failed_at);
    """,
    """
    CREATE TABLE folders (
        id INTEGER PRIMARY KEY,
        name TEXT NOT NULL UNIQUE,
        position INTEGER NOT NULL
    );
    CREATE TABLE sources (
        id INTEGER PRIMARY KEY,
        folder_id INTEGER NOT NULL REFERENCES folders (id),
        name TEXT NOT NULL,
        url TEXT NOT NULL UNIQUE,
        etag TEXT,
        last_modified TEXT,
        next_fetch_at TEXT,  -- UTC, ISO 8601; NULL until the first fetch
        last_success_at TEXT,
        last_error_at TEXT,
        last_error TEXT
    );
    CREATE INDEX sources_next_fetch_at ON sources (next_fetch_at);
    CREATE TABLE items (
        id INTEGER PRIMARY KEY,
        source_id INTEGER NOT NULL REFERENCES sources (id) ON DELETE CASCADE,
        title TEXT NOT NULL,
        url TEXT NOT NULL,
        clean_url TEXT NOT NULL UNIQUE,
        excerpt TEXT NOT NULL,
        published_at TEXT NOT NULL,
        fetched_at TEXT NOT NULL
    );
    CREATE INDEX items_newest_first ON items (published_at DESC, id DESC);
    CREATE INDEX items_source ON items (source_id);
    -- One row per thing done once in the life of the database, such as loading the starter
    -- Sources.
    CREATE TABLE done_once (
        name TEXT PRIMARY KEY,
        done_at TEXT NOT NULL
    );
    """,
    """
    ALTER TABLE sources ADD COLUMN paused INTEGER NOT NULL DEFAULT 0;
    """,
    """
    ALTER TABLE items ADD COLUMN importance INTEGER;  -- 1 to 5; NULL until scored
    ALTER TABLE items ADD COLUMN summary TEXT;  -- one line in English; NULL until scored
    ALTER TABLE items ADD COLUMN scored_at TEXT;
    ALTER TABLE items ADD COLUMN score_failures INTEGER NOT NULL DEFAULT 0;
    ALTER TABLE items ADD COLUMN score_retry_at TEXT;  -- after a failure, not scored before this
    CREATE INDEX items_unscored ON items (score_failures, published_at DESC)
        WHERE scored_at IS NULL;
    -- Unscored Items sort below every score.
    CREATE INDEX items_by_importance
        ON items (COALESCE(importance, 0) DESC, published_at DESC, id DESC);
    -- One row per AI call: what it was for, what it used and what it cost.
    CREATE TABLE ai_calls (
        id INTEGER PRIMARY KEY,
        called_at TEXT NOT NULL,
        feature TEXT NOT NULL,
        model TEXT NOT NULL,
        input_tokens INTEGER NOT NULL,
        output_tokens INTEGER NOT NULL,
        web_searches INTEGER NOT NULL,
        cost_micro_usd INTEGER NOT NULL,  -- millionths of a dollar, so sums are exact
        duration_ms INTEGER NOT NULL
    );
    CREATE INDEX ai_calls_called_at ON ai_calls (called_at);
    """,
    """
    ALTER TABLE items ADD COLUMN read_at TEXT;  -- first time the owner opened it; NULL if unread
    """,
    """
    -- Keyword search over each Item's title, excerpt and one-line summary. The index reads
    -- the text from items; the triggers keep it in step on insert, scoring and delete.
    CREATE VIRTUAL TABLE items_search USING fts5 (
        title, excerpt, summary, content = 'items', content_rowid = 'id'
    );
    INSERT INTO items_search (items_search) VALUES ('rebuild');
    CREATE TRIGGER items_search_insert AFTER INSERT ON items BEGIN
        INSERT INTO items_search (rowid, title, excerpt, summary)
        VALUES (new.id, new.title, new.excerpt, new.summary);
    END;
    CREATE TRIGGER items_search_delete AFTER DELETE ON items BEGIN
        INSERT INTO items_search (items_search, rowid, title, excerpt, summary)
        VALUES ('delete', old.id, old.title, old.excerpt, old.summary);
    END;
    CREATE TRIGGER items_search_update AFTER UPDATE OF title, excerpt, summary ON items BEGIN
        INSERT INTO items_search (items_search, rowid, title, excerpt, summary)
        VALUES ('delete', old.id, old.title, old.excerpt, old.summary);
        INSERT INTO items_search (rowid, title, excerpt, summary)
        VALUES (new.id, new.title, new.excerpt, new.summary);
    END;
    -- Deleting old Items looks them up by when they arrived.
    CREATE INDEX items_fetched_at ON items (fetched_at);
    """,
    """
    CREATE TABLE briefings (
        id INTEGER PRIMARY KEY,
        scope TEXT NOT NULL,  -- such as all-24h
        created_at TEXT NOT NULL,
        local_day TEXT NOT NULL,  -- the day it was written in the owner's time zone, for reuse
        item_count INTEGER NOT NULL,
        cost_micro_usd INTEGER NOT NULL,
        -- The sections as JSON: [{folder_id, folder_name, points: [{text, items: [{id, title,
        -- source}]}]}]. Items are copied in, so a Briefing outlives the Items it links to.
        sections TEXT NOT NULL
    );
    CREATE INDEX briefings_scope_day ON briefings (scope, local_day);
    """,
    """
    -- One row per browser with Alerts turned on, as its PushSubscription gives it.
    CREATE TABLE push_subscriptions (
        endpoint TEXT PRIMARY KEY,
        p256dh TEXT NOT NULL,
        auth TEXT NOT NULL,
        subscribed_at TEXT NOT NULL
    );
    """,
    """
    CREATE TABLE chats (
        id INTEGER PRIMARY KEY,
        title TEXT,  -- the first question, cut short; NULL until it is asked
        created_at TEXT NOT NULL,
        updated_at TEXT NOT NULL,
        cost_micro_usd INTEGER NOT NULL DEFAULT 0,
        -- The conversation as the model reads it (Anthropic message JSON), sent back each turn.
        context TEXT NOT NULL DEFAULT ''
    );
    CREATE TABLE chat_messages (
        id INTEGER PRIMARY KEY,
        chat_id INTEGER NOT NULL REFERENCES chats (id) ON DELETE CASCADE,
        created_at TEXT NOT NULL,
        role TEXT NOT NULL,  -- owner or assistant
        text TEXT NOT NULL,  -- the question, or the answer's intro line
        -- An answer's Items as JSON: [{id, title, source, summary}], copied in so they outlive
        -- the Items.
        items TEXT NOT NULL DEFAULT '[]'
    );
    CREATE INDEX chat_messages_chat ON chat_messages (chat_id, id);
    """,
    """
    ALTER TABLE items ADD COLUMN image_url TEXT;  -- thumbnail link from the feed; NULL if none
    """,
    """
    CREATE TABLE notes (
        id INTEGER PRIMARY KEY,
        created_at TEXT NOT NULL,
        text TEXT NOT NULL,
        comment TEXT NOT NULL DEFAULT '',
        -- The link back, without a foreign key: a Note outlives its Briefing, Item or Chat.
        source_kind TEXT NOT NULL,  -- briefing, item or chat
        source_id INTEGER NOT NULL,
        source_title TEXT NOT NULL
    );
    """,
    """
    CREATE TABLE watchlist (
        ticker TEXT PRIMARY KEY,
        added_at TEXT NOT NULL
    );
    CREATE TABLE holdings (
        ticker TEXT PRIMARY KEY
    );
    -- The ticker-news Source kept for each Watchlist stock. Deleting the Source by
    -- hand drops the row, and the next change to the stocks adds it back.
    CREATE TABLE ticker_sources (
        ticker TEXT PRIMARY KEY,
        source_id INTEGER NOT NULL UNIQUE REFERENCES sources (id) ON DELETE CASCADE
    );
    -- The owner's tickers the Item mentions, as a JSON list; set by scoring.
    ALTER TABLE items ADD COLUMN stocks TEXT NOT NULL DEFAULT '[]';
    """,
    """
    -- The owner keeps every stock on the Watchlist; nothing ever wrote Holdings.
    DROP TABLE holdings;
    """,
    """
    -- What the Alert rules decided for a scored Item: sent, no_rule, quiet_hours, daily_cap or
    -- nobody_to_send_to. NULL until decided.
    ALTER TABLE items ADD COLUMN alert TEXT;
    ALTER TABLE items ADD COLUMN alert_decided_at TEXT;
    -- Items scored before the rules existed are old news: they never send an Alert.
    UPDATE items SET alert = 'no_rule', alert_decided_at = scored_at WHERE scored_at IS NOT NULL;
    CREATE INDEX items_alert_undecided ON items (scored_at)
        WHERE alert IS NULL AND scored_at IS NOT NULL;
    CREATE INDEX items_alerts_sent ON items (alert_decided_at) WHERE alert = 'sent';
    """,
    """
    -- What the Source itself gave beyond the excerpt, so Reader view has something when the
    -- page can't be read: the text in paragraphs (empty if none), whether that text is the
    -- whole Item (a Reddit text post, a newsletter), and the article a Reddit link post
    -- points to. Items stored before this keep only their excerpt.
    ALTER TABLE items ADD COLUMN body TEXT NOT NULL DEFAULT '';
    ALTER TABLE items ADD COLUMN body_complete INTEGER NOT NULL DEFAULT 0;
    ALTER TABLE items ADD COLUMN linked_url TEXT;
    """,
    """
    -- The latest Simple summary of each Item, shown again when the Item is reopened.
    CREATE TABLE simple_summaries (
        item_id INTEGER PRIMARY KEY REFERENCES items (id) ON DELETE CASCADE,
        created_at TEXT NOT NULL,
        gist TEXT NOT NULL,
        points TEXT NOT NULL,  -- JSON list of strings
        from_preview INTEGER NOT NULL,  -- 1 when only the Source's preview was summarised
        cost_micro_usd INTEGER NOT NULL
    );
    """,
)


class DatabaseError(Exception):
    """The database file can't be opened or migrated."""


class SqliteDatabase:
    def __init__(self, path: Path) -> None:
        self.path = path

    def migrate(self) -> None:
        """Create the file if needed and bring its schema up to the latest version."""
        try:
            self.path.parent.mkdir(parents=True, exist_ok=True)
            with self.connection() as connection:
                current = connection.execute("PRAGMA user_version").fetchone()[0]
                if current > len(MIGRATIONS):
                    raise DatabaseError(
                        f"{self.path} has schema version {current}, newer than this code "
                        f"knows ({len(MIGRATIONS)}); was it written by a later release?"
                    )
                for version in range(current + 1, len(MIGRATIONS) + 1):
                    # executescript commits any open transaction first, so wrap each
                    # migration and its version bump in one explicit transaction.
                    connection.executescript(
                        f"BEGIN; {MIGRATIONS[version - 1]} PRAGMA user_version = {version}; COMMIT;"
                    )
                    logger.info("database migrated", extra={"schema_version": version})
        except (OSError, sqlite3.Error) as error:
            raise DatabaseError(f"can't open or migrate {self.path}: {error}") from error

    def is_reachable(self) -> bool:
        """True when the file opens and answers a query; for /healthz."""
        try:
            with self.connection() as connection:
                # Reads the file: some SQLite versions answer "SELECT 1" without opening it.
                connection.execute("SELECT count(*) FROM sqlite_master").fetchone()
        except sqlite3.Error:
            logger.warning("database unreachable", exc_info=True, extra={"path": str(self.path)})
            return False
        return True

    @contextmanager
    def connection(self) -> Iterator[sqlite3.Connection]:
        connection = sqlite3.connect(self.path)
        try:
            connection.execute("PRAGMA foreign_keys = ON")
            yield connection
            connection.commit()
        finally:
            connection.close()


def to_db_time(moment: datetime) -> str:
    """One fixed-width UTC form, so comparing the text in SQL compares the times."""
    if moment.utcoffset() is None:
        raise ValueError("times stored in the database must be timezone-aware")
    return moment.astimezone(UTC).isoformat(timespec="microseconds")


def from_db_time(text: str) -> datetime:
    return datetime.fromisoformat(text)
