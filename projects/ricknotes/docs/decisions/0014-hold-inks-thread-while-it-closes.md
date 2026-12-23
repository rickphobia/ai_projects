# Jetpack Ink's pages are closed for it: thread held, buffers open, thread ended

`ink/SafeInkClose` sets up every ink view and stands in for Ink's own listener to the view's surface. It puts right three
things Jetpack Ink 1.0.0 gets wrong when a page closes or changes size:

| Ink 1.0.0 | What happened | What the app does |
|---|---|---|
| closes its buffers on the UI thread while its own thread draws into them | the app crashed (ticket 83) | Ink's thread waits between two draws until they are closed |
| forgets a buffer if the page closes before both are open | the page and its strokes stayed in memory for good (ticket 93) | the close waits until the page is open (`ink/OpeningGate`) |
| never ends the thread it starts for each page | one more thread with every switch (ticket 93) | the thread ends once nothing can ask it to draw (`ink/InkThreads`) |

**Why the thread is held:** Jetpack Ink 1.0.0 draws on a thread of its own but closes its buffers on the UI thread
(`CanvasInProgressStrokesRenderHelperV33`, `Viewport.discard`). A buffer closed while it is being drawn into crashes the
whole app in Android's render thread (SIGSEGV in `libhwui`). All four crash traces kept on 22 Dec 2026 show both threads
doing it. On the emulator, switching Questions with a stroke every 0.3 s killed the app within 2 to 6 rounds; Tabs died too.

**Why the close waits:** Ink opens two buffers one after the other. `Viewport.discard` returns early when it doesn't have
both, and Android's last-draw callback then holds the first buffer, and through it the page. 300 switches between two
Questions of 300 strokes ended at 782 MB with 322 Ink threads. They now stay under 150 MB with at most 9.

**How:** Ink's listener is replaced by one that passes the same calls on. A call that comes while the page is opening is
passed on later, by looking again every 16 ms: the UI thread never waits for it. At most one close and one size wait, the
close first, so a page left and opened again at once is closed before it opens anew. After 10 s the call is passed on
anyway, with "didn't finish opening" in the log, and that page may stay in memory; the longest wait seen is 4 s. A thread
ends after its executor, the only thing that can ask it to draw, has been garbage collected, at the next page opened. So
threads fall in steps, not at each switch.

**Considered:**

- *Jetpack Ink 1.1.0*, which closes on its own thread since 1.1.0-alpha01: alpha only (checked 22 Dec 2026).
- *One ink view kept for all Questions:* Tabs, Documents and leaving the app would still crash, and a changed width would
  still leave buffers.
- *A delay before the view goes:* hides the crash and doesn't remove it.
- *Ending Ink's thread as the page closes:* Ink throws if anything still asks it to draw, a new way to crash.
- *Waiting for a newer Jetpack Ink:* 1.1.0-alpha14 ends the thread but still forgets a half-open buffer.

**Trade-offs:** the UI thread waits for the draw being made: 6 ms on average and 328 ms at most in 669 closes on an
emulator without a graphics chip. After 1 s it stops waiting and logs "closed an Ink page in the middle of a draw", and the
crash is possible again. `ink/InkInternals` reads private fields of Ink: its listener, its thread and whether its buffers
are open. If one isn't there, the log says "Jetpack Ink isn't built as expected" and Ink closes pages its own way: the
protection from ticket 83's crash is gone too, not only the memory fix. The Ink version is pinned, and `InkVersionTest`
fails in CI before such an Ink can ship.

**When Jetpack Ink changes** (`InkVersionTest` fails), first run `PenInputsTest` on the emulator: `ink/PenInputs` reads the
pen as Ink 1.0.0 does. Then:

1. With a stable version that has the 1.1.0-alpha01 change, put `eagerInit()` back in place of `initSafely()`, and run
   `InkCloseTest`'s two `testTheAppSurvives...` and two `...ClosedWhileOpeningLeaveMemory` tests on the emulator. If all
   four pass, delete `SafeInkClose`, `InkInternals`, `InkThreads`, `OpeningGate`, the other tests of `InkCloseTest` and
   this decision, and let `InkVersionTest` ask for `PenInputsTest` only.
2. If any fails, or with any other version, keep `initSafely()` and run `InkVersionTest`'s test of the private fields. If a
   name changed, put it right in `InkInternals` from Ink's source. Then run all of `InkCloseTest` on the emulator. If it
   passes, put the new version in `InkVersionTest`.
