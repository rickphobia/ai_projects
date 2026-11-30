# 08: Round log, end early, summary

**What to build:** Mid-night, the host can open the round log: earlier rounds, newest first, as the table saw them, with no secret changes or accusations. The host can end the night early from the menu with a confirm. At the end, the summary reveals every round's rolled numbers and changes, every accusation, each die's eliminations and restores, and totals. Undo from the summary brings the night back.

**Blocked by:** 06

**Status:** ready

**Touches:** night, log-screen, summary-screen, board-screen

**Effort:** low

- [ ] Round log query and screen: time, each die's name and shown result, eliminated dice as out; never shows changes or accusations (tested)
- [ ] End night action, from the last round's button or from the menu early ("End the night at 2:30am?"); disabled before the first roll; undoable
- [ ] Summary query and screen: rounds oldest first with rolled and shown numbers, changes clearly marked; accusations (round, die, answer); eliminations and restores by round; totals of changes, accusations and accusations that caught a change (tested)
- [ ] From the summary: Undo returns to the board; New night asks first
- [ ] Numbers in the round log and summary take the face colours (1 red, 3 yellow, 6 blue) from the shared mapping, if ticket 10 is done
- [ ] Replaces 02's "Night over" placeholder
