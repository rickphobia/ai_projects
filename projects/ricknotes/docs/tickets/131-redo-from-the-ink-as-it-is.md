# 131: Redo from the ink as it is

**What to build:** Undo immediately after Redo brings back exactly what was on every side before Redo,
even when Undo on the other side of a pasted Cut dropped a move or a change of colour.

**How:** [how it works](../how-it-works.md).

**Choices made here,** not the owner's picks:

- Record the current items and their drawing order when Redo takes ink away, including either kind of Cut.
- For each stroke or Picture, keep the current place or colour unless the step changed it. Use the recorded
  destination so a second move still lands where the student put it.
- Check the current source ink and the destination pages before redoing a Cut.

**Blocked by:** 130

**Status:** in progress

**Touches:** core-session

**Effort:** medium

- [ ] Undo after Redo restores erased strokes, deleted Pictures and ink cut within a side or to a third side
- [ ] Redo of a move, resize or recolour keeps the parts that the step left alone
- [ ] A Cut can be redone when the ink is back but its former page is gone
- [ ] Random runs check all sides after Undo and a second Redo, including drawing order and hidden strokes

**Owner steps:** none.
