---
name: verify-done
description: "Before saying work is done, fixed or passing (a ticked ticket box, a commit, a PR, a report back), produce the proof in this session and show it. Use before ticking acceptance criteria, before committing or opening a PR, and before trusting a sub-agent's report."
---

# Verify done

One rule: **no claim that something is done without evidence produced in this session.**

"Done" covers every way of saying it: a ticked box in a ticket, a status set to `done`, "tests pass" in a PR body, "fixed" in a reply, "the agent finished" in a report. A run from an earlier session, a teammate's word, or "it should work" is not evidence. If you didn't run the check after your last change, you don't know.

Tickets have been marked `done` with boxes ticked that were not true. This skill is the check that stops it.

## The gate

Before any claim of done, for each claim:

1. **Name the proof.** Which command or check would show this claim is true? Write it down.
2. **Run it, in full, now.** The whole command, after your last edit. Not a subset, not an old run.
3. **Read the output.** The exit code, the count of failures and skips, the error lines. Don't skim to the last line.
4. **Compare.** Does the output show the claim?
   - Yes: make the claim, and show the output (or the part that proves it) beside it.
   - No: say what is actually true, with the output. Don't round up.
5. **Only then** tick the box, write the line, or report back.

Skipping a step means the claim is a guess.

## Claim against proof

| Claim | Proof needed | Not enough |
|---|---|---|
| Tests pass | The test command's output from this session: 0 failed | An earlier run, "should pass" |
| Lint / type checks clean | The linter's and type checker's output: 0 errors | One of them, or one file |
| Build works | The build command, exit code 0 | Lint passing, tests passing |
| Bug fixed | The case that failed before now passes, run here | Code changed, so assumed fixed |
| Regression test works | It failed without the fix and passes with it | It passes once |
| Agent (or sub-agent) finished | The diff (`git diff`, `git log -p`) shows the changes | The agent's "done" report |
| Acceptance criterion met | Its own check, run and read, one criterion at a time | Tests passing overall |
| Deployed | The live URL answering as the project README says (`curl -I`) | The deploy script exiting 0 |
| CI green | `gh pr checks` output with every check passed | Local tests passing |

## Ticking a ticket's boxes

Go through the acceptance criteria one by one. For each box:

- Run the check that proves it (from the table above), or point to output you already produced after your last edit in this session.
- Tick it only if that output shows it.
- If you can't prove it here (it needs the server, a device, the owner), leave it unticked and say why. If it is an owner step, it goes on the ticket's **Owner steps** line, as `implement` says.

An unticked box with a reason is fine. A ticked box that isn't true is the failure this skill exists for.

## Warning signs

Stop and run the check when you notice any of these:

- Words like "should", "probably", "seems to", "looks right".
- Saying "Done!", "Fixed!" or "All good" before the output is on screen.
- About to commit, push or open a PR without running the checks since the last edit.
- Taking a sub-agent's success report at its word.
- Checking part of the work and assuming the rest.
- "Just this once", or wanting to finish because the session is long.

## Excuses and the answer

| Excuse | Answer |
|---|---|
| "It should work now" | Run it. |
| "I'm confident" | Confidence isn't output. |
| "The linter passed" | The linter doesn't run the tests or the build. |
| "The agent said it succeeded" | Read the diff. |
| "I ran it earlier" | Was that after your last edit? If not, run it again. |
| "A partial check is enough" | It proves only the part you checked. |
| "This claim is worded differently" | The rule covers any wording that means done. |

## Patterns

Tests:

```
Good: run the test command, see "34 passed, 0 failed", write "tests pass (34/34)".
Bad:  "tests should pass now".
```

Regression test, red then green:

```
Good: write the test, run it (passes), undo the fix, run it (fails), restore the fix, run it (passes).
Bad:  "I added a regression test" without seeing it fail.
```

Sub-agent work:

```
Good: agent reports success, read `git diff`, run the checks, report what is actually there.
Bad:  pass the agent's report on as the result.
```

Acceptance criteria:

```
Good: re-read the ticket, check each criterion, tick the proven ones, list the gaps.
Bad:  "tests pass, so the ticket is done".
```

## When to use it

Always before:

- Ticking a ticket's boxes or setting its status to `done`.
- Committing, pushing, opening a PR, or writing its **Verification** section.
- Reporting back to the user or to the session that started you.
- Moving on to the next step or ticket.
- Handing work to an agent, and again when it hands work back.
