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
- Tap gestures (two fingers for Undo) do nothing on a Question, as before.

**Blocked by:** 81, 83, 85, 86, 98, 100

**Status:** in progress

**Touches:** app-viewer (`Question*.kt`, `ScratchPanel*.kt`, `ScratchView.kt`, `AskedHead.kt`)

**Effort:** medium

