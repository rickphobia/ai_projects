# 115: A sideways swipe turns to the next Chapter

**What to build:** In a Notebook one finger that swipes sideways over the pages goes to the Chapter after or before, as a swipe on a Question does. **‹ ›** stay. Ticket 107 left this out.

**How:** `viewer/SwipeToTurn` wraps the finger navigation of the pages and decides when the finger lifts.

**Choices made here,** not the owner's picks:

- **At least 12 mm, and more sideways than down,** as on a Question. It stops at the first and the last Chapter.
- **Not on pages wider than the screen:** there a finger moves them sideways. Up to 1.05x still turns.
- **Not with Finger erase on:** one finger erases there.

**Blocked by:** 89, 107

**Status:** in progress

**Touches:** app-viewer (`ChapterNavigation.kt`, `PageList.kt`), app-ink (`InkLayer.kt`)

**Effort:** medium

- [ ] Short, steep and back-again moves, two fingers, a palm, and a hand that rests while the pen writes turn nothing (tested: `SwipeToTurnTest`)
- [ ] A swipe turns both ways and stops at the ends, and the pen writes instead (device test `ChapterBarOnDeviceTest`)
- [ ] On the emulator: scrolling, fling, pinch and the pen work as before in a Notebook and in a lecture PDF

**Owner steps:** none: covered on the emulator.
