# 100: A stroke that lands before the new page is there is kept for it

**What to build:** Tapping another Question and writing at once lost the stroke, or left it on the page being left,
because the new page takes a moment to be laid out. The pen's strokes now wait for the page and then land on it
(`ink/PenHold`, `ink/HeldTouches`). Rules: `docs/how-it-works.md`, "How it works".

**Choices made here,** not the owner's picks:

- **What waits:** from the first pen that comes down where the page will be, every touch after it too, so Undo, Next or
  another tool tapped in between finds the stroke written.
- **How long:** 2 s for a page to be made, 10 s for one that is made but not laid out yet. Then the stroke is dropped,
  and the log says so. It is dropped at once when the panel or its Tab closes, or the app is left.
- **A question of the study chat that opens by itself** takes the page only when it is blank or done and the pen was
  away for 2 s, as before. A stroke that comes down right after that lands on the question's page; Undo takes it back.

**Not covered:** switching Tabs, sides or turning the tablet replaces or moves a page another way. Keyboard shortcuts
don't wait either.

**Blocked by:** 93

**Status:** done

**Touches:** app-ink

**Effort:** high

- [ ] STROKES
- [x] With a page that takes 0.6 s to come, two strokes, a long stroke, a stroke beside a palm on the page or on the other Pane, and a stroke followed by a tap on a button all land whole on the new page only (device test `SlowPagePenTest`; all 6 fail without the hold)
- [x] A stroke held when its place closes is dropped, and none turns up later
- [ ] The device tests of tickets 69, 77, 79, 82, 83, 85 and 93 pass

**Owner steps:** none: covered on the emulator.
