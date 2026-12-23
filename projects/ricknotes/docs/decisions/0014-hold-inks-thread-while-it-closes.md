# Jetpack Ink's thread is held while its buffers close

`ink/SafeInkClose` sets up every ink view. When the view's surface goes or changes size, it makes Ink's drawing thread
wait between two draws until Ink has closed its buffers on the UI thread.

**Why:** Jetpack Ink 1.0.0 draws on a thread of its own but closes its buffers on the UI thread
(`CanvasInProgressStrokesRenderHelperV33`, `Viewport.discard`). A buffer closed while it is being drawn into crashes the
whole app in Android's render thread (SIGSEGV in `libhwui`). All four crash traces kept on 22 Dec 2026 show both threads
doing it. On the emulator, switching Questions with a stroke every 0.3 s killed the app within 2 to 6 rounds; Tabs died too.

**How:** Android calls a surface's callbacks in the order they were added. One goes in before Ink's and holds the thread,
one after it lets go. The thread is the one that appears while the view is set up. That happens on the UI thread, so
two views opened together in a split can't be mixed up.

**Considered:**

- *Jetpack Ink 1.1.0*, which closes on its own thread since 1.1.0-alpha01: alpha only (checked 22 Dec 2026).
- *One ink view kept for all Questions:* Tabs, Documents and leaving the app would still crash.
- *A delay before the view goes:* hides the crash and doesn't remove it.
- *Ending Ink's thread too*, which 1.0.0 leaves behind for every view: Ink throws if anything still asks it to draw, a new
  way to crash. The threads pile up as before, and closed pages stay in memory: 40 switches between two Questions of 300
  strokes add about 85 MB with this change and 97 MB without it. That is a fault of its own, not fixed here.

**Trade-offs:** the UI thread waits for the draw being made: 6 ms on average and 328 ms at most in 669 closes on an
emulator without a graphics chip. After 1 s it stops waiting and logs "closed an Ink page in the middle of a draw", and the
crash is possible again. It depends on how Ink works inside: the thread's name ends in `_Render`, and the surface is added
in the way 1.0.0 does it. If the thread isn't found, the log says "no Ink thread to hold". Android 12 and older use another
part of Ink, so there the log says that too.

**When Jetpack Ink changes** (`InkVersionTest` fails), first run `PenInputsTest` on the emulator: `ink/PenInputs` reads the
pen as Ink 1.0.0 does. Then:

1. With a stable version that has the 1.1.0-alpha01 change, put `eagerInit()` back in place of `initSafely()`, and run
   `InkCloseTest`'s two `testTheAppSurvives...` tests on the emulator. If they pass, delete `SafeInkClose`, the other
   tests of `InkCloseTest` and this decision, and let `InkVersionTest` ask for `PenInputsTest` only.
2. With any other version, run all of `InkCloseTest` on the emulator. If it passes, put the new version in `InkVersionTest`.
