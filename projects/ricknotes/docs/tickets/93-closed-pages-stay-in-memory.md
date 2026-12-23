# 93: Closed pages leave memory

**What to build:** Every switch to another Question or Tab left memory behind, so a long study session could end in an
out-of-memory crash. Closed pages, their strokes and their threads now leave memory (`ink/SafeInkClose`, `ink/InkThreads`,
decision [0014](../decisions/0014-hold-inks-thread-while-it-closes.md)). One kind of graphics buffer still stays.

| Added by 300 fast switches between two Questions, on the emulator | Before | Now |
|---|---|---|
| Pages, strokes and threads (`dumpsys meminfo`, which shows graphics memory as 0) | about 560 MB | about 0 |
| Forgotten buffers (computed: 46 and 42 left by 104 switches, 5.6 MB each) | about 740 MB | about 680 MB |

**Cause, both in Jetpack Ink 1.0.0** (found with a heap dump, 23 Dec 2026):

- **Pages:** Ink opens two buffers for a page, one after the other. If the page closes or changes size in between, Ink's
  `Viewport.discard` returns early and never closes the first one. Android keeps that buffer's last-draw callback in a JNI
  global reference, and the way from there is `HardwareBufferRenderer$RenderRequest` → `CanvasBufferedRendererV34` →
  `CanvasInProgressStrokesRenderHelperV33.mainView` → `InProgressStrokesView.mParent` → `QuestionView` → its strokes.
- **Threads:** Ink starts a thread for every page and never ends it.

**What stays behind:** the buffer Ink forgets when a page closes half open, or changes its width then, as with the scratch
panel's divider. How often that happens on a real tablet isn't known. Closing it too cost strokes made right after a
switch, so it comes with ticket 100, which keeps such strokes for the new page.

**Blocked by:** 83, 85

**Status:** done

**Touches:** app-ink

**Effort:** high

- [x] 20 Documents and 20 Questions closed at every stage of opening leave at most 3 pages and 3 Ink threads after a collection (device test `InkCloseTest`; it fails on the code before this ticket)
- [x] On the emulator, 300 switches between two Questions of 300 strokes, with no forced collection, end within 10 MB of where 20 switches do, buffers not counted, with at most 18 Ink threads on the way and 6 at the end; before, 322 threads
- [x] On the emulator, 100 switches between two Tabs stay as flat, buffers not counted; before, 263 MB and 153 Ink threads
- [x] On the emulator, a Question opened, left and opened again within 0.3 s, ten times, still takes the pen, also in a split and with the divider dragged while it opens
- [x] Ticket 83's 60 rounds of switching with a stroke, five times in a row, leave the app running
- [x] A stroke made right after a switch lands on the right page as often as before, within the spread of the runs: 445 of 480, before 453; the device tests of tickets 69, 77, 79 and 83 still pass

Measured on 816b9180: memory and threads, Tabs, strokes, the 83 device tests, the 60 rounds five times. On the head with
ticket 96 merged in: the buffers, `InkCloseTest`, 60 rounds once, and home and back in a split. There some strokes never
reached the app, before this change too: 3 rounds of 90 now, 1 of 80 before.

**Owner steps:** none: covered on the emulator.
