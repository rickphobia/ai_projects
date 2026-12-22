# 84: Ink is saved while you keep writing

**What to build:** A save ran 2 seconds after the last change, and every stroke started that wait again.
Someone writing without a pause had nothing saved until they stopped, so a crash lost it all.
A save now also starts at most 10 seconds after the oldest unsaved change, on a page, in the scratch pad and in the Revision log.
A failed save is tried again every 5 seconds, however much is written meanwhile.

**Blocked by:** 80 (Closing another Tab leaves the one in view alone, which also changes the Document session)

**Status:** ready

**Touches:** core-session, core-scratch, core-revisionlog

**Effort:** medium

- [x] 60 seconds of writing without a pause never leaves a stroke unsaved for more than 10 seconds, on a page and in the scratch pad (tested)
- [x] One change is still saved 2 seconds later, and nothing is saved when nothing changed (tested)
- [x] A failing save is tried again every 5 seconds while writing goes on, and still shows "Not saved" (tested)
- [x] Writing on in the scratch pad takes a Version at most every 15 minutes, not at every save, and a Question changed on disk by something else still gets one (tested)
- [ ] On the emulator: the app killed after 10, 30 and 60 seconds of steady writing loses at most about the last 10 seconds, on a page and in the scratch pad
- [ ] On the emulator: saving a big Ink file while writing loses no stroke; the time a save holds the pen up is measured
- [ ] On the emulator: saves in 5 minutes of steady writing counted before and after, with no extra Version or Conflict copy
- [ ] On the emulator: Send, closing the Tab, Undo and a rename while such saves run behave as before
- [ ] On the emulator: an Ink file from an older build is unchanged until edited

**Owner steps:** none: covered on the emulator.
