# 70: Zoom out to half size, and a zoom lock

**What to build:** Pinching out stops at 1x, the page filling the screen's width.
Let it go on to 0.5x, with the page centred and grey on both sides, so more pages are in view at once.
Add a lock button to the toolbar: while it is on, a pinch leaves the zoom alone and two fingers still scroll. The lock belongs to one Tab and isn't saved.
0.5x is the plan's default, kept in one constant (`ZoomLimits.MIN`).
Ctrl + wheel zoom, double-tap zoom and a fit-page button are not part of this.

**Blocked by:** 63, 64 and 65 (the wheel, saved position and page jump)

**Status:** done

**Touches:** app-viewer, app-toolbar

**Effort:** medium

- [x] Zoom goes from 0.5x to 5x, and a Document opened for the first time still fills the width (tested)
- [x] Below 1x the page is centred, wherever the fingers are, and after a resize or reopen (tested)
- [x] A point on screen at 0.5x is the same page point as at 1x, at each edge too (tested)
- [x] With the lock on, a pinch leaves the zoom unchanged and still scrolls and pans (tested)
- [x] With several pages in view, the page jumped or reopened to is the current page until the pages move, and **Add page** shows when a Chapter's last page is wholly in view (tested)
- [x] On the emulator, in `y1s1/circuit`: pinch to 0.5x in landscape, portrait and a split; a stroke written at 0.5x sits where it was drawn at 1x and 3x; Lasso, eraser and page jump work at 0.5x
- [x] On the emulator: close and reopen at 0.5x; update from the version before with a saved zoom; scroll a 100-page PDF at 0.5x with no crash and no page left blank
- [x] On the emulator, lock on: a pinch does nothing, two fingers scroll, and the other Pane isn't locked

**Owner steps:** none: covered on the emulator.
