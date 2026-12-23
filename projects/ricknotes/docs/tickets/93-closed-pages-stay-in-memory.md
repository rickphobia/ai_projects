# 93: Closed pages leave memory

**What to build:** Every switch to another Question or Tab left memory behind: 300 switches between two Questions took the
app from 164 to 782 MB, so a long study session could end in an out-of-memory crash. Closed pages and their threads now
leave memory (`ink/SafeInkClose`, decision [0014](../decisions/0014-hold-inks-thread-while-it-closes.md)).

**Cause, both in Jetpack Ink 1.0.0** (found with a heap dump, 23 Dec 2026):

- **Pages:** Ink opens two buffers for a page, one after the other. If the page closes or changes size in between, Ink's
  `Viewport.discard` returns early and never closes the first one. Android keeps that buffer's last-draw callback in a JNI
  global reference, and the way from there is `HardwareBufferRenderer$RenderRequest` → `CanvasBufferedRendererV34` →
  `CanvasInProgressStrokesRenderHelperV33.mainView` → `InProgressStrokesView.mParent` → `QuestionView` → its strokes.
- **Threads:** Ink starts a thread for every page and never ends it.
- Jetpack Ink 1.1.0-alpha14 ends the thread but still forgets the half-open buffer.

**Blocked by:** 83, 85

**Status:** in progress

**Touches:** app-ink

**Effort:** high

- [ ] 20 Documents and 20 Questions closed at every stage of opening leave at most 3 pages and 3 Ink threads after a collection (device test `InkCloseTest`; it fails on the code before this ticket)
- [x] A close waits until the page is open without blocking the UI thread; it comes before the page's new size when the app is left and opened again at once, it wins over a size still waiting, and after 10 s it is passed on anyway (unit test `OpeningGateTest`)
- [x] On the emulator, 300 switches between two Questions of 300 strokes, with no forced collection: at most 148 MB and 9 Ink threads; before, 782 MB and 322
- [ ] On the emulator, 100 switches between two Tabs stay as flat; before, 263 MB and 153 Ink threads
- [ ] On the emulator, dragging the scratch panel's divider leaves no buffers behind; before, three drags left 14
- [ ] On the emulator, a Question opened, left and opened again within 0.3 s, ten times, still takes the pen, also in a split and with the divider dragged while it opens
- [ ] Ticket 83's 60 rounds of switching with a stroke, five times in a row, leave the app running
- [ ] A stroke followed at once by another Question or Tab is kept as often as before; the device tests of tickets 69, 77, 79, 83 and 85 still pass
- [x] A unit test fails when Jetpack Ink no longer has the private fields this reads

**Owner steps:** none: covered on the emulator. Not known: how often a page closes half open on a tablet with a graphics
chip, where opening is much faster.
