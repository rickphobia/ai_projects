# 100: A stroke that lands before the new page is there is kept for it

**What to build:** Tapping another Question and writing at once lost the stroke, or left it on the page being left,
because the new page takes a moment to be laid out. The pen's strokes now wait for the page and then land on it
(`ink/PenHold`, `ink/HeldTouches`). Rules: `docs/how-it-works.md`, "How it works".

**Choices made here,** not the owner's picks:

- **What waits:** from the first pen that comes down where the page will be, every touch after it too, so Undo, Next or
  another tool tapped in between finds the stroke written.
- **How long:** 2 s for a page to be made, 10 s for one that is made but not laid out yet. Then the stroke is dropped,
  and the log says so. It is dropped at once when the panel or its Tab closes, or the app is left.
- **Two Panes:** each waits for its own page and drops only its own strokes. The taps after a dropped stroke go with it,
  or an Undo would take back an older one. While a stroke is held in either Pane, nothing opens or turns by itself.
- **A question of the study chat that opens by itself** takes the page only when it is blank or done and the pen was
  away for 2 s, as before, and no stroke is held in either Pane. A stroke that comes down right after that lands on the
  question's page; Undo takes it back.

**Not covered:** switching Tabs, sides or turning the tablet replaces or moves a page another way. Keyboard shortcuts
don't wait either. A stroke on a Document's page made while a Question's stroke is held is dropped with it if that
Question's page never comes, as only Questions' pages are known by their place.

**Blocked by:** 93

**Status:** done

**Touches:** app-ink

**Effort:** high

- [x] On the emulator, 240 switches between two Questions with a stroke right after each: 240 on the right page, 0 on the page being left; before, 218 and 1, with 21 lost
- [x] With the forgotten buffers closed too: 240 of 240. 6 buffers are open after 20 switches and after 320; without this, 13 and then 144 to 165 (decision [0014](../decisions/0014-hold-inks-thread-while-it-closes.md))
- [x] An Undo tapped at once takes back a stroke that waited: 33 of 33
- [x] With a page that takes 0.6 s to come, two strokes, a long stroke, a stroke beside a palm on the page or on the other Pane, and a stroke followed by a tap on a button all land whole on the new page only (device test `SlowPagePenTest`; all 6 fail without the hold)
- [x] A stroke held when its place closes is dropped, and none turns up later
- [x] With a Question in both Panes, a switch, a closing or a page that never comes in one leaves the other's held strokes for their own page (`HeldTouchesTest`), and a question that arrives meanwhile opens at a later look (`AiStateTest`)
- [x] The device tests of tickets 69, 77, 79, 82, 83, 85 and 93 pass, and ticket 83's 60 rounds five times in a row

Over those 300 switches the app's other memory grows by 24 to 26 MB (PSS after a garbage collection, two runs), and by 33
to 35 MB without this ticket.

**Owner steps:** none: covered on the emulator.
