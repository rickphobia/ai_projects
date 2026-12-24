# Jetpack Ink's thread is held while its buffers close, and ended after its page

`ink/SafeInkClose` sets up every ink view. When the view's surface goes or changes size, it makes Ink's drawing thread
wait between two draws until Ink has closed its buffers on the UI thread. It also lets go of what Ink would keep of a
closed page: the page and its strokes, the thread, and a buffer it forgot to close.

**Why:** Jetpack Ink 1.0.0 draws on a thread of its own but closes its buffers on the UI thread
(`CanvasInProgressStrokesRenderHelperV33`, `Viewport.discard`). A buffer closed while it is being drawn into crashes the
whole app in Android's render thread (SIGSEGV in `libhwui`). All four crash traces kept on 22 Dec 2026 show both threads
doing it. On the emulator, switching Questions with a stroke every 0.3 s killed the app within 2 to 6 rounds; Tabs died too.

**How:** Android calls a surface's callbacks in the order they were added. One goes in before Ink's and holds the thread,
one after it lets go. The thread is the one that appears while the view is set up. That happens on the UI thread, so
two views opened together in a split can't be mixed up.

**What Ink keeps of a closed page (ticket 93):** Ink opens two buffers one after the other. A page that closes or changes
size in between makes `Viewport.discard` return early, and the first buffer is never closed. Android holds that buffer's
last callback for good, and through it Ink's view, that view's parent (the page) and all its strokes. Ink also never ends
the thread it starts for each page. 300 fast switches between two Questions of 300 strokes added about 560 MB of
pages and threads (322 of them) this way, and about 740 MB of forgotten buffers.
So a page takes its ink view out of itself when it leaves the window, and nothing leads from Ink to the page any more.
The thread ends (`ink/InkThreads`) once the page has been garbage collected, and with it everything that can write on it,
and 5 s more for what Ink still had to do; Ink throws if a thread that has ended is asked to draw. Pages and
threads now add about 0 MB in 300 switches, with 6 threads at the end.

**The forgotten buffers (ticket 100):** `ink/InkBuffers` closes them. Nothing in Ink leads to a buffer it is still opening,
but the graphics library draws each one first in a task it gives Ink's UI executor, and that task holds the buffer. So a
stand-in for that executor notes them. When Ink lets go of its viewport, those Ink didn't close are closed on Ink's own
thread, because closing waits for Android's render thread. That can't be the crash above: Ink's thread draws only into
buffers Ink knows and is itself the one that closes, and Android destroys the buffer on its render thread, after any draw
going on there. On the emulator 4 buffers are open after 104 fast switches, as
after 4; before, 44. One takes 5.6 MB for a Question beside its page (1168 x 1256 pixels, 4 bytes each), which
`dumpsys meminfo` doesn't show there: it gives graphics memory as 0.

**Considered:**

- *Jetpack Ink 1.1.0*, which closes on its own thread since 1.1.0-alpha01: alpha only (checked 22 Dec 2026).
- *One ink view kept for all Questions:* Tabs, Documents and leaving the app would still crash.
- *A delay before the view goes:* hides the crash and doesn't remove it.
- *Ending Ink's thread as the page closes:* Ink throws if anything still asks it to draw, a new way to crash.
- *Closing a half-open page only once it is open*, which frees the buffer too (commit `fe969686`): the page then draws its
  second buffer after it has gone, which holds up the page that comes next. Of 240 strokes made right after a switch, 198
  landed on the right page, against 226 without it, wherever the close was put. Closing only the forgotten buffer needs
  no second drawing.
- *Opening the buffers only after the page's first picture:* 168 of 240.
- *Waiting for a newer Jetpack Ink:* 1.1.0-alpha14 ends the thread but still forgets a half-open buffer.

**Trade-offs:** the UI thread waits for the draw being made: 6 ms on average and 328 ms at most in 669 closes on an
emulator without a graphics chip. After 1 s it stops waiting and logs "closed an Ink page in the middle of a draw", and the
crash is possible again. It depends on how Ink works inside: the thread's name ends in `_Render`, and the surface is added
in the way 1.0.0 does it. If the thread isn't found, the log says "no Ink thread to hold". Android 12 and older use another
part of Ink, so there the log says that too. `InkBuffers` reads private parts of Ink and of the graphics library by name
(`InkVersionTest` checks them). If one is missing, the log says "Jetpack Ink isn't built as expected" and the buffers stay
as Ink leaves them. If a call fails later, the log says "no longer closing the buffers" and that page's stay the same way; before Android 14 they stay too, because the library draws them another way.

**When Jetpack Ink changes** (`InkVersionTest` fails), first run `PenInputsTest` on the emulator: `ink/PenInputs` reads the
pen as Ink 1.0.0 does. Then:

1. With a stable version that has the 1.1.0-alpha01 change, put `eagerInit()` back in place of `initSafely()`, and run
   `InkCloseTest`'s two `testTheAppSurvives...` and two `...LeaveMemory` tests on the emulator. If all four pass, delete
   `SafeInkClose`, `InkThreads`, `InkBuffers`, the other tests of `InkCloseTest` and this decision, and let `InkVersionTest` ask for `PenInputsTest` only.
2. With any other version, run all of `InkCloseTest` on the emulator. If it passes, put the new version in `InkVersionTest`.
