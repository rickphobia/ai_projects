# 04: Secret changes and accusations

**What to build:** After a roll, a long press on a die's card opens the change sheet, where the host sets any number from 1 to 6. The board then shows it exactly like a rolled number. Accuse on a die shows a big "Changed" or "Not changed" for this round.

**Blocked by:** 02

**Status:** ready

**Touches:** night, board-screen

**Effort:** medium

- [ ] Set change and clear change actions: only on the current, rolled round; up to the night's limit, on different dice; re-changing the same die is still one change; clearing frees the slot; changing to the rolled number counts as a change
- [ ] Rule errors (limit reached, nothing rolled yet, round closed) shown to the host in plain words; the sheet shows changes left this round
- [ ] Rolling the next round closes the current one to changes and accusations
- [ ] Accuse action records (round, die, answer) and answers for the current round only; any number per round
- [ ] Board, cards and anything the table can see show changed numbers with no mark; only the change sheet knows
- [ ] Accusation answer shown large enough to read across a table, then dismissed with a tap
- [ ] Tests for every rule above, through the night module's public function and queries
