# 125: Ask by circling

**What to build:** The owner, 28 Dec 2026: "the ask should be like a lasso when i press the ask button, then i can circle the part i dont get it, i wanna it work in learning, in doing questions, in the ai panel too".

**How:** [how it works](../how-it-works.md).

**Choices made here,** not the owner's picks:

- **One Ask state per Document (`viewer/CircleAsk.kt`).** Both Panes and both writing sides share it, with a sealed `AskTarget` covering `Page`, `Question` and AI panel `Item`.
- **Ask is a switch.** Tapping it turns circling on (filled button, `selected` semantics, "Circle what you don’t get" in the line slot). Tapping it again or tapping a finger turns it off. It isn't grey for want of ink.
- **Frozen at pen lift, 3 s Undo.** The page picture inputs or `Question` object, box and lift time are captured on lift. Writing during the 3 s never enters the request and is never overwritten on disk: the current `Question` is saved while the marker and POST use the frozen one.
- **Four-sided cut in "You asked".** `PagePart` and `cutPicture` crop all four sides with the red-mark margin and place the crop at its horizontal position on a white strip as wide as the page.
- **AI panel off.** A circle on the page beside a Question still works and opens the AI panel with the page showing once it goes out and the pen has been away (`PenNearby.keepsWhatShows()`), decided at pen lift (`PendingAiOpen` armed only while AI is off). Any own tap on AI or Scratch pad during the 3 s or after, or hiding the Tab, disarms and drops the wait; pressing Home keeps it.

**Blocked by:** 91

**Status:** done

**Touches:** core-scratch, app-ink, app-viewer, app-rest, app-start

**Effort:** large

- [x] Ask is a switch under the page (AI panel on) and under a Question, filled while on, with "Circle what you don’t get" in the line slot
- [x] Circling uses a dashed loop like the Lasso, selects nothing, writes no ink, isn't an undo step, works on blank/read-only pages, and clears any Lasso selection
- [x] Slips under 4 pt, pen down beside the page, and cancelled strokes keep circling on
- [x] Pen lift freezes the page/Question, box and timestamp, turns circling off, and shows "Asking about this" with Undo for 3 s; other buttons and `ON_STOP` settle it first
- [x] Both markers and POST bodies include `"circled": true`, `boxPt` and `pageSizePt` (Question); older markers without them still read; non-circled sends stay unchanged
- [x] Two circles within a second on one page or Question both send with unique timestamps
- [x] "You asked" shows only the four-sided cut on a white strip as wide as the page
- [x] Circling an item in the AI panel
- [x] Device tests `CircleAskOnDeviceTest` and `AiPanelCircleAskOnDeviceTest` pass on the emulator (GitHub's test tablet, 28 Dec 2026)
- [x] On the emulator: circle on a page, on a Question, with AI panel off (opens AI panel on page), finger scroll/tap, and Undo. Question, AI panel items, a receiver without `circle`, an old one and no address were tried too (28 Dec 2026).

**Owner steps:** circle something once on the page, on a Question and in the AI panel (the panel needs the computer's half, card C730).
