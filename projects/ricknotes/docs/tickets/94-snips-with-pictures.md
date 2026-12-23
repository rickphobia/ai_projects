# 94: A Revision log Snip shows the Pictures on the page

**What to build:** A Mistake or Key point cut from a page with a Picture on it shows that Picture.
Until now only the page and the ink were drawn, so a pasted diagram was missing from the card.
A Picture is part of the question, not ink: it is on the front and on the back, under the ink, in the page's drawing order.
The small pictures in the Red ink list show it too. Entries already saved keep the Snips they have.
Spec: `docs/specs/revision-log-and-polish.md`, stories 9 and 22; `docs/specs/red-ink-and-log-pdf.md`, "Snips and zooming".

**Blocked by:** 74

**Status:** ready

**Touches:** app-snip, app-revisionlog, app-viewer

**Effort:** medium

- [ ] A Picture is on the front and the back of an Entry, under the ink, with overlapping ones in the page's order (device test)
- [ ] A Picture partly inside the loop is cut at the edge, and one on an Inserted page shows (device test)
- [ ] An Entry from a Red mark shows its whole page with the Pictures (device test)
- [ ] The Red ink list shows the Picture behind a mark, sharp for a page-wide scan (device test)
- [ ] On the emulator, in `y1s1/circuit`: Add mistake and Add key point with a Picture under and beside the ink, then the Revision log, Review and the Log PDF show it
- [ ] On the emulator: the Red ink list shows it, and its Add mistake too
- [ ] On the emulator: an update from an older build leaves its Entries, Snips and ink as they were

**Owner steps:** none: covered on the emulator.
