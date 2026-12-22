# 79: A palm resting on the other Pane no longer stops the pen writing

**What to build:** In a split, rest a palm on one Pane and write on the other: the stroke never arrived, on either Pane. The same happened with the palm on the toolbar, the sidebar or the tree. Compose sends an Android View nothing of a gesture whose first touch landed on something else (decision [0012](../decisions/0012-compose-sees-one-tool-per-gesture.md)).
A pen that lands on a page now writes there, wherever the palm is. When Compose isn't sending the page the gesture, `ink/PenLandings`, which already learnt from Compose what each touch landed on, hands the page the pen's own events. The page follows each touch by one way only, so nothing counts twice.
Spec: `docs/spec.md`, stories 19 and 29.

**Blocked by:** 77

**Status:** ready

**Touches:** app-ink, app-viewer (`QuestionPage.kt` only)

**Effort:** medium

- [ ] On a Document page, the Redo pad and a Question, on the left and on the right of a split: a palm rests on the other Pane and the pen writes 400 px. The stroke is kept whole while the palm stays, lifts or is cancelled, and the other Pane gets no ink (device test through a real Compose window; it fails on the code before this ticket)
- [ ] The same with the palm on the toolbar or on a spot where nothing takes a touch (same device test)
- [ ] On all three: a cancelled gesture or a cancelled pen beside a palm elsewhere keeps no ink, the Eraser erases nothing and the Lasso selects nothing, and the next stroke is separate (same device test)
- [ ] On all three: the pen writes first, the palm lands on the other Pane and stays, and every later stroke is kept once. A palm on the pen's own page may come and go meanwhile (same device test)
- [ ] One palm, and the pen writes on each Pane in turn: each stroke is on its own Pane. A pen's tap on a button beside such a palm only presses it (same device test)
- [ ] A finger scrolling one Pane carries on after the pen has written on the other, and the pen's page stays (same device test)
- [ ] The device tests of tickets 69 and 77 still pass
- [ ] On the emulator, in a split of the real app: palm on either Pane, the toolbar, the page sidebar and the tree, with Pen, Highlighter, Eraser and Lasso; finger scroll, pinch and a dialog still work
- [ ] On the emulator, a Document with ink from the build before keeps its Ink file byte for byte until a new stroke is kept

**Owner steps:** one, together with ticket 77's, which only a real hand can show: in a split, rest your palm on one Pane and write on the other. The line should appear under the pen. An emulator can't show whether the tablet sends the pen and the palm as one gesture, which this fix is for.
