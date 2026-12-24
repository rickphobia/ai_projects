#!/usr/bin/env python3
"""Runs RickNotes' device tests on the one emulator adb sees, or sums up what several machines ran.

    ricknotes-device-tests.py run --app APP.apk --tests TESTS.apk --part 1/3 --out FOLDER
    ricknotes-device-tests.py report FOLDER --summary PAGE.md

run    Each test class gets its own process, as they share one app: a crash then costs one class. A class that
       fails runs once more, and a test that passes only then counts as "second try". Exit 0 even with failed
       tests: the report decides. The results go to FOLDER/part-1.json, a failed class's output beside it.
report Adds a Markdown summary of every part-*.json in FOLDER to PAGE.md and prints it. Exit 1 when a test failed or
       is missing; those tests are then the last lines, where the home server looks for the names on its task card.

The classes and how many tests each has are read from the source, so a test that silently never ran is seen.
"""

import argparse
import json
import re
import subprocess
import sys
import time
from pathlib import Path

SOURCE = Path(__file__).resolve().parents[2] / "projects/ricknotes/app/src/androidTest/kotlin"
APP = "com.rickphobia.ricknotes"
RUNNER = f"{APP}.test/android.test.InstrumentationTestRunner"
CLASS_TIMEOUT_S = 420
PASSED, SECOND_TRY, FAILED, MISSING = "passed", "second try", "FAILED", "MISSING"


def expected_tests(source: Path = SOURCE) -> dict[str, list[str]]:
    """{class: its test names}, from each file that has tests. A file is named after its class."""
    classes = {}
    for file in sorted(source.rglob("*.kt")):
        names = re.findall(r"^\s*fun (test\w+)\(", file.read_text(), re.MULTILINE)
        if names:
            classes[".".join(file.relative_to(source).with_suffix("").parts)] = names
    return classes


def part_of(classes: dict[str, list[str]], part: int, parts: int) -> list[str]:
    """This machine's share: the classes with most tests are dealt out first, each to the emptiest hand."""
    hands: list[list[str]] = [[] for _ in range(parts)]
    for name in sorted(classes, key=lambda name: (-len(classes[name]), name)):
        min(hands, key=lambda hand: sum(len(classes[one]) for one in hand)).append(name)
    return sorted(hands[part - 1])


def outcomes(output: str) -> dict[str, bool]:
    """{test: passed} from what `am instrument -r` prints. A test that never ended isn't in it."""
    found, test = {}, None
    for line in output.splitlines():
        if named := re.match(r"INSTRUMENTATION_STATUS: test=(\w+)", line):
            test = named[1]
        elif (code := re.match(r"INSTRUMENTATION_STATUS_CODE: (-?\d+)", line)) and code[1] != "1" and test:
            found[test], test = code[1] == "0", None
    return found


def adb(*arguments: str, timeout: int = 180) -> str:
    done = subprocess.run(["adb", *arguments], capture_output=True, timeout=timeout, check=False)
    printed, complaint = done.stdout.decode(errors="replace"), done.stderr.decode(errors="replace")
    if done.returncode:
        raise SystemExit(f"adb {' '.join(arguments[:2])} failed: {(complaint or printed).strip()[-500:]}")
    return printed


def run_class(name: str) -> str:
    try:
        return adb("shell", "am", "instrument", "-w", "-r", "-e", "class", name, RUNNER, timeout=CLASS_TIMEOUT_S)
    except subprocess.TimeoutExpired as late:
        adb("shell", "am", "force-stop", APP)
        return (late.stdout or b"").decode(errors="replace") + f"\nstopped after {CLASS_TIMEOUT_S} s\n"


def results_of(name: str, tests: list[str], out: Path) -> dict[str, str]:
    results = {}
    for attempt in (1, 2):
        printed = run_class(name)
        now = outcomes(printed)
        for test in tests:
            if results.get(test) not in (PASSED, SECOND_TRY):
                good = PASSED if attempt == 1 else SECOND_TRY
                results[test] = MISSING if test not in now else good if now[test] else FAILED
        # Later tests of a class whose process died never ran: the second try gives them their turn.
        if attempt == 1 and all(result == PASSED for result in results.values()):
            break
        (out / f"{name}.{attempt}.txt").write_text(printed)
    return results


def run(app: Path, tests: Path, part: str, out: Path) -> None:
    number, parts = map(int, part.split("/"))
    out.mkdir(parents=True, exist_ok=True)
    adb("install", "-r", str(app))
    adb("install", "-r", "-t", str(tests))
    adb("shell", "appops", "set", APP, "MANAGE_EXTERNAL_STORAGE", "allow")
    classes = expected_tests()
    results = {}
    for name in part_of(classes, number, parts):
        started = time.monotonic()
        results[name] = results_of(name, classes[name], out)
        bad = sum(result in (FAILED, MISSING) for result in results[name].values())
        print(f"{name}: {len(classes[name])} tests, {bad} bad, {time.monotonic() - started:.0f} s", flush=True)
    (out / f"part-{number}.json").write_text(json.dumps(results, indent=1))


def report(folder: Path, summary: Path) -> int:
    results = {}
    for file in sorted(folder.rglob("part-*.json")):
        results.update(json.loads(file.read_text()))
    rows = [
        (name, test, results.get(name, {}).get(test, MISSING))
        for name, tests in expected_tests().items()
        for test in tests
    ]
    count = {kind: sum(row[2] == kind for row in rows) for kind in (PASSED, SECOND_TRY, FAILED, MISSING)}
    bad = count[FAILED] + count[MISSING]
    page = [
        f"## RickNotes device tests: {f'{bad} of {len(rows)} failed' if bad else f'all {len(rows)} passed'}\n",
        ", ".join(f"{number} {kind}" for kind, number in count.items() if number) + "\n",
    ]
    for title, kinds in (("Failed", (FAILED, MISSING)), ("Passed only on the second try", (SECOND_TRY,))):
        if chosen := [row for row in rows if row[2] in kinds]:
            page.append(f"### {title}\n")
            page += [f"- `{name.removeprefix(APP + '.')}.{test}`: {result}" for name, test, result in chosen]
            page.append("")
    page.append("<details><summary>Every test</summary>\n\n| Class | Test | Result |\n|---|---|---|")
    page += [f"| {name.removeprefix(APP + '.')} | {test} | {result} |" for name, test, result in rows]
    page.append("\n</details>")
    with summary.open("a") as file:
        print("\n".join(page), file=file)
    # The failed tests as pytest names them, in the same stream: on stderr they came before the table in GitHub's log.
    for name, test, result in rows:
        if result in (FAILED, MISSING):
            page.append(f"FAILED {name.removeprefix(APP + '.')}::{test}")
    print("\n".join(page))
    return 1 if bad else 0


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest="command", required=True)
    runs = commands.add_parser("run")
    runs.add_argument("--app", type=Path, required=True)
    runs.add_argument("--tests", type=Path, required=True)
    runs.add_argument("--part", required=True, help="which share of the classes, such as 1/3")
    runs.add_argument("--out", type=Path, required=True)
    reports = commands.add_parser("report")
    reports.add_argument("folder", type=Path)
    reports.add_argument("--summary", type=Path, required=True)
    given = parser.parse_args()
    if given.command == "report":
        return report(given.folder, given.summary)
    run(given.app, given.tests, given.part, given.out)
    return 0


if __name__ == "__main__":
    sys.exit(main())
