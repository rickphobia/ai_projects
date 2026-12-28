# 128: Move a Lasso selection across pages and Chapters

**What to build:** The owner, 28 Dec 2026: "lasso cant move ink across pages and chapters which it should".
Today a drag stays inside the page it began on, and a Notebook shows one Chapter at a time, so a drag alone can't reach another Chapter.
On a Document's pages, dragging a Lasso selection crosses pages (and holding it near the top or bottom edge scrolls), and **Move** in the Lasso menu lets fingers scroll, zoom, jump and turn Chapters before the next pen down places the selection there.
A Question (`QuestionLasso`) keeps working as before; moving to another Document is still Cut and Paste.

**How:** [how it works](../how-it-works.md).

**Choices made here,** not the owner's picks:

- **Drag plus Move:** dragging crosses pages on the same screen; **Move** (a chip in the Lasso menu, as on a Question) carries a selection across scrolls, jumps and Chapter turns.
- **Snap to the page under the pen:** in a gap or beside the pages, the selection previews on the nearest page. Content too big for the target page shrinks by the same rule as a paste.
- **48 dp edge-scroll band:** holding a dragged selection in the top or bottom 48 dp scrolls up to about 1000 dp per second, only after the pen leaves the band or moves 8 dp towards that edge. Loops and resizes never scroll.
- **Pictures go along with every move:** Pictures the loop went round move with the strokes (on the same page too), and the box kept on the page covers both. Resize, recolour and delete stay for the ink only.
- **IDs and times kept:** a move replaces strokes and Pictures in place by ID as one undo step and one save, so drawing order stays and red marks keep working (written red ink moves to its new page; hidden, logged and Lasso-recoloured red ink stays out).

**Blocked by:** 73, 89, 117, 124

**Status:** in progress

**Touches:** core-ink, core-session, app-ink, app-viewer

**Effort:** high

- [ ] Dragging a selection moves it onto another page (and back to its own), shrinking only if too big for the target page, with one Undo and one Redo
- [ ] Holding a dragged selection in the top or bottom 48 dp band scrolls the pages while the pen is still, stops at lift/cancel/clear/detach, and does not start just because it was grabbed in the band
- [ ] **Move** keeps the selection across finger scrolling, zooming, jumps and Chapter turns (showing only the chip and hint, at top centre when out of sight), and places it on the next pen down on any page
- [ ] Pictures enclosed in a Lasso loop move along with the strokes on the same page and across pages, as one undo step and one save
- [ ] Moved strokes and Pictures keep their IDs, times, drawing order and `hiddenStrokes` so Red marks stay right
- [ ] Device tests `LassoMoveTest` pass on the emulator
- [ ] On the emulator: drag a selection with ink and a Picture to the next page, edge-scroll across pages, and use Move to carry a selection to another Chapter

**Owner steps:** none: covered on the emulator.
