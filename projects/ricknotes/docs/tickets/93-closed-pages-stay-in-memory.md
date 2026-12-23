# 93: Closed pages leave memory

**What to build:** Every switch to another Question or Tab left memory behind: 300 switches between two Questions took the
app from 149 to 709 MB, so a long study session could end in an out-of-memory crash. Closed pages, their strokes and their
threads now leave memory (`ink/SafeInkClose`, `ink/InkThreads`, decision
[0014](../decisions/0014-hold-inks-thread-while-it-closes.md)).

**Cause, both in Jetpack Ink 1.0.0** (found with a heap dump, 23 Dec 2026):

- **Pages:** Ink opens two buffers for a page, one after the other. If the page closes or changes size in between, Ink's
  `Viewport.discard` returns early and never closes the first one. Android keeps that buffer's last-draw callback in a JNI
  global reference, and the way from there is `HardwareBufferRenderer$RenderRequest` → `CanvasBufferedRendererV34` →
  `CanvasInProgressStrokesRenderHelperV33.mainView` → `InProgressStrokesView.mParent` → `QuestionView` → its strokes.
- **Threads:** Ink starts a thread for every page and never ends it.

**What stays behind:** the unclosed buffer itself, one for each page that closes half open (size not measured yet). Closing that buffer too cost strokes made right after a switch, so it comes with ticket
100, which keeps such strokes for the new page.

**Blocked by:** 83, 85

**Status:** in progress

**Touches:** app-ink

**Effort:** high

- [ ] 20 Documents and 20 Questions closed at every stage of opening leave at most 3 pages and 3 Ink threads after a collection (device test `InkCloseTest`; it fails on the code before this ticket)
- [x] On the emulator, 300 switches between two Questions of 300 strokes, with no forced collection, end within 10 MB of where 20 switches do, with at most 18 Ink threads on the way; before, 709 MB and 322
- [ ] On the emulator, 100 switches between two Tabs stay as flat; before, 263 MB and 153 Ink threads
- [ ] On the emulator, a Question opened, left and opened again within 0.3 s, ten times, still takes the pen, also in a split and with the divider dragged while it opens
- [ ] Ticket 83's 60 rounds of switching with a stroke, five times in a row, leave the app running
- [ ] A stroke followed or led by a switch lands on the right page as often as before; the device tests of tickets 69, 77, 79 and 83 still pass

**Owner steps:** none: covered on the emulator.
