# 66: Question Lasso fixes from the audit of PR #400

**What to build:** Fix what the audit of ticket 60's PR (#400, Sonnet 5.5, 20 Dec 2026) found in the Lasso on a scratch Question.
The PR fixed a bug found on the emulator (Move with a destination inside the selection dropped the move) with no test that reproduces it, against the repo rule "when fixing a bug, first write a test that reproduces it".
`QuestionLasso.down` decides where a drag starts (the selection's centre while Move is on, the grabbed point, or a new loop), and nothing tests that choice.
`QuestionLasso.draw` sets the line colour on every frame.
Spec: `docs/specs/tutor-and-chapters.md`, story 3 (Lasso part).

**Blocked by:** 61 (the same Question page)

**Status:** ready

**Touches:** app-viewer

**Effort:** low

- [ ] The choice of where a Lasso drag starts (Move on → the selection's centre, a grab inside the selection → that point, anything else → a new loop) is a plain function with a unit test, and the test fails when the Move-on case is removed (check by reverting that line once)
- [ ] `QuestionLasso` calls that function, with no change in behaviour
- [ ] The line colour is set once, where the paint is made
- [ ] On the emulator: select two strokes, turn Move on, tap a destination inside the selection; the selection's centre moves to that point, and one Undo puts the strokes back

**Owner steps:** none beyond the ticket 60 check on the tablet.
