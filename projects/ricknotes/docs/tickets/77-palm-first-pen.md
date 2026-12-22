# 77: A palm that lands first and lifts no longer cuts the pen's stroke

**What to build:** Rest a palm on the page, start writing, lift the palm: the rest of that stroke never arrived. Compose takes the pen for a new device once the palm that landed before it is gone, cancels the gesture and delivers nothing more of it (decision [0012](../decisions/0012-compose-sees-one-tool-per-gesture.md)).
Compose no longer sees that change, so the pen's whole stroke reaches the Document page, the Redo pad and a scratch Question. A cancel that reaches them is now always a real one and saves nothing, so ticket 69's `ink/PalmLift`, which guessed, is gone.
Spec: `docs/spec.md`, stories 19 and 29.

**Blocked by:** 69

**Status:** ready

**Touches:** app-ink, app-viewer (`QuestionPage.kt` only), `MainActivity.kt`

**Effort:** medium

- [ ] On a Document page, the Redo pad and a Question: a palm lands, the pen writes 400 px, and the palm lifts or is cancelled part way. The stroke is kept at its full 400 px and the next one is separate (device test through a real Compose window; it fails on the code before this ticket)
- [ ] On all three: a real cancel after the palm lifts, in the very next event or later, keeps no ink. The Eraser erases nothing and the Lasso selects nothing (same device test)
- [ ] On all three: the pen lifts and writes again while palms land and lift, and every stroke is kept (same device test)
- [ ] The ink is where the pen was with the page at 0.5x and 3x and a bar above it; only the Pane under the pen gets the stroke; a button still hears a finger's tap while the pen writes (same device test)
- [ ] While a palm rests on the page, a pen's tap on the toolbar or on a button over the page (the Lasso menu) only presses it, and a pen on the other Pane leaves no ink on the palm's (same device test)
- [ ] The earlier cancel tests still pass, on a Question too
- [ ] On the emulator, a Document with ink from the build before keeps its Ink file byte for byte until a new stroke is kept
- [ ] On the emulator, Pen, Highlighter, Eraser, Lasso, finger scroll, the toolbar and a dialog still work

**Owner steps:** one, which only a real hand can show: rest your palm on a page, start writing, and lift the palm while you write. The line should carry on. An emulator can't show whether the tablet sends the pen and the palm as one gesture, which this fix is for.
