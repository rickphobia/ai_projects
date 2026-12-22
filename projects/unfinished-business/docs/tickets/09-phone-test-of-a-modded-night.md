# 09: Phone test of a modded night

**What to build:** One Playwright test, at phone size, plays a whole modded night the way the host would, so the screens are checked together on every push.

**Blocked by:** 07, 08

**Status:** done

**Touches:** e2e

**Effort:** low

- [x] Playwright set up with a phone viewport, following `projects/ascii-sky/`; runs in CI with `--trace off`
- [x] The test starts a modded night (4 dice, 1 change, 30-minute rounds, end 1:30am), rolls, makes a change, accuses that die ("Changed") and another ("Not changed"), eliminates one, reloads and sees the same board, finishes the night, checks the summary shows the change and both accusations, then Undoes back to the board
- [x] Every screen (new night, board, change sheet, accusation answer, round log, summary) fits a phone in portrait with no sideways scroll, checked with `~/.claude/tools/phone_check.py` or the same check inside the test
- [x] README status set to `done` for the first version
