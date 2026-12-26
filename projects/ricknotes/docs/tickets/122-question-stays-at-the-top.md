# 122: The study chat's question stays at the top while the working scrolls

**What to build:** The owner, 27 Dec 2026: "when doing my questions, [...] I have to like go up and down to look at question when my working got too long". His pick: stuck at the top, with a cap on it, and a question that is too long scrolls.

**How:** the view of a page that answers an asked question has two bands, each with its own scroll and zoom, over the same page ([how it works](../how-it-works.md#the-question-stays-at-the-top)). The files and the picture a Send takes stay as they are.

**Choices made here:**

- **The question gets at most 40% of the height.** A longer one scrolls with a finger on it, and a bar at its right shows there is more.
- **The question has its own zoom,** so zooming in to write leaves it readable. It never gets narrower than the panel.
- **A finger on the question moves only the question,** also a short one that has nothing to scroll.
- **Ink over the question stays on it.** One can still write there.
- **A stroke that runs past the line is kept only as far as it showed,** unless both bands are one page there.

**Blocked by:** 87, 120

**Status:** done

**Touches:** app-viewer (`Question*.kt`, `MouseWheel.kt`, `ScratchPanelState.kt`)

**Effort:** medium

- [x] With working longer than the screen the question is still in view, and ink is under the pen (tested: `QuestionBandsTest`, device test `AskedBandTest`)
- [x] A question taller than the cap scrolls by itself with a finger (tested: the same and `FingersOnAskedTest`)
- [x] Ink of an older app is in the same place on its page, also over the question
- [x] Done still sends the question and the working in one picture
- [x] On the emulator: a study chat's question, long working, scroll, Done and a restart

**Owner steps:** try it on the tablet with a question from the study chat.
