# 124: A finger tap outside the Lasso lets go, and resizing works everywhere

**What to build:** The owner, 28 Dec 2026: "i wanna lasso to cancel when i tap my finder outside of lasso area too, not only using pen, also i cant resize it with lasso bruh fix it ... mb resize works, but sometime it doesnt".

**How:** [how it works](../how-it-works.md).

**Choices made here,** not the owner's picks:

- **The corner's touch area is 24 dp outward** (and at most 24 dp or 30% of the box inward). The drawn square is 12 dp a side (6 dp or at most 30% inward, the rest outward), so the touch area always holds the whole square.
- **A tap beside a resting palm does not count.** With a palm on the page Compose also sends the page a tap on the Lasso menu, and that must not let go. This check stays apart from `TapTracker.spoil`, so two-finger undo beside a palm keeps working.
- **With Move on, a finger tap outside also lets go.**
- **The Lasso menu floats 24 dp from the box** (was 12), so that it never covers the corner's touch area.

**Blocked by:** 73

**Status:** in progress

**Touches:** core-touch, app-ink, app-viewer

**Effort:** medium

- [ ] A one-finger tap outside the Lasso selection lets go on a page and on a Question, without an undo step
- [ ] A tap inside (including a selection holding no strokes), a scroll, a pinch, a hold, a palm, the pen's lockout, a finger tap beside a resting palm, and two- or three-finger taps keep the selection
- [ ] On a Question, dragging the bottom-right corner resizes the strokes as one undo step, keeps them selected, draws them resized while dragging, and Move wins over the corner
- [ ] The corner's touch area, drawn square and grab margin scale in dp at 0.5x, 1x, 3x and in a split, and a tiny selection or Picture moves by its middle
- [ ] Device tests `LassoFingerTapTest` and `LassoResizeTest` pass on the emulator

**Owner steps:** none: covered on the emulator.
