# 69: A pen stroke Android cancels no longer joins the next one

**What to build:** On a Document page, a pen stroke that Android cancels was never ended, and the next stroke was joined on to it. Ticket 61 (PR #406) fixed the same fault for a scratch Question only.
Compose hands the ink layer a made-up `ACTION_CANCEL` holding one pointer, number 0, of unknown tool type at (0, 0), whatever was down. The app read it as a finger's cancel and ignored it, then took the next pen down for a second pen and its moves for the old stroke.
A cancel now ends every touch that is down and saves nothing for it, so the next stroke starts clean.
A palm Android cancels on its own still leaves no ink and doesn't cut the pen.
Spec: `docs/spec.md`, stories 19 and 29.

**Blocked by:** 61

**Status:** ready

**Touches:** core-touch, app-ink

**Effort:** medium

- [ ] A test starts from the event sequence logged on the emulator, and fails on the code before this ticket
- [ ] The same holds when the cancelled gesture had a second finger, a rejected palm or a Finger erase in it (tested)
- [ ] A palm cancelled on its own leaves no ink and the pen writes on, and a pen cancelled beside a palm leaves none, on a Document page and the Redo pad (device test through a real Compose window)
- [ ] On the emulator, cancel a stroke then write another, with Pen and Highlighter: the Ink file gains only the second stroke, one Undo removes it, and closing and reopening shows the same ink
- [ ] On the emulator, a cancelled Eraser gesture erases nothing and a cancelled Lasso selects nothing, and the next gesture with each works
- [ ] On the emulator, a cancelled finger scroll leaves the next scroll working
- [ ] On the emulator, a Document with ink from the build before keeps its Ink file byte for byte until a new stroke is kept

**Owner steps:** none: covered on the emulator.
