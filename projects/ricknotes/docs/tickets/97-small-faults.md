# 97: Four small faults

**What to build:** Small faults builders and checkers reported on 22 and 23 Dec 2026.
A Tab moved to the other Pane and closed before its PDF had opened left its session open, so Rename and Move of that Document were refused until the app restarted.
A palm on the divider between two Panes dragged it while the pen wrote. Only a finger drags it now, as on the bar beside the scratch pad.
A Picture whose page was removed while it was copied said it couldn't be saved. It now says the page was removed.
`PaneGesturesTest` didn't check Undo.

**Blocked by:** 88, 96

**Status:** ready

**Touches:** app-panes, app-ink (`InkSessions.kt` only), app-viewer (`PicturePlacer.kt` only), core-session

**Effort:** medium

- [ ] A Tab moved and closed before it opened leaves no session, and its ink is saved (device test, which fails on the code before)
- [ ] A Tab moved and opened keeps its Undo, also when moved straight back; closing it leaves the session to another Tab of the same Document (tested)
- [ ] A palm on the divider doesn't move it while the pen writes, and a finger still does (device test, which fails on the code before)
- [ ] A Picture whose page was removed meanwhile says so (tested)
- [ ] A Tab moved onto its own Document can still Undo, and a two-finger tap undoes one step (device tests)
- [ ] On the emulator, in `y1s1/circuit`: move a Tab, close it at once, then Rename that Document
- [ ] On the emulator: write with a palm resting on the divider

**Not reproduced:** an Ink file Android refuses to read was thought to crash the Document. It already opens read-only with the message, and the file is left alone. Tests now hold that.

**Owner steps:** none: covered on the emulator.
