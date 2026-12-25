"""Command-line entrypoint: loads settings, sets up logging and runs a subcommand."""

import argparse
import getpass
import logging
import os
import sys
from typing import TextIO

import uvicorn

from rss_news.adapters.agy_helper import AgyHelper
from rss_news.adapters.agy_language_model import AgyLanguageModel
from rss_news.adapters.article_extractor import TrafilaturaArticleExtractor
from rss_news.adapters.feed_fetcher import HttpFeedFetcher
from rss_news.adapters.language_model import AnthropicLanguageModel
from rss_news.adapters.mailbox import ImapMailbox
from rss_news.adapters.push_sender import WebPushSender
from rss_news.adapters.sqlite.database import DatabaseError, SqliteDatabase
from rss_news.alerts.vapid_keys import generate_vapid_private_key
from rss_news.auth.passwords import hash_password
from rss_news.clock import SystemClock
from rss_news.config import ConfigError, Settings, load_settings
from rss_news.json_logging import configure_logging
from rss_news.sources.starter import STARTER_FOLDERS
from rss_news.wiring import build_app

logger = logging.getLogger(__name__)


def _language_model(settings: Settings) -> AgyLanguageModel | AnthropicLanguageModel:
    if settings.agy_socket is not None:
        logger.info("AI jobs go to agy", extra={"socket": str(settings.agy_socket)})
        return AgyLanguageModel(
            AgyHelper(socket_path=settings.agy_socket, timeout=settings.agy_timeout)
        )
    return AnthropicLanguageModel(
        api_key=settings.anthropic_api_key,
        scoring_model=settings.scoring_model,
        briefing_model=settings.briefing_model,
        briefing_effort=settings.briefing_effort,
        chat_model=settings.chat_model,
        chat_effort=settings.chat_effort,
        chat_compaction_tokens=settings.chat_compaction_tokens,
        dictionary_model=settings.dictionary_model,
        simple_summary_model=settings.simple_summary_model,
        timeout=settings.anthropic_timeout,
        max_attempts=settings.anthropic_max_attempts,
    )


def serve(settings: Settings) -> int:
    database = SqliteDatabase(settings.database_path)
    try:
        database.migrate()
    except DatabaseError as error:
        logger.error("database unusable: %s", error)
        return 2
    clock = SystemClock()
    feed_fetcher = HttpFeedFetcher(
        user_agent=settings.user_agent, timeout=settings.fetch_timeout, clock=clock
    )
    article_extractor = TrafilaturaArticleExtractor(
        user_agent=settings.user_agent, timeout=settings.fetch_timeout
    )
    language_model = _language_model(settings)
    push_sender = None
    if settings.vapid_key:
        push_sender = WebPushSender(vapid_key=settings.vapid_key, subject=settings.vapid_subject)
    else:
        logger.warning(
            "alerts are off: RSS_NEWS_VAPID_PRIVATE_KEY is not set (see `rss-news vapid-key`)"
        )
    mailbox = None
    if settings.newsletter_mailbox:
        mailbox = ImapMailbox(
            host=settings.newsletter_mailbox.imap_host,
            address=settings.newsletter_mailbox.address,
            app_password=settings.newsletter_mailbox.app_password,
            timeout_seconds=settings.fetch_timeout.total_seconds(),
        )
    else:
        logger.warning("newsletters are off: RSS_NEWS_NEWSLETTER_ADDRESS is not set")
    wiring = build_app(
        settings,
        database=database,
        feed_fetcher=feed_fetcher,
        language_model=language_model,
        article_extractor=article_extractor,
        push_sender=push_sender,
        mailbox=mailbox,
        clock=clock,
        starter_folders=STARTER_FOLDERS,
        run_tick_loop=True,
    )
    logger.info(
        "starting web server",
        extra={"host": settings.host, "port": settings.port, "root_path": settings.root_path},
    )
    try:
        # log_config=None keeps uvicorn's loggers on our JSON handler instead of its own format.
        uvicorn.run(wiring.app, host=settings.host, port=settings.port, log_config=None)
    finally:
        feed_fetcher.close()
        article_extractor.close()
        language_model.close()
        if push_sender:
            push_sender.close()
    return 0


def print_password_hash(stdin: TextIO, stdout: TextIO, stderr: TextIO) -> int:
    """Ask for the owner password and print its hash for RSS_NEWS_PASSWORD_HASH.

    At a terminal the password is asked twice without echo; piped in, the first line is read.
    """
    if stdin.isatty():
        password = getpass.getpass("Owner password: ")
        if getpass.getpass("Same password again: ") != password:
            print("The passwords don't match; nothing printed.", file=stderr)
            return 1
    else:
        password = stdin.readline().rstrip("\r\n")
    if not password:
        print("The password must not be empty.", file=stderr)
        return 1
    print(hash_password(password), file=stdout)
    return 0


def print_vapid_key(stdout: TextIO) -> int:
    """Print a new VAPID private key as the line to put in the env file."""
    print(f"RSS_NEWS_VAPID_PRIVATE_KEY={generate_vapid_private_key()}", file=stdout)
    return 0


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(prog="rss-news")
    commands = parser.add_subparsers(dest="command", required=True)
    commands.add_parser("serve", help="run the web server: the API, the PWA and /healthz")
    commands.add_parser("hash-password", help="print the owner password's hash for the env file")
    commands.add_parser("vapid-key", help="print a new VAPID private key for Alerts")
    args = parser.parse_args(argv)
    # These need no settings, so they work before the env file exists.
    if args.command == "hash-password":
        return print_password_hash(sys.stdin, sys.stdout, sys.stderr)
    if args.command == "vapid-key":
        return print_vapid_key(sys.stdout)

    # Log the config error as JSON too; the configured level isn't known until it loads.
    configure_logging("INFO")
    try:
        settings = load_settings(os.environ)
    except ConfigError as error:
        logger.error("invalid configuration: %s", error)
        return 2
    configure_logging(settings.log_level)
    return serve(settings)


if __name__ == "__main__":
    sys.exit(main())
