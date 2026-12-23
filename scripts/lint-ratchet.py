#!/usr/bin/env python3
"""Lint ratchet for file length (>300 lines), Markdown line length (>400 chars), and size switch-offs.

Usage: python3 scripts/lint-ratchet.py [--write-baseline] [--repo DIR] [--baseline PATH]

A file that needs its limit no longer keeps its line in the baseline, at 0: the normal limit holds,
as if the line were gone. --write-baseline clears those lines.
"""

from __future__ import annotations

import argparse
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile

MAX_CODE_LINES = 300
MAX_MD_LINE_CHARS = 400
SECTIONS = ("long_files", "long_markdown_lines", "switch_offs")

CODE_EXTENSIONS = frozenset({
    ".c", ".cjs", ".cpp", ".css", ".gd", ".gdshader", ".go", ".h",
    ".html", ".java", ".js", ".jsx", ".kt", ".kts", ".mjs", ".py",
    ".rs", ".sh", ".sq", ".sqm", ".svelte", ".ts", ".tsx", ".vue",
})

KOTLIN_EXTENSIONS = frozenset({".kt", ".kts"})
ESLINT_EXTENSIONS = frozenset({".cjs", ".js", ".jsx", ".mjs", ".svelte", ".ts", ".tsx", ".vue"})
PYTHON_EXTENSIONS = frozenset({".py"})

KOTLIN_SUPPRESS_RE = re.compile(r"@(?:file\s*:\s*)?Suppress\s*\(([^)]*)\)", re.DOTALL)
KOTLIN_SIZE_RULES = ("LongMethod", "LargeClass", "TooManyFunctions", "LongParameterList", "LongFile")
KOTLIN_RULE_RE = re.compile(r'"(?:' + "|".join(KOTLIN_SIZE_RULES) + r')"')

ESLINT_COMMENT_RE = re.compile(r"(?://[^\n]*|/\*.*?\*/|<!--.*?-->)", re.DOTALL)
ESLINT_DISABLE_RE = re.compile(r"\beslint-disable(?:-(?:next-)?line)?\b(.*)", re.DOTALL)
ESLINT_SIZE_RULES = ("max-lines-per-function", "max-lines")
ESLINT_RULE_RE = re.compile(r"\b(?:" + "|".join(ESLINT_SIZE_RULES) + r")\b")

PYTHON_NOQA_RE = re.compile(r"#\s*(?:(?:ruff|flake8)\s*:\s*)?noqa\b([^\n]*)", re.IGNORECASE)
PYTHON_NOQA_RULES = ("C901", "PLR0915")
PYTHON_NOQA_RULE_RE = re.compile(r"\b(?:" + "|".join(PYTHON_NOQA_RULES) + r")\b")

PYTHON_PYLINT_RE = re.compile(r"#\s*pylint\s*:\s*disable(?:-(?:next|line))?\s*=\s*([^\n#]*)")
PYTHON_PYLINT_RULES = ("too-many-lines",)
PYTHON_PYLINT_RULE_RE = re.compile(r"\b(?:" + "|".join(PYTHON_PYLINT_RULES) + r")\b")

GIT_ENV_STRIP = frozenset({
    "CDPATH",
    "GIT_ALTERNATE_OBJECT_DIRECTORIES",
    "GIT_COMMON_DIR",
    "GIT_DIR",
    "GIT_INDEX_FILE",
    "GIT_OBJECT_DIRECTORY",
    "GIT_WORK_TREE",
})


class RatchetError(Exception):
    """Raised when inputs, git state, files, or the baseline are invalid."""


def run_git(args: list[str], cwd: Path | None = None) -> bytes:
    """Run git with sanitized environment so inherited git/CDPATH vars cannot hijack it."""
    cmd = ["git", *(["-C", str(cwd)] if cwd is not None else []), *args]
    clean_env = {k: v for k, v in os.environ.items() if k not in GIT_ENV_STRIP}
    try:
        proc = subprocess.run(cmd, env=clean_env, stdout=subprocess.PIPE, stderr=subprocess.PIPE, check=False)
    except OSError as exc:
        raise RatchetError(f"failed to run git: {exc}") from exc
    if proc.returncode != 0:
        err = proc.stderr.decode("utf-8", errors="replace").strip()
        raise RatchetError(f"git {' '.join(args)} failed: {err or f'exit {proc.returncode}'}")
    return proc.stdout


def resolve_repo_root(repo_arg: str | None) -> Path:
    """Resolve and validate the git repository root."""
    if repo_arg is not None:
        if not repo_arg.strip():
            raise RatchetError("--repo path must not be empty")
        target = Path(repo_arg)
        if not target.exists() or not target.is_dir():
            raise RatchetError(f"repo path is not an existing directory: {repo_arg}")
        raw = run_git(["rev-parse", "--show-toplevel"], cwd=target)
    else:
        raw = run_git(["rev-parse", "--show-toplevel"])
    out = raw.decode("utf-8")
    out = out[:-1] if out.endswith("\n") else out
    if not out:
        raise RatchetError("could not determine git repository root")
    return Path(out)


def list_tracked_files(repo_root: Path) -> list[str]:
    """List repo-relative paths tracked by git."""
    raw = run_git(["ls-files", "-z"], cwd=repo_root)
    try:
        decoded = raw.decode("utf-8")
    except UnicodeDecodeError as exc:
        raise RatchetError(f"non-UTF-8 tracked path in git index: {exc}") from exc
    return [p for p in decoded.split("\0") if p]


def count_switch_offs(ext: str, text: str) -> int:
    """Count size-rule suppression annotations/comments in a source file."""
    total = 0
    if ext in KOTLIN_EXTENSIONS:
        for match in KOTLIN_SUPPRESS_RE.finditer(text):
            total += len(KOTLIN_RULE_RE.findall(match.group(1)))
    elif ext in ESLINT_EXTENSIONS:
        for match in ESLINT_COMMENT_RE.finditer(text):
            disable = ESLINT_DISABLE_RE.search(match.group(0))
            if not disable:
                continue
            body = re.split(r"\s--(?:\s|$)", disable.group(1), maxsplit=1)[0]
            total += len(ESLINT_RULE_RE.findall(body))
    elif ext in PYTHON_EXTENSIONS:
        for match in PYTHON_NOQA_RE.finditer(text):
            total += len(PYTHON_NOQA_RULE_RE.findall(match.group(1)))
        for match in PYTHON_PYLINT_RE.finditer(text):
            total += len(PYTHON_PYLINT_RULE_RE.findall(match.group(1)))
    return total


def scan_repo(repo_root: Path) -> dict[str, dict[str, int]]:
    """Scan all tracked files and return sorted counts by section."""
    counts: dict[str, dict[str, int]] = {section: {} for section in SECTIONS}
    for rel_path in list_tracked_files(repo_root):
        full_path = repo_root / rel_path
        if full_path.is_symlink() or not full_path.exists() or not full_path.is_file():
            continue
        ext = Path(rel_path).suffix.lower()
        if ext != ".md" and ext not in CODE_EXTENSIONS:
            continue
        try:
            with full_path.open("r", encoding="utf-8", newline=None) as fh:
                lines = [line.rstrip("\r\n") for line in fh]
        except (OSError, UnicodeDecodeError) as exc:
            raise RatchetError(f"cannot read tracked file {rel_path}: {exc}") from exc

        if ext == ".md":
            long_md = sum(1 for line in lines if len(line) > MAX_MD_LINE_CHARS)
            if long_md > 0:
                counts["long_markdown_lines"][rel_path] = long_md
        else:
            if len(lines) > MAX_CODE_LINES:
                counts["long_files"][rel_path] = len(lines)
            switch_offs = count_switch_offs(ext, "\n".join(lines))
            if switch_offs > 0:
                counts["switch_offs"][rel_path] = switch_offs
    return {section: dict(sorted(counts[section].items())) for section in SECTIONS}


def load_baseline(path: Path) -> dict[str, dict[str, int]]:
    """Load and strictly validate a baseline JSON file."""
    if not path.exists() or not path.is_file():
        raise RatchetError(f"baseline file missing or not a regular file: {path}")
    try:
        raw = path.read_text(encoding="utf-8")
    except (OSError, UnicodeDecodeError) as exc:
        raise RatchetError(f"cannot read baseline file {path}: {exc}") from exc
    if not raw.strip():
        raise RatchetError(f"baseline file is empty: {path}")
    try:
        data = json.loads(raw)
    except json.JSONDecodeError as exc:
        raise RatchetError(f"baseline file is invalid JSON ({path}): {exc}") from exc

    if not isinstance(data, dict) or set(data.keys()) != set(SECTIONS):
        raise RatchetError(f"baseline file {path} must be a JSON object with keys {list(SECTIONS)}")

    validated: dict[str, dict[str, int]] = {}
    for section in SECTIONS:
        entries = data[section]
        if not isinstance(entries, dict):
            raise RatchetError(f"baseline section '{section}' must be a JSON object")
        clean_entries: dict[str, int] = {}
        for rel_path, count in entries.items():
            if not isinstance(rel_path, str) or not rel_path:
                raise RatchetError(f"baseline section '{section}' has an invalid file key")
            if not isinstance(count, int) or isinstance(count, bool) or count < 0:
                raise RatchetError(f"baseline entry {section}[{rel_path!r}] must be a whole number, 0 or more")
            clean_entries[rel_path] = count
        validated[section] = clean_entries
    return validated


def write_baseline(path: Path, data: dict[str, dict[str, int]]) -> None:
    """Atomically write the baseline JSON with sorted keys, each number on a line of its own.

    Git can't merge changes to touching lines. Here a file name always stands between two numbers, so
    two branches that lower different files' limits merge.
    """
    if path.exists() and path.is_dir():
        raise RatchetError(f"baseline path is a directory: {path}")
    payload = json.dumps(data, indent=2, sort_keys=True, ensure_ascii=False) + "\n"
    payload = re.sub(r'^(    ".*":) (\d+,?)$', r"\1\n      \2", payload, flags=re.MULTILINE)
    try:
        path.parent.mkdir(parents=True, exist_ok=True)
        fd, tmp_name = tempfile.mkstemp(prefix=".lint-baseline-", suffix=".tmp", dir=str(path.parent))
        try:
            with os.fdopen(fd, "w", encoding="utf-8") as fh:
                fh.write(payload)
            os.replace(tmp_name, path)
        except BaseException:
            if os.path.exists(tmp_name):
                os.unlink(tmp_name)
            raise
    except OSError as exc:
        raise RatchetError(f"cannot write baseline file {path}: {exc}") from exc


def parse_args(argv: list[str]) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Enforce a ratchet on long files, long Markdown lines, and size-rule switch-offs."
    )
    parser.add_argument("--write-baseline", action="store_true", help="Write the baseline JSON.")
    parser.add_argument("--repo", default=None, help="Git repository path (default: current repo).")
    parser.add_argument("--baseline", default=None, help="Baseline JSON path.")
    return parser.parse_args(argv)


def main(argv: list[str]) -> int:
    args = parse_args(argv)
    try:
        repo_root = resolve_repo_root(args.repo)
        if args.baseline is not None:
            if not args.baseline.strip():
                raise RatchetError("--baseline path must not be empty")
            baseline_path = Path(args.baseline)
        else:
            baseline_path = repo_root / "scripts" / "lint-baseline.json"
        current = scan_repo(repo_root)
        if args.write_baseline:
            write_baseline(baseline_path, current)
            print(f"Wrote baseline: {baseline_path}")
            return 0
        baseline = load_baseline(baseline_path)
    except RatchetError as exc:
        print(f"error: {exc}", file=sys.stderr)
        return 1

    regressions: list[tuple[str, str, int, int]] = []
    tightened: list[tuple[str, str, int, int]] = []
    for section in SECTIONS:
        for rel_path in sorted(set(baseline[section]) | set(current[section])):
            base_val = baseline[section].get(rel_path, 0)
            cur_val = current[section].get(rel_path, 0)
            if cur_val > base_val:
                regressions.append((section, rel_path, base_val, cur_val))
            elif cur_val < base_val:
                tightened.append((section, rel_path, base_val, cur_val))

    if regressions:
        for section, rel_path, base_val, cur_val in regressions:
            print(f"FAIL {section} {rel_path}: baseline={base_val} current={cur_val}", file=sys.stderr)
        return 1

    if tightened:
        for section, rel_path, base_val, cur_val in tightened:
            print(f"TIGHTENED {section} {rel_path}: baseline={base_val} current={cur_val}")
        if os.environ.get("CI", "").lower() == "true":
            print(
                "Baseline can be tightened; run `python3 scripts/lint-ratchet.py` "
                "and commit the updated baseline.",
                file=sys.stderr,
            )
            return 1
        try:
            write_baseline(baseline_path, {
                section: {**dict.fromkeys(baseline[section], 0), **current[section]} for section in SECTIONS
            })
        except RatchetError as exc:
            print(f"error: {exc}", file=sys.stderr)
            return 1
        print(f"Updated baseline: {baseline_path}")
        return 0

    print("lint-ratchet: ok")
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
