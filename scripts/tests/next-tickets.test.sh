#!/usr/bin/env bash
# Tests scripts/next-tickets.sh against a throwaway repo of fixture tickets, with `claude` and
# `gh` replaced by stubs, so nothing real is started. Run: scripts/tests/next-tickets.test.sh
set -euo pipefail

script="$(cd "$(dirname "$0")/.." && pwd)/next-tickets.sh"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
failures=0

check() { # check <description> <expected substring> <actual text>
  if [[ $3 == *"$2"* ]]; then
    printf 'ok   %s\n' "$1"
  else
    printf 'FAIL %s\n     expected to find: %s\n' "$1" "$2"
    failures=$((failures + 1))
  fi
}

ticket() { # ticket <file> <status> <blocked by> <touches> [extra line]
  cat >"$work/repo/projects/fixture/docs/tickets/$1" <<EOF
# $1

**What to build:** something.

**Blocked by:** $3

**Status:** $2

**Touches:** $4
${5:-}

- [ ] it works
EOF
}

# Stubs: `claude agents --json` reports one running background session of this project and one
# of another; `claude --bg` logs its arguments; `gh` logs its arguments and reports open PRs.
mkdir -p "$work/bin" "$work/repo/projects/fixture/docs/tickets"
cat >"$work/bin/claude" <<'EOF'
#!/usr/bin/env bash
if [[ $1 == agents ]]; then
  if [[ -n ${CLAUDE_AGENTS_LOG:-} ]]; then printf '%s\n' "$*" >>"$CLAUDE_AGENTS_LOG"; fi
  if [[ -n ${CLAUDE_FAIL:-} ]]; then
    echo "claude: auth expired" >&2
    exit 1
  fi
  if [[ -n ${CLAUDE_AGENTS_JSON+set} ]]; then
    printf '%s\n' "$CLAUDE_AGENTS_JSON"
  else
    echo '[{"kind":"background","state":"blocked","name":"fixture-07"},
           {"kind":"background","state":"working","name":"other-03"},
           {"kind":"background","state":"done","name":"fixture-04"},
           {"kind":"interactive","state":null,"name":"fixture-02"}]'
  fi
else
  printf '%s|' "$@" >>"$CLAUDE_STUB_LOG"
  # Record anything the session would read from stdin: it would land in its prompt.
  if IFS= read -r -t 1 line; then printf 'stdin:%s|' "$line" >>"$CLAUDE_STUB_LOG"; fi
  # An effort variable in the session's environment would beat its --effort flag.
  printf 'caller-env:%s%s%s|' "${CLAUDE_CODE_EFFORT_LEVEL:-}" "${CLAUDE_EFFORT:-}" "${BOARD_OWNER:-}" >>"$CLAUDE_STUB_LOG"
  echo >>"$CLAUDE_STUB_LOG"
fi
EOF
cat >"$work/bin/gh" <<'EOF'
#!/usr/bin/env bash
if [[ -n ${GH_STUB_LOG:-} ]]; then printf '%s\n' "$*" >>"$GH_STUB_LOG"; fi
if [[ -n ${GH_FAIL:-} ]]; then
  echo "gh: rate limited" >&2
  exit 1
fi
printf '%s\n' "${GH_OPEN_PRS:-}"
EOF
# `systemd-run` logs its options, then runs the command after them.
cat >"$work/bin/systemd-run" <<'EOF'
#!/usr/bin/env bash
options=()
while [[ $1 != claude ]]; do options+=("$1"); shift; done
printf 'scope:%s|' "${options[*]}" >>"$CLAUDE_STUB_LOG"
exec "$@"
EOF
chmod +x "$work/bin/claude" "$work/bin/gh" "$work/bin/systemd-run"
export PATH="$work/bin:$PATH" CLAUDE_STUB_LOG="$work/claude.log" GH_STUB_LOG="$work/gh.log" \
  NEXT_TICKETS_FAILURE_FILE="$work/state/failures"
# A limit high enough that only the ticket rules decide; the limits have their own checks below.
export NEXT_TICKETS_REF=main NEXT_TICKETS_FETCH=0 NEXT_TICKETS_MAX_SESSIONS=10

ticket 01-skeleton.md "done" "None (can start immediately)" "everything"
ticket 02-alpha.md ready "01 (Skeleton)" "Alpha, Night"
ticket 03-beta.md ready "01 (Skeleton)" "Beta (x, y), night"
ticket 04-gamma.md ready "01" "Gamma" "**Effort:** medium"
ticket 05-delta.md ready "02 (Alpha)" "Delta"
ticket 06-epsilon.md "in review (waiting on the owner)" "01" "Epsilon"
ticket 07-zeta.md ready "None (can start immediately)" "Zeta"
ticket 08-eta.md ready "01" "Eta"
ticket 09-theta.md ready "01 (Full army and 10 waves)" "Theta"
git -C "$work/repo" init -q -b main
git -C "$work/repo" -c user.name=t -c user.email=t@t add -A
git -C "$work/repo" -c user.name=t -c user.email=t@t commit -q -m tickets
git -C "$work/repo" branch fixture/08-eta

cd "$work/repo"
plan="$("$script" fixture --dry-run)"
echo "$plan"
echo
check "a done ticket is skipped" "01 skeleton                                 done" "$plan"
check "an unblocked ticket starts at low effort" "02 alpha                                    START (effort low)" "$plan"
check "a ticket sharing an area (any case) is held back" "03 beta                                     held back, touches 'night' with 02" "$plan"
check "the Effort field sets the effort" "04 gamma                                    START (effort medium)" "$plan"
check "a finished background session doesn't count as running" "04 gamma" "$plan"
check "a ticket with an unfinished blocker waits" "05 delta                                    waiting on 02" "$plan"
check "only ready tickets start" "06 epsilon                                  status 'in review (waiting on the owner)'" "$plan"
check "a running background session is in progress" "07 zeta                                     in progress: background session fixture-07" "$plan"
check "a local ticket branch is in progress" "08 eta                                      in progress: branch fixture/08-eta" "$plan"
check "numbers inside a blocker's title are ignored" "09 theta                                    START (effort low)" "$plan"
check "the command names the session and the ticket" "--name fixture-02 --model claude-opus-5-6 --effort low --permission-mode auto" "$plan"
check "a dry run starts nothing" "Dry run: nothing started." "$plan"
if [[ -e $CLAUDE_STUB_LOG ]]; then
  echo "FAIL the dry run launched a session"
  failures=$((failures + 1))
else
  echo "ok   no session was launched by the dry run"
fi

only="$("$script" fixture 3 --dry-run)"
check "naming a ticket considers only that ticket" "03 beta                                     START (effort low)" "$only"

# Started from a chat whose shell sets its own effort, as Remote Control sessions do.
CLAUDE_CODE_EFFORT_LEVEL=high CLAUDE_EFFORT=high BOARD_OWNER=job:timer "$script" fixture --yes >/dev/null
launched="$(cat "$CLAUDE_STUB_LOG")"
if [[ $launched != *"caller-env:|"* ]]; then
  echo "FAIL the caller's effort or BOARD_OWNER variables reach the ticket session"
  failures=$((failures + 1))
else
  echo "ok   the caller's effort and BOARD_OWNER variables don't reach the ticket session"
fi
check "--yes launches ticket 02 in the background" "--bg|--name|fixture-02|--model|claude-opus-5-6|--effort|low|--permission-mode|auto|/implement projects/fixture/docs/tickets/02-alpha.md (work on branch fixture/02-alpha)|" "$launched"
check "--yes launches ticket 04 at medium" "--name|fixture-04|--model|claude-opus-5-6|--effort|medium|" "$launched"
check "--yes launches ticket 09" "--name|fixture-09|" "$launched"
count=$(grep -c . "$CLAUDE_STUB_LOG")
check "exactly 3 sessions were launched" "3" "$count"
check "each session starts in its own systemd scope" "scope:--user --scope --quiet --collect -p OOMPolicy=continue|--bg|--name|fixture-02|" "$launched"

rm "$CLAUDE_STUB_LOG"
NEXT_TICKETS_OWN_SCOPE=0 "$script" fixture 2 --yes >/dev/null
unscoped="$(cat "$CLAUDE_STUB_LOG")"
check "NEXT_TICKETS_OWN_SCOPE=0 still launches the session" "--bg|--name|fixture-02|" "$unscoped"
if [[ $unscoped == *scope:* ]]; then
  echo "FAIL NEXT_TICKETS_OWN_SCOPE=0 still used systemd-run"
  failures=$((failures + 1))
else
  echo "ok   NEXT_TICKETS_OWN_SCOPE=0 starts the session directly"
fi

# after-merge.sh runs next-tickets.sh inside a loop reading project names from stdin; a launched
# session must not read the next name as part of its prompt.
rm "$CLAUDE_STUB_LOG"
printf 'other-project\n' | "$script" fixture --yes >/dev/null
piped="$(cat "$CLAUDE_STUB_LOG")"
if [[ $piped == *stdin:* ]]; then
  echo "FAIL a launched session read the caller's stdin"
  failures=$((failures + 1))
else
  echo "ok   a launched session doesn't read the caller's stdin"
fi

declined="$(echo n | "$script" fixture)"
check "answering no starts nothing" "Nothing started." "$declined"

# Machine-wide limit: 2 sessions are live (fixture-07, other-03), so a limit of 3 leaves one slot.
busy="$(NEXT_TICKETS_MAX_SESSIONS=3 "$script" fixture --dry-run)"
check "the machine limit starts what fits" "02 alpha                                    START (effort low)" "$busy"
check "the machine limit holds back the rest" "04 gamma                                    held back, machine busy (2 ticket session(s) running, limit 3)" "$busy"
full="$(NEXT_TICKETS_MAX_SESSIONS=2 "$script" fixture --dry-run)"
check "a full machine starts nothing" "Nothing to start." "$full"
bad="$(NEXT_TICKETS_MAX_SESSIONS=many "$script" fixture --dry-run 2>&1 || true)"
check "a non-number limit is refused" "NEXT_TICKETS_MAX_SESSIONS must be a number" "$bad"

# Project limit: only this project's live session (fixture-07) counts against .max-parallel.
echo 2 >projects/fixture/docs/tickets/.max-parallel
git add projects/fixture/docs/tickets/.max-parallel && git -c user.name=t -c user.email=t@t commit -q -m limit
capped="$(env -u NEXT_TICKETS_MAX_SESSIONS "$script" fixture --dry-run)" # so the default, 5, applies
check "RickNotes may run three" "3" "$(cat "${script%/*}/../projects/ricknotes/docs/tickets/.max-parallel")"
check "the project limit starts what fits" "02 alpha                                    START (effort low)" "$capped"
check "the project limit holds back the rest" "04 gamma                                    held back, machine busy (2 ticket session(s) running, limit 5; 1 of fixture's, limit 2)" "$capped"

# gh pr list asks for --limit 200.
check "gh pr list passes --limit 200" "--limit 200" "$(cat "$GH_STUB_LOG")"

# Failing gh or claude exits non-zero, prints why, and starts nothing.
rm -f "$CLAUDE_STUB_LOG" "$NEXT_TICKETS_FAILURE_FILE"
status=0
gh_err="$(GH_FAIL=1 "$script" fixture --yes 2>&1)" || status=$?
check "a failing gh makes next-tickets exit non-zero" "1" "$status"
check "a failing gh explains what failed" "gh pr list" "$gh_err"
if [[ -e $CLAUDE_STUB_LOG ]]; then
  echo "FAIL a failing gh still launched a session"
  failures=$((failures + 1))
else
  echo "ok   a failing gh starts nothing"
fi

rm -f "$CLAUDE_STUB_LOG" "$NEXT_TICKETS_FAILURE_FILE"
status=0
claude_err="$(CLAUDE_FAIL=1 "$script" fixture --yes 2>&1)" || status=$?
check "a failing claude makes next-tickets exit non-zero" "1" "$status"
check "a failing claude explains what failed" "could not list sessions (claude agents" "$claude_err"
if [[ -e $CLAUDE_STUB_LOG ]]; then
  echo "FAIL a failing claude still launched a session"
  failures=$((failures + 1))
else
  echo "ok   a failing claude starts nothing"
fi

rm -f "$CLAUDE_STUB_LOG" "$NEXT_TICKETS_FAILURE_FILE"
status=0
bad_json_err="$(CLAUDE_AGENTS_JSON='not-json' "$script" fixture --yes 2>&1)" || status=$?
check "malformed claude JSON exits non-zero" "1" "$status"
check "malformed claude JSON explains what failed" "could not list sessions (claude agents" "$bad_json_err"

# Failure counter: 4 failures followed by a success resets the count; 5 in a row stops.
rm -f "$NEXT_TICKETS_FAILURE_FILE" "$CLAUDE_STUB_LOG"
for _ in 1 2 3 4; do
  GH_FAIL=1 "$script" fixture --dry-run >/dev/null 2>&1 || true
done
check "4 failures are recorded in the failure file" "4" "$(cat "$NEXT_TICKETS_FAILURE_FILE" 2>/dev/null || true)"
"$script" fixture --dry-run >/dev/null
check "a successful run resets the failure count" "0" "$(cat "$NEXT_TICKETS_FAILURE_FILE" 2>/dev/null || true)"

for i in 1 2 3 4; do
  out="$(GH_FAIL=1 "$script" fixture --dry-run 2>&1 || true)"
  if [[ $out == *"stopped after 5"* ]]; then
    printf 'FAIL stopped early on failure %s\n' "$i"
    failures=$((failures + 1))
  else
    printf 'ok   failure %s does not stop early\n' "$i"
  fi
done
status=0
out5="$(GH_FAIL=1 "$script" fixture --yes 2>&1)" || status=$?
check "5th consecutive failure exits non-zero" "1" "$status"
check "5th consecutive failure prints one notification line" "1" "$(grep -c "stopped after 5" <<<"$out5" || true)"

: >"$GH_STUB_LOG"
: >"$work/agents.log"
rm -f "$CLAUDE_STUB_LOG"
status=0
out6="$(CLAUDE_AGENTS_LOG="$work/agents.log" "$script" fixture --yes 2>&1)" || status=$?
check "after 5 failures, a later run exits non-zero even when gh works" "1" "$status"
check "after 5 failures, a later run prints one notification line" "1" "$(grep -c "stopped after 5" <<<"$out6" || true)"
check "after 5 failures, gh is not called" "0" "$(wc -l <"$GH_STUB_LOG")"
check "after 5 failures, claude agents is not called" "0" "$(wc -l <"$work/agents.log")"
if [[ -e $CLAUDE_STUB_LOG ]]; then
  echo "FAIL after 5 failures, a session still started"
  failures=$((failures + 1))
else
  echo "ok   after 5 failures, nothing starts"
fi

# --help still works when stopped and includes every flag named in # Usage:.
help_out="$("$script" --help)"
check "--help prints Usage:" "Usage: scripts/next-tickets.sh" "$help_out"
check "--help includes --dry-run" "--dry-run" "$help_out"
check "--help includes --yes" "--yes" "$help_out"
if [[ $help_out == *"RickNotes"* ]]; then
  echo "FAIL --help leaks lines above # Usage:"
  failures=$((failures + 1))
else
  echo "ok   --help does not leak header lines above # Usage:"
fi

# Default failure file respects XDG_STATE_HOME.
rm -rf "$work/xdg"
GH_FAIL=1 env -u NEXT_TICKETS_FAILURE_FILE XDG_STATE_HOME="$work/xdg" "$script" fixture --dry-run >/dev/null 2>&1 || true
check "default failure file lives under XDG_STATE_HOME" "1" "$(cat "$work/xdg/ai-projects-next-tickets/failures" 2>/dev/null || true)"

# Ticket numbered 100+ (including 4-digit 1000+) is matched everywhere: file, CLI filter, blocker,
# session, branch, PR, .max-parallel.
rm -f "$NEXT_TICKETS_FAILURE_FILE"
ticket 100-hundredth.md ready "01 (Skeleton)" "Hundred"
ticket 101-after-hundred.md ready "100 (Hundredth)" "AfterHundred"
ticket 102-date-text.md ready "after 2026-12-01" "DateText"
ticket 103-year-text.md ready "after 2026" "YearText"
ticket 104-version-text.md ready "v1.2" "VersionText"
ticket 105-phase-text.md ready "phase 1" "PhaseText"
ticket 106-ver-three.md ready "1.2.3" "VerThree"
ticket 107-ver-multi.md ready "v1.20 and 10.20.30" "VerMulti"
ticket 108-date-and-04.md ready "after 2026-12-01, 04" "DateAnd04"
ticket 109-ver-and-blockers.md ready "04, v1.2, 05." "VerAndBlockers"
ticket 110-comma-dot.md ready "04, 05." "CommaDot"
ticket 111-hash.md ready "#04" "Hash"
ticket 112-dot.md ready "04." "Dot"
ticket 113-ticket-dot.md ready "ticket 04." "TicketDot"
ticket 114-hyphen-word.md ready "04-foo" "HyphenWord"
ticket 115-colon.md ready "04:" "Colon"
ticket 116-brackets.md ready "[04]" "Brackets"
ticket 117-close-paren.md ready "04)" "CloseParen"
ticket 118-slash.md ready "04/05" "Slash"
ticket 119-empty-blocker.md ready "" "EmptyBlocker"
ticket 120-space-blocker.md ready "   " "SpaceBlocker"
ticket 121-cr-blocker.md ready $'04\r' "CrBlocker"
ticket 122-word-attached.md ready "foo04 04foo 04_foo v04" "WordAttached"
ticket 123-open-paren.md ready "(04" "OpenParen"
ticket 124-triple-hyphen.md ready "04-05-06" "TripleHyphen"
ticket 125-dot-space.md ready "04. 05." "DotSpace"
ticket 126-dot-word.md ready "04.foo" "DotWord"
ticket 1000-thousandth.md ready "01 (Skeleton)" "Thousand"
ticket 1001-after-thousand.md ready "1000 (Thousandth)" "AfterThousand"
ticket 1002-hash-thousand.md ready "#1000, 100." "HashThousand"
git add projects/fixture/docs/tickets/1*.md
git -c user.name=t -c user.email=t@t commit -q -m "tickets 100+ and blocker punctuation"

plan100="$("$script" fixture 100 101 --dry-run)"
check "ticket 100 is matched and ready to start" "100 hundredth                                START (effort low)" "$plan100"
check "ticket 101 waits on ticket 100" "101 after-hundred                            waiting on 100" "$plan100"

plan1000="$("$script" fixture 1000 1001 1002 --dry-run)"
check "ticket 1000 is matched and ready to start" "1000 thousandth                               START (effort low)" "$plan1000"
check "ticket 1001 waits on ticket 1000" "1001 after-thousand                           waiting on 1000" "$plan1000"
check "ticket 1002 reads punctuated 1000 and 100" "1002 hash-thousand                            waiting on 1000 100" "$plan1000"

plan_pr100="$(GH_OPEN_PRS="fixture/100-hundredth" "$script" fixture 100 --dry-run)"
check "open PR on ticket 100 is recognized as in progress" "100 hundredth                                in progress: open PR on fixture/100-hundredth" "$plan_pr100"

plan_sess100="$(CLAUDE_AGENTS_JSON='[{"kind":"background","state":"working","name":"fixture-100"}]' "$script" fixture 100 2 --dry-run)"
check "running session fixture-100 is recognized as in progress" "100 hundredth                                in progress: background session fixture-100" "$plan_sess100"
check "running session fixture-100 counts against project .max-parallel" "02 alpha                                    START (effort low)" "$plan_sess100"
plan_sess100_cap="$(CLAUDE_AGENTS_JSON='[{"kind":"background","state":"working","name":"fixture-100"},{"kind":"background","state":"working","name":"fixture-07"}]' "$script" fixture 2 --dry-run)"
check "two 3-digit+2-digit project sessions fill .max-parallel=2" "2 of fixture's, limit 2" "$plan_sess100_cap"

plan_text_102="$("$script" fixture 102 --dry-run)"
plan_text_103="$("$script" fixture 103 --dry-run)"
plan_text_104="$("$script" fixture 104 --dry-run)"
plan_text_105="$("$script" fixture 105 --dry-run)"
plan_text_106="$("$script" fixture 106 --dry-run)"
plan_text_107="$("$script" fixture 107 --dry-run)"
plan_text_119="$("$script" fixture 119 --dry-run)"
plan_text_120="$("$script" fixture 120 --dry-run)"
plan_text_122="$("$script" fixture 122 --dry-run)"
check "blocker text 'after 2026-12-01' is not parsed as ticket numbers" "102 date-text                                START (effort low)" "$plan_text_102"
check "blocker text 'after 2026' waits on unknown blocker 2026 (main handling)" "103 year-text                                waiting on 2026" "$plan_text_103"
check "blocker text 'v1.2' is not parsed as a ticket number" "104 version-text                             START (effort low)" "$plan_text_104"
check "blocker text 'phase 1' is not parsed as a ticket number" "105 phase-text                               START (effort low)" "$plan_text_105"
check "blocker text '1.2.3' is not parsed as ticket numbers" "106 ver-three                                START (effort low)" "$plan_text_106"
check "blocker text 'v1.20 and 10.20.30' is not parsed as ticket numbers" "107 ver-multi                                START (effort low)" "$plan_text_107"
check "empty blocker text starts normally" "119 empty-blocker                            START (effort low)" "$plan_text_119"
check "whitespace-only blocker text starts normally" "120 space-blocker                            START (effort low)" "$plan_text_120"
check "word-attached digits (foo04 04foo 04_foo v04) are ignored" "122 word-attached                            START (effort low)" "$plan_text_122"

plan_punct="$("$script" fixture 108 109 110 111 112 113 114 115 116 117 118 121 123 124 125 126 --dry-run)"
check "blocker 'after 2026-12-01, 04' skips date and waits on 04" "108 date-and-04                              waiting on 04" "$plan_punct"
check "blocker '04, v1.2, 05.' skips version and waits on 04 05" "109 ver-and-blockers                         waiting on 04 05" "$plan_punct"
check "blocker '04, 05.' waits on 04 05" "110 comma-dot                                waiting on 04 05" "$plan_punct"
check "blocker '#04' waits on 04" "111 hash                                     waiting on 04" "$plan_punct"
check "blocker '04.' waits on 04" "112 dot                                      waiting on 04" "$plan_punct"
check "blocker 'ticket 04.' waits on 04" "113 ticket-dot                               waiting on 04" "$plan_punct"
check "blocker '04-foo' waits on 04" "114 hyphen-word                              waiting on 04" "$plan_punct"
check "blocker '04:' waits on 04" "115 colon                                    waiting on 04" "$plan_punct"
check "blocker '[04]' waits on 04" "116 brackets                                 waiting on 04" "$plan_punct"
check "blocker '04)' waits on 04" "117 close-paren                              waiting on 04" "$plan_punct"
check "blocker '04/05' waits on 04 05" "118 slash                                    waiting on 04 05" "$plan_punct"
check "blocker '04\\r' waits on 04" "121 cr-blocker                               waiting on 04" "$plan_punct"
check "blocker '(04' waits on 04" "123 open-paren                               waiting on 04" "$plan_punct"
check "blocker '04-05-06' waits on 04 05 06 (not a date)" "124 triple-hyphen                            waiting on 04 05 06" "$plan_punct"
check "blocker '04. 05.' waits on 04 05" "125 dot-space                                waiting on 04 05" "$plan_punct"
check "blocker '04.foo' waits on 04" "126 dot-word                                 waiting on 04" "$plan_punct"

# Odd-input checks: malformed values, empty/whitespace, relative paths, ~, symlinks, .. after
# symlink, missing paths, damaged files, spaces/newlines, inherited env vars.
rm -f "$NEXT_TICKETS_FAILURE_FILE"
for bad_json in '{}' 'null' ''; do
  status=0
  CLAUDE_AGENTS_JSON="$bad_json" "$script" fixture 2 --dry-run >/dev/null 2>&1 || status=$?
  check "malformed claude JSON ($bad_json) exits non-zero" "1" "$status"
  rm -f "$NEXT_TICKETS_FAILURE_FILE"
done

status=0
bad_num="$("$script" fixture 100a --dry-run 2>&1)" || status=$?
check "non-numeric ticket arg 100a is refused" "1" "$status"
check "non-numeric ticket arg explains why" "not a ticket number" "$bad_num"

# shellcheck disable=SC2088 # intentionally testing an unexpanded tilde
for bad_path in "" "   " '~/failures' '~' "$work/trailing-slash/"; do
  status=0
  NEXT_TICKETS_FAILURE_FILE="$bad_path" "$script" fixture 2 --dry-run >/dev/null 2>&1 || status=$?
  check "invalid NEXT_TICKETS_FAILURE_FILE ('$bad_path') is refused" "1" "$status"
done
if [[ -e "$work/repo/~" ]]; then
  echo "FAIL unexpanded ~ created a literal ~ folder"
  failures=$((failures + 1))
else
  echo "ok   unexpanded ~ creates no literal ~ folder"
fi

# Damaged failure files: empty, whitespace, text, negative, multiline, directory.
mkdir -p "$work/odd/adir"
printf '' >"$work/odd/empty"; printf '   \n' >"$work/odd/spaces"; printf 'corrupt\n' >"$work/odd/text"
printf -- '-1\n' >"$work/odd/neg"; printf '1\n2\n' >"$work/odd/multi"; printf '5\n\n' >"$work/odd/double-nl"
for damaged in "$work/odd/empty" "$work/odd/spaces" "$work/odd/text" "$work/odd/neg" "$work/odd/multi" "$work/odd/double-nl" "$work/odd/adir"; do
  status=0
  NEXT_TICKETS_FAILURE_FILE="$damaged" "$script" fixture 2 --dry-run >/dev/null 2>&1 || status=$?
  check "damaged failure file (${damaged##*/}) is refused" "1" "$status"
done

# Huge integer in failure file does not wrap negative; stops safely.
printf '99999999999999999999999999\n' >"$work/odd/huge"
status=0
huge_out="$(NEXT_TICKETS_FAILURE_FILE="$work/odd/huge" "$script" fixture 2 --dry-run 2>&1)" || status=$?
check "huge failure count exits non-zero" "1" "$status"
check "huge failure count stops safely" "stopped after 5" "$huge_out"

# Symlinks: broken symlink, symlink to dir, symlink to 5, symlink to 0 (target not clobbered),
# and '..' after a symlink.
ln -s "$work/odd/does-not-exist" "$work/odd/broken-link"
status=0
NEXT_TICKETS_FAILURE_FILE="$work/odd/broken-link" "$script" fixture 2 --dry-run >/dev/null 2>&1 || status=$?
check "broken symlink failure file is refused" "1" "$status"

ln -s "$work/odd/adir" "$work/odd/dir-link"
status=0
NEXT_TICKETS_FAILURE_FILE="$work/odd/dir-link" "$script" fixture 2 --dry-run >/dev/null 2>&1 || status=$?
check "symlink to directory is refused" "1" "$status"

printf '5\n' >"$work/odd/target5"
ln -s "$work/odd/target5" "$work/odd/link5"
status=0
link5_out="$(NEXT_TICKETS_FAILURE_FILE="$work/odd/link5" "$script" fixture 2 --dry-run 2>&1)" || status=$?
check "symlink to count 5 stops safely" "stopped after 5" "$link5_out"

printf '0\n' >"$work/odd/target0"
ln -s "$work/odd/target0" "$work/odd/link0"
GH_FAIL=1 NEXT_TICKETS_FAILURE_FILE="$work/odd/link0" "$script" fixture 2 --dry-run >/dev/null 2>&1 || true
check "writing to symlinked failure file does not clobber symlink target" "0" "$(cat "$work/odd/target0")"

mkdir -p "$work/odd/real/sub"
ln -s "$work/odd/real/sub" "$work/odd/symdir"
GH_FAIL=1 NEXT_TICKETS_FAILURE_FILE="$work/odd/symdir/../after-sym" "$script" fixture 2 --dry-run >/dev/null 2>&1 || true
check "'..' after a symlink writes consistently" "1" "$(cat "$work/odd/real/after-sym" 2>/dev/null || true)"

# Relative path from a subdirectory stays anchored to caller's cwd, not repo root.
mkdir -p "$work/repo/projects/fixture/sub"
(cd "$work/repo/projects/fixture/sub"; GH_FAIL=1 NEXT_TICKETS_FAILURE_FILE="rel-state/failures" "$script" fixture 2 --dry-run >/dev/null 2>&1 || true)
check "relative NEXT_TICKETS_FAILURE_FILE writes relative to caller cwd" "1" \
  "$(cat "$work/repo/projects/fixture/sub/rel-state/failures" 2>/dev/null || true)"
if [[ -e "$work/repo/rel-state/failures" ]]; then
  echo "FAIL relative path leaked to repo root"
  failures=$((failures + 1))
else
  echo "ok   relative path does not leak to repo root"
fi
(cd "$work/repo/projects/fixture/sub"; NEXT_TICKETS_FAILURE_FILE="rel-state/failures" "$script" fixture 2 --dry-run >/dev/null)
check "relative NEXT_TICKETS_FAILURE_FILE resets relative to caller cwd" "0" \
  "$(cat "$work/repo/projects/fixture/sub/rel-state/failures" 2>/dev/null || true)"

# Missing parent directories, spaces, and trailing newline in NEXT_TICKETS_FAILURE_FILE.
deep_file="$work/odd/missing/deep/failures"
GH_FAIL=1 NEXT_TICKETS_FAILURE_FILE="$deep_file" "$script" fixture 2 --dry-run >/dev/null 2>&1 || true
check "missing parent directories are created on failure" "1" "$(cat "$deep_file" 2>/dev/null || true)"

space_file="$work/odd/dir with spaces/my failures"
GH_FAIL=1 NEXT_TICKETS_FAILURE_FILE="$space_file" "$script" fixture 2 --dry-run >/dev/null 2>&1 || true
check "failure file path with spaces records failure" "1" "$(cat "$space_file" 2>/dev/null || true)"
NEXT_TICKETS_FAILURE_FILE="$space_file" "$script" fixture 2 --dry-run >/dev/null
check "failure file path with spaces resets on success" "0" "$(cat "$space_file" 2>/dev/null || true)"

nl_file="$work/odd/dir with spaces/trail"$'\n'
GH_FAIL=1 NEXT_TICKETS_FAILURE_FILE="$nl_file" "$script" fixture 2 --dry-run >/dev/null 2>&1 || true
check "failure file path with trailing newline records failure" "1" "$(cat "$nl_file" 2>/dev/null || true)"
NEXT_TICKETS_FAILURE_FILE="$nl_file" "$script" fixture 2 --dry-run >/dev/null
check "failure file path with trailing newline resets on success" "0" "$(cat "$nl_file" 2>/dev/null || true)"

# Inherited environment variables: CDPATH, GIT_DIR, GIT_WORK_TREE.
rm -f "$NEXT_TICKETS_FAILURE_FILE"
cdpath_out="$(CDPATH="$work" "$script" fixture 2 --dry-run)"
check "inherited CDPATH does not break next-tickets" "02 alpha                                    START (effort low)" "$cdpath_out"

status=0
GIT_DIR="$work/no-such-git-dir" "$script" fixture 2 --dry-run >/dev/null 2>&1 || status=$?
check "invalid inherited GIT_DIR exits non-zero" "1" "$status"
rm -f "$NEXT_TICKETS_FAILURE_FILE"

# No || true masking gh or claude in scripts/*.sh (even under a /.claude/ path).
find_masked() { grep -rh "|| true" "$1"/*.sh | grep -E '\b(gh|claude)\b' || true; }
check_empty() {
  if [[ -z $2 ]]; then printf 'ok   %s\n' "$1"; else
    printf 'FAIL %s\n     %s\n' "$1" "$2"; failures=$((failures + 1))
  fi
}
scripts_dir="$(dirname "$script")"
check_empty "no || true line in scripts/*.sh mentions gh or claude" "$(find_masked "$scripts_dir")"
wt="$work/.claude/worktrees/x/scripts"
mkdir -p "$wt" && cp "$scripts_dir"/*.sh "$wt/"
check_empty "no || true line in scripts/*.sh matches a /.claude/ path" "$(find_masked "$wt")"
printf '%s\n' 'gh pr view 1 || true' >"$wt/planted.sh"
check "check still catches a planted gh || true line" "gh pr view 1 || true" "$(find_masked "$wt")"

if ((failures > 0)); then
  echo "$failures check(s) failed"
  exit 1
fi
echo "all checks passed"
