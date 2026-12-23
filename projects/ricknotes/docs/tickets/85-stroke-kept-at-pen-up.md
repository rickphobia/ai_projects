# 85: A stroke is kept even if its page goes away right after it

**What to build:** Write on a PDF page and switch or close the Tab at once: the last stroke was lost, with no message.
A page kept a stroke only when Jetpack Ink handed it back, some frames after the pen lifted, and Ink hands nothing back
to a page that has gone. The stroke is now in the Document the moment the pen lifts (`ink/PenStrokes`). It has the same
points as before (`ink/PenInputs`), and still changes from wet to dry ink only when Ink hands it back.
The Redo pad works the same way, and each Redo now stays with its own card.

**Blocked by:** 83

**Status:** in progress

**Touches:** app-ink

**Effort:** high

- [x] On a Document page and the Redo pad, a stroke is kept once before Ink hands it back, once after, and when the page closes first; Undo takes it away in one step (device test `PenUpTest`; it fails on the code before this ticket)
- [x] The points kept are those Ink hands back, to the last digit, also with batched and repeated samples (device test `PenInputsTest`)
- [x] A Redo written on the next card goes with that card (device test `PenUpTest`; it fails on the code before this ticket)
- [x] The device tests of tickets 69, 77, 79 and 83 still pass
- [ ] On the emulator, a stroke followed after 0.1, 0.3 and 1 s by another Tab, closing the Tab, moving it to the other Pane, leaving the app or closing the Redo pad: 60 of 60 kept each time, none twice (so far: another Tab, closing the Tab, the Redo pad 60 of 60 at all three; leaving the app 60 of 60 delivered strokes at 0.1 and 0.3 s; left: leaving the app at 1 s, the other Pane)
- [x] On the emulator, Undo removes the last stroke in one step right after the pen lifts, and the highlighter is no darker or longer dark at the hand-over than before
- [x] On the emulator, an Ink file from the build before is unchanged until a new stroke is kept

**Owner steps:** none: covered on the emulator.
