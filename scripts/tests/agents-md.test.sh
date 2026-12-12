#!/usr/bin/env bash
# Keeps the root rule files small enough for every agent to load: AGENTS.md under 6,000 bytes
# (Codex reads at most 32 KiB of rule files joined, Antigravity 24,000 bytes per file, and every
# session pays for each line), no line over 400 characters in AGENTS.md or CLAUDE.md, and
# CLAUDE.md starting with the line `@AGENTS.md`. It checks the repo, then proves the check fails
# on broken copies. Run: scripts/tests/agents-md.test.sh
set -euo pipefail

repo="$(cd "$(dirname "$0")/../.." && pwd)"
max_bytes=6000
max_line=400
failures=0

# long_lines <file>: prints "<name>:<line>: <length>" for each line over max_line characters.
# Characters, not bytes: bash's ${#line} counts characters under a UTF-8 locale (mawk's length()
# counts bytes, so a line of 201 "é" would wrongly fail). The 201-é self-test below catches a
# machine without the C.UTF-8 locale.
long_lines() {
  local LC_ALL=C.UTF-8 line number=0
  while IFS= read -r line || [[ -n $line ]]; do
    number=$((number + 1))
    if ((${#line} > max_line)); then
      echo "${1##*/}:$number: ${#line}"
    fi
  done <"$1"
}

# check_rules <dir>: prints what is wrong with <dir>/AGENTS.md and <dir>/CLAUDE.md, exit 1 if anything.
check_rules() {
  local dir=$1 bad=0 bytes file long
  bytes=$(wc -c <"$dir/AGENTS.md")
  if ((bytes >= max_bytes)); then
    echo "AGENTS.md is $bytes bytes; keep it under $max_bytes (move detail to the doc for its topic)"
    bad=1
  fi
  for file in AGENTS.md CLAUDE.md; do
    long=$(long_lines "$dir/$file")
    if [[ -n $long ]]; then
      echo "lines over $max_line characters: $long"
      bad=1
    fi
  done
  if [[ $(head -n 1 "$dir/CLAUDE.md") != "@AGENTS.md" ]]; then
    echo "CLAUDE.md's first line must be @AGENTS.md"
    bad=1
  fi
  return "$bad"
}

# expect <pass|fail> <description> <dir>
expect() {
  local want=$1 what=$2 dir=$3 got=pass output
  output=$(check_rules "$dir") || got=fail
  if [[ $got == "$want" ]]; then
    printf 'ok   %s (%s)\n' "$what" "$got"
  else
    printf 'FAIL %s: expected %s, got %s\n%s\n' "$what" "$want" "$got" "$output"
    failures=$((failures + 1))
  fi
}

expect pass "the repo's AGENTS.md and CLAUDE.md" "$repo"

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
# fresh_copy <name>: a copy of the repo's two rule files in its own folder; prints the folder.
fresh_copy() {
  mkdir "$work/$1"
  cp "$repo/AGENTS.md" "$repo/CLAUDE.md" "$work/$1/"
  echo "$work/$1"
}

dir=$(fresh_copy long-line)
printf '%0500d\n' 0 >>"$dir/AGENTS.md"
expect fail "AGENTS.md with a 500-character line" "$dir"

dir=$(fresh_copy long-claude-line)
printf '%0401d\n' 0 >>"$dir/CLAUDE.md"
expect fail "CLAUDE.md with a 401-character line" "$dir"

dir=$(fresh_copy line-at-limit)
printf '%0400d\n' 0 >"$dir/AGENTS.md"
expect pass "a 400-character line" "$dir"

# repeat <text> <count>: prints <text> <count> times, then a newline.
repeat() {
  local out="" i
  for ((i = 0; i < $2; i++)); do out+=$1; done
  printf '%s\n' "$out"
}

dir=$(fresh_copy multibyte-short)
repeat 'é' 201 >>"$dir/AGENTS.md"
expect pass "a line of 201 é (402 bytes, 201 characters)" "$dir"

dir=$(fresh_copy multibyte-long)
repeat 'é' 401 >>"$dir/AGENTS.md"
expect fail "a line of 401 é (401 characters)" "$dir"

dir=$(fresh_copy too-big)
for _ in $(seq 1 100); do printf '%080d\n' 0; done >"$dir/AGENTS.md"
expect fail "AGENTS.md of 8,100 bytes" "$dir"

dir=$(fresh_copy at-limit)
head -c "$max_bytes" /dev/zero | tr '\0' '\n' >"$dir/AGENTS.md"
expect fail "AGENTS.md of exactly $max_bytes bytes" "$dir"

dir=$(fresh_copy no-import)
printf '# CLAUDE.md\n@AGENTS.md\n' >"$dir/CLAUDE.md"
expect fail "CLAUDE.md not starting with @AGENTS.md" "$dir"

if ((failures > 0)); then
  echo "$failures check(s) failed"
  exit 1
fi
echo "all checks passed"
