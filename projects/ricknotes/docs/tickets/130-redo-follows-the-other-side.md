# 130: Redo follows the other side

**What to build:** Keep Redo on either side of a pasted Cut in step with both histories, including Questions and
closing the last Tab. When Redo removes an Inserted page, the next Undo must bring back all the ink that went
away with it, even if an earlier Undo on another side dropped a move or erasure.

**How:** [how it works](../how-it-works.md).

**Choices made here,** not the owner's picks:

- Let the existing checks for a pasted Cut read each session's revision and visibility. Closing a Tab changes
  visibility separately so it never counts as writing ink.
- Record the current strokes and Pictures with their list positions when redoing a removal, including the
  first page of a Chapter. Other removals already name exactly the items they take away.
- Track strokes by time and small Pictures by width across ID changes. Mix random steps with occasional
  sequences that revisit a removed page. Check both histories and all sides when Undo or Redo refuses.

**Blocked by:** 129

**Status:** in progress

**Touches:** core-session, app-ink, app-viewer

**Effort:** high

- [ ] JVM tests cover both Redo transitions, closing a side, a Question and an unrelated Document
- [ ] Undo restores moved or erased strokes and Pictures after Redo removes a page, including a Chapter start
- [ ] Random runs account for starting ink after every step and undo to the starting pages, strokes and Pictures
- [ ] On the emulator in a split, move a stroke on the left, cut it and paste it on the right. Tap Undo twice on
  the left. Redo on the right lights up after the first tap and goes grey after the second. Tap Redo on the
  left and check that it lights up on the right again.
- [ ] On the emulator, repeat with a Question and check that closing the source Tab greys Redo

**Owner steps:** none.
