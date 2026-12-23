#!/usr/bin/env bash
# Tests scripts/lint-ratchet.py against throwaway git repos and against this repo.
# Run: scripts/tests/lint-ratchet.test.sh
set -euo pipefail
# GitHub Actions exports CI=true to every step; the local-mode cases below must not inherit it.
unset CI

repo="$(CDPATH='' cd -- "$(dirname "$0")/../.." && pwd)"
script="$repo/scripts/lint-ratchet.py"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
failures=0

pass() { printf 'ok   %s\n' "$1"; }
fail() {
  printf 'FAIL %s\n     %s\n' "$1" "$2"
  failures=$((failures + 1))
}

# run_case <desc> <want_exit> <want_substr> <cmd...>
run_case() {
  local desc=$1 want_exit=$2 want_sub=$3 out code=0
  shift 3
  out="$("$@" 2>&1)" || code=$?
  if [[ $code != "$want_exit" ]]; then
    fail "$desc" "expected exit $want_exit, got $code; output: $out"
    return
  fi
  if [[ -n $want_sub && $out != *"$want_sub"* ]]; then
    fail "$desc" "expected output containing '$want_sub'; got: $out"
    return
  fi
  pass "$desc"
}

write_lines() { # write_lines <file> <count>
  python3 -c 'import sys; open(sys.argv[1], "w", encoding="utf-8").write("x = 1\n" * int(sys.argv[2]))' "$1" "$2"
}

write_repeat() { # write_repeat <file> <char> <count>
  python3 -c 'import sys; open(sys.argv[1], "w", encoding="utf-8").write(sys.argv[2] * int(sys.argv[3]) + "\n")' "$1" "$2" "$3"
}

new_repo() { # new_repo <dir>
  mkdir -p "$1/scripts" "$1/src"
  git -C "$1" init -q
  git -C "$1" config user.email "test@example.invalid"
  git -C "$1" config user.name "Test"
}

# 1. Core ratchet behavior in a fresh git repo.
r1="$work/repo1"
new_repo "$r1"
write_lines "$r1/src/already_long.py" 320
write_lines "$r1/src/at_limit.py" 300
write_lines "$r1/docs.md" 301
printf 'ok\n' >"$r1/src/ok.kt"
git -C "$r1" add -A

run_case "write initial baseline" 0 "Wrote baseline" python3 "$script" --repo "$r1" --write-baseline
run_case "clean pass on baselined repo (300-line code and 301-line md allowed)" 0 "ok" python3 "$script" --repo "$r1"
run_case "clean pass with CI=true" 0 "ok" env CI=true python3 "$script" --repo "$r1"

# +10 lines on a file already over 300 fails and names file, kind, baseline, current.
write_lines "$r1/src/already_long.py" 330
run_case "+10 lines on file over 300 fails" 1 "FAIL long_files src/already_long.py: baseline=320 current=330" \
  python3 "$script" --repo "$r1"
write_lines "$r1/src/already_long.py" 320

# New 301-line code file fails.
write_lines "$r1/src/new_long.ts" 301
git -C "$r1" add src/new_long.ts
run_case "new 301-line code file fails" 1 "FAIL long_files src/new_long.ts: baseline=0 current=301" \
  python3 "$script" --repo "$r1"
git -C "$r1" rm -qf src/new_long.ts

# Untracked long code file is ignored.
write_lines "$r1/src/untracked_long.py" 450
run_case "untracked file is ignored" 0 "ok" python3 "$script" --repo "$r1"
rm -f "$r1/src/untracked_long.py"

# Markdown line length boundaries (ASCII and multibyte UTF-8).
write_repeat "$r1/md_exact.md" "a" 400
git -C "$r1" add md_exact.md
run_case "400-char Markdown line passes" 0 "ok" python3 "$script" --repo "$r1"

write_repeat "$r1/md_exact.md" "a" 401
run_case "401-char Markdown line fails" 1 "FAIL long_markdown_lines md_exact.md: baseline=0 current=1" \
  python3 "$script" --repo "$r1"

write_repeat "$r1/md_exact.md" "é" 400
run_case "multibyte 400-char Markdown line passes (800 bytes)" 0 "ok" python3 "$script" --repo "$r1"

write_repeat "$r1/md_exact.md" "é" 401
run_case "multibyte 401-char Markdown line fails" 1 "FAIL long_markdown_lines md_exact.md: baseline=0 current=1" \
  python3 "$script" --repo "$r1"
git -C "$r1" rm -qf md_exact.md

# Switch-offs: Kotlin, ESLint, Python (and unrelated suppressions pass).
printf '@Suppress("DEPRECATION")\nclass Ok\n' >"$r1/src/ok.kt"
printf '// eslint-disable-next-line no-console\nconsole.log(1)\n' >"$r1/src/ok.ts"
printf 'x = 1  # noqa: E501\n# pylint: disable=missing-docstring\n' >"$r1/src/ok_sw.py"
git -C "$r1" add src/ok.kt src/ok.ts src/ok_sw.py
run_case "unrelated lint suppressions pass" 0 "ok" python3 "$script" --repo "$r1"

printf '@Suppress("DEPRECATION", "LongMethod")\nclass Bad\n' >"$r1/src/ok.kt"
run_case "Kotlin @Suppress size rule fails" 1 "FAIL switch_offs src/ok.kt: baseline=0 current=1" \
  python3 "$script" --repo "$r1"
printf 'class Ok\n' >"$r1/src/ok.kt"

printf '/* eslint-disable max-lines, max-lines-per-function */\nexport const x = 1\n' >"$r1/src/ok.ts"
run_case "ESLint max-lines switch-off fails" 1 "FAIL switch_offs src/ok.ts: baseline=0 current=2" \
  python3 "$script" --repo "$r1"
printf 'export const x = 1\n' >"$r1/src/ok.ts"

printf 'def f():  # noqa: E501, C901\n    pass\n# pylint: disable=too-many-lines\n' >"$r1/src/ok_sw.py"
run_case "Python noqa C901 and pylint too-many-lines fail" 1 "FAIL switch_offs src/ok_sw.py: baseline=0 current=2" \
  python3 "$script" --repo "$r1"
printf 'x = 1\n' >"$r1/src/ok_sw.py"

# Shortening a long file fails in CI=true without rewriting, then passes locally and lowers baseline.
write_lines "$r1/src/already_long.py" 310
before_ci="$(cat "$r1/scripts/lint-baseline.json")"
run_case "shortened file fails with CI=true" 1 "python3 scripts/lint-ratchet.py" \
  env CI=true python3 "$script" --repo "$r1"
after_ci="$(cat "$r1/scripts/lint-baseline.json")"
if [[ $before_ci == "$after_ci" ]]; then
  pass "CI=true does not rewrite baseline"
else
  fail "CI=true does not rewrite baseline" "baseline was modified"
fi

run_case "shortened file passes locally and tightens baseline" 0 "TIGHTENED long_files src/already_long.py: baseline=320 current=310" \
  python3 "$script" --repo "$r1"
limit() { python3 -c 'import json, sys; print(json.load(open(sys.argv[1]))["long_files"].get("src/already_long.py", "gone"))' "$r1/scripts/lint-baseline.json"; }
if [[ $(limit) == 310 ]]; then
  pass "baseline JSON updated to 310"
else
  fail "baseline JSON updated to 310" "unexpected baseline: $(cat "$r1/scripts/lint-baseline.json")"
fi
run_case "CI=true passes after baseline tightened" 0 "ok" env CI=true python3 "$script" --repo "$r1"

# A file back under the normal limit keeps its line, at 0. That is no exception: the normal limit
# holds, as if the line were gone.
write_lines "$r1/src/already_long.py" 250
run_case "file back under the limit tightens" 0 "TIGHTENED long_files src/already_long.py: baseline=310 current=0" \
  python3 "$script" --repo "$r1"
if [[ $(limit) == 0 ]]; then pass "its limit drops to 0"; else fail "its limit drops to 0" "got: $(limit)"; fi
run_case "a file at 0 with 250 lines passes in CI" 0 "ok" env CI=true python3 "$script" --repo "$r1"
write_lines "$r1/src/already_long.py" 300
run_case "a file at 0 with 300 lines passes" 0 "ok" env CI=true python3 "$script" --repo "$r1"
write_lines "$r1/src/already_long.py" 301
run_case "a file at 0 with 301 lines fails" 1 "FAIL long_files src/already_long.py: baseline=0 current=301" \
  python3 "$script" --repo "$r1"
write_lines "$r1/src/already_long.py" 310
python3 "$script" --repo "$r1" --write-baseline >/dev/null

# Deleted baselined file tightens to 0; --write-baseline clears the line.
git -C "$r1" rm -qf src/already_long.py
run_case "deleted baselined file fails with CI=true" 1 "TIGHTENED long_files src/already_long.py: baseline=310 current=0" \
  env CI=true python3 "$script" --repo "$r1"
run_case "deleted baselined file tightens locally" 0 "TIGHTENED long_files src/already_long.py: baseline=310 current=0" \
  python3 "$script" --repo "$r1"
if [[ $(limit) == 0 ]]; then pass "deleted file's limit drops to 0"; else fail "deleted file's limit drops to 0" "got: $(limit)"; fi
run_case "a file at 0 that no longer exists passes in CI" 0 "ok" env CI=true python3 "$script" --repo "$r1"
python3 "$script" --repo "$r1" --write-baseline >/dev/null
if [[ $(limit) == gone ]]; then pass "--write-baseline clears a limit of 0"; else fail "--write-baseline clears a limit of 0" "got: $(limit)"; fi

# File names with spaces and a trailing newline.
write_lines "$r1/src/my spaced file.py" 305
nl_name=$'src/trailing-nl.py\n'
write_lines "$r1/$nl_name" 304
git -C "$r1" add -- "src/my spaced file.py" "$nl_name"
run_case "baseline handles spaces and trailing newline in filename" 0 "Wrote baseline" \
  python3 "$script" --repo "$r1" --write-baseline
run_case "check passes with spaces and trailing newline in filename" 0 "ok" \
  python3 "$script" --repo "$r1"
write_lines "$r1/src/my spaced file.py" 306
run_case "spaced filename regression detected" 1 "FAIL long_files src/my spaced file.py: baseline=305 current=306" \
  python3 "$script" --repo "$r1"
git -C "$r1" rm -qf -- "src/my spaced file.py" "$nl_name"
python3 "$script" --repo "$r1" --write-baseline >/dev/null

# 2. Missing, empty, invalid, and malformed baselines fail loudly.
run_case "missing baseline fails" 1 "missing" \
  python3 "$script" --repo "$r1" --baseline "$work/no-such-baseline.json"
: >"$work/empty.json"
run_case "empty baseline fails" 1 "empty" \
  python3 "$script" --repo "$r1" --baseline "$work/empty.json"
printf '{not valid json' >"$work/invalid.json"
run_case "invalid JSON baseline fails" 1 "invalid JSON" \
  python3 "$script" --repo "$r1" --baseline "$work/invalid.json"
printf '{"long_files": {}}\n' >"$work/missing_keys.json"
run_case "baseline missing required keys fails" 1 "must be a JSON object with keys" \
  python3 "$script" --repo "$r1" --baseline "$work/missing_keys.json"
printf '{"long_files": {"a.py": true}, "long_markdown_lines": {}, "switch_offs": {}}\n' >"$work/bool_val.json"
run_case "baseline boolean count fails" 1 "whole number, 0 or more" \
  python3 "$script" --repo "$r1" --baseline "$work/bool_val.json"
printf '{"long_files": {"a.py": -5}, "long_markdown_lines": {}, "switch_offs": {}}\n' >"$work/neg_val.json"
run_case "baseline negative count fails" 1 "whole number, 0 or more" \
  python3 "$script" --repo "$r1" --baseline "$work/neg_val.json"

# 3. Odd inputs: empty/whitespace args, relative paths, ~, symlinks, .. after symlink,
#    nonexistent paths, damaged files, and inherited CDPATH/GIT_DIR/GIT_WORK_TREE.
run_case "empty --repo fails" 1 "must not be empty" python3 "$script" --repo ""
run_case "whitespace --repo fails" 1 "must not be empty" python3 "$script" --repo "   "
run_case "empty --baseline fails" 1 "must not be empty" python3 "$script" --repo "$r1" --baseline ""
run_case "whitespace --baseline fails" 1 "must not be empty" python3 "$script" --repo "$r1" --baseline "  "
tilde='~'
run_case "tilde --repo refused literally" 1 "not an existing directory" python3 "$script" --repo "${tilde}/definitely-missing-repo"
run_case "tilde --baseline refused literally" 1 "missing" python3 "$script" --repo "$r1" --baseline "${tilde}/definitely-missing.json"
run_case "nonexistent --repo fails" 1 "not an existing directory" python3 "$script" --repo "$work/does-not-exist"
run_case "non-git dir --repo fails" 1 "git rev-parse" python3 "$script" --repo "$work"

# Relative paths work when valid.
# shellcheck disable=SC2016 # $1 and $2 expand in the inner shell
run_case "relative --repo and --baseline pass" 0 "ok" \
  bash -c 'cd "$1" && python3 "$2" --repo ./repo1 --baseline ./repo1/scripts/lint-baseline.json' _ "$work" "$script"

# Symlinks: tracked dir symlink & tracked file symlink skipped; broken baseline symlink & .. after symlink fail.
mkdir -p "$work/outside"
write_lines "$work/outside/huge.py" 500
ln -s "$work/outside" "$r1/dir_link"
ln -s "$work/outside/huge.py" "$r1/src/file_link.py"
git -C "$r1" add dir_link src/file_link.py
run_case "tracked symlinks (dir and file) are skipped safely" 0 "ok" python3 "$script" --repo "$r1"
git -C "$r1" rm -qf dir_link src/file_link.py

ln -s "$work/nowhere" "$work/broken_link"
run_case "broken symlink --baseline fails" 1 "missing" python3 "$script" --repo "$r1" --baseline "$work/broken_link"
ln -s "$work/outside" "$work/dir_sym"
run_case ".. after symlink to non-git parent fails" 1 "git rev-parse" python3 "$script" --repo "$work/dir_sym/.."
run_case ".. after broken symlink fails" 1 "not an existing directory" python3 "$script" --repo "$work/broken_link/.."

# Damaged (non-UTF-8) tracked file fails loudly.
python3 -c 'import sys; open(sys.argv[1], "wb").write(b"\xff\xfe\x00\n")' "$r1/src/damaged.py"
git -C "$r1" add src/damaged.py
run_case "damaged non-UTF-8 tracked file fails loudly" 1 "cannot read tracked file" python3 "$script" --repo "$r1"
git -C "$r1" rm -qf src/damaged.py

# Inherited CDPATH, GIT_DIR, GIT_WORK_TREE cannot hijack the check.
r2="$work/other_repo"
new_repo "$r2"
write_lines "$r2/src/bomb.py" 400
git -C "$r2" add -A
run_case "inherited CDPATH/GIT_DIR/GIT_WORK_TREE do not hijack repo" 0 "ok" \
  env CDPATH="$work" GIT_DIR="$r2/.git" GIT_WORK_TREE="$r2" python3 "$script" --repo "$r1"

# 4. Real repository passes under CI=true.
run_case "real repository passes lint-ratchet under CI=true" 0 "ok" \
  env CI=true python3 "$script" --repo "$repo"

if ((failures > 0)); then
  echo "$failures failed"
  exit 1
fi
echo "all passed"
