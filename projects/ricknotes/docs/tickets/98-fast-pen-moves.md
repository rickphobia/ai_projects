# 98: A fast erase takes exactly what it crosses

**What to build:** Android hands over several of a fast pen's points in one event. The Eraser, on a page and on a Question, and a Question's Lasso read only the newest.
A fast erase cut its corners: it left strokes it had crossed and took strokes it had gone round. A fast loop on a Question selected nothing.
All of them now go through every point, in order, up to where the pen or finger lifts (`pathOf` in `ink/RawPointer`, from ticket 82). How near counts as touching is unchanged.
The Eraser now checks more points, so `core`'s `strokesTouched` skips the far parts of each stroke first. Without that, fast erases on a page of 1,500 strokes froze the emulator for over 5 seconds.

**Also here:**

- With a palm down before the pen, Android sent the points once a frame. The app now asks for them unbatched on every move, not only when the pen lands.
- The Eraser asks for unbatched points too. A move sent once a frame ends in Android's guess at where the pen goes next, and at a corner that took a stroke 7 pt off the path, once in 40 erases.
- A new display size keeps Undo, like turning the tablet (ticket 96): the Redo pad now reads the size for each stroke.

**Blocked by:** 82, 93, 100

**Status:** done

**Touches:** app-ink, app-viewer (`QuestionPage.kt`, `QuestionStroke.kt`), core-session (`StrokeEraser.kt`), app (the manifest)

**Effort:** medium

- [x] A V across a stroke, sent in one event, erases it: pen at three sizes, Finger erase, and on a Question; a fast erase round the end of a stroke leaves it (device test `FastEraseTest`)
- [x] One Undo brings back all that one erase took, on a page and on a Question; a cancelled erase takes nothing (same test)
- [x] A loop on a Question with its corners in one event selects, and a drag ends at the newest point (device test `LassoCornersTest`)
- [x] A fast erase made before its Question's page is there keeps its corners (device test `SlowPagePenTest`)
- [x] A new display size keeps the session, and ink on the Redo pad stays under the pen (device tests `TurnedScreenTest`, `RedoPadSizeTest`)
- [x] 17 of these tests fail on the code before this ticket
- [x] On the emulator, 20 fast erases across a page of strokes, checked against the strokes their path crosses (now six runs at four pen speeds, all the same); 20 Undos then bring back every stroke:

| Where | Crossed | Left | Taken though not crossed |
|---|---|---|---|
| Page, half the screen, before this ticket | 285 | 278 | 18 |
| Page, half the screen | 285 | 0 | 0 |
| Page, full width | 452 | 0 | 0 |
| Question | 287 | 0 | 0 |

- [x] Pen strokes of 120 points with a palm down first, mean of 5: 54 events before and 94 now on a page, 53 and 81 on a Question. An event reaches the app after about 5 ms instead of 12

**Other places that read a move, unchanged:**

- Dragging or resizing a selection or a Picture: only the newest point matters.
- Pen strokes on a page, a Question and the Redo pad: they already took every point. The Redo pad has no eraser.
- Red ink marks: only taps.
- A finger's scroll, pinch and swipe: only how far it went matters. Snips, the drag bar and Tabs use Compose's own gestures.
- Telling a tap or a held finger from a move: newest point only, so a finger that slips away and back inside one event still counts as still.

**Owner steps:** none: covered on the emulator.
