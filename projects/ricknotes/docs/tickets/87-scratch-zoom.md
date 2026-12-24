# 87: The scratch pad zooms in and out

**What to build:** The owner, 22 Dec 2026: "i wanna like the scratch pad able to zoom in and zoom out too".
A pinch on a Question zooms it as on a Document's page: from 0.5x to 5x about the point between the fingers, and the Tab's padlock holds it.
Two fingers also move it. One finger scrolls, sideways too once the page is wider than the panel.
A Question opens at the panel's width. Its zoom is kept with its scroll place, also after a restart.

**How:** a Question's place is in page points plus the zoom (`viewer/QuestionPlace`). `viewer/QuestionScroll` makes one `PagePlacement` of it, and drawing, the pen, the Eraser, the Lasso and its menu all use that one. `viewer/QuestionFingers` has the fingers' rules.

**Choices made here:**

- **A swipe turns to another Question only while the page is no wider than the panel.** On a wide page a finger only moves it, at its edge too.
- **A pinch that ends within 5% of the panel's width settles on it.** At 1.02x nobody can see that the page is wide, and swipes would seem broken. A Document's page doesn't settle.
- **Below 1x** the page is centred with grey beside it. A pen that lands on the grey does nothing, and ink is cut off at the page's edge, as on a Document's page. Below the page's bottom one can still write, and it grows.
- **A question the study chat asked** opens from its top at the panel's width.

**Differences from a Document's page, on purpose:**

- After the pen has written, a finger that still rests on the Question moves nothing until it lifts. On a Document's page it scrolls on after half a second. A Question did this before the zoom too.
- The Lasso's line is blue instead of the theme's colour, as before. It is as thick on the screen at every zoom, on both.
- A question's picture is shown at no more than 1,600 pixels across, so it is soft when zoomed far in. Ink stays sharp.
- One finger never erases on a Question, also with Finger erase on. Tap gestures work there since ticket 106.

**Blocked by:** 81, 83, 85, 86, 98, 100

**Status:** done

**Touches:** app-viewer (`Question*.kt`, `ScratchPanel*.kt`, `ScratchView.kt`, `AskedHead.kt`)

**Effort:** medium

- [x] The point between the fingers stays under them, the limits, the padlock, the swipe rules and the 5% (1.04x settles, 1.06x stays) (tested: `QuestionScrollTest`, `QuestionFingersTest`)
- [x] A saved view from an older app still opens, and one with an impossible zoom or place is brought inside (tested)
- [x] Ink is under the pen at half size and at three times the size, with a palm down first too. The Eraser and the Lasso take what they should there (device test `QuestionZoomTest`)
- [x] A pen that lands during a pinch writes one whole stroke and the page stops. A pinch while the pen writes does nothing (same test)
- [x] A stroke made before its Question's page is there lands at that Question's zoom, from a zoomed Question to one that isn't and back (device test `SlowPagePenTest`)
- [x] On the emulator, in `y1s1/circuit`: the wet line and the saved one cover the same pixels at 1.7x
- [x] On the emulator: Stuck at 1x, 1.5x, 2.5x and 0.6x sent the same picture, byte for byte
- [x] On the emulator: notes from an older app, updated, opened and zoomed, keep their bytes
- [x] On the emulator: restart, turning the tablet, a new Question, an asked question, Lasso with its menu, Eraser, Undo and Redo at a zoom
- [x] On the emulator: a Question of 2,000 strokes over 10 pages takes 173 MB at 1x and 202 MB at 5x

**Seen on the way, not changed:** that long Question takes about 350 ms a frame on the emulator, which has no graphics chip, for a plain scroll as for a pinch. A Question draws all its strokes on every frame, also those off the screen.

**Owner steps:** none: covered on the emulator.
