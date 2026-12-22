# 69: A pen stroke Android cancels no longer joins the next one

**What to build:** On a Document page, a pen stroke that Android cancels was never ended, and the next stroke was joined on to it. Ticket 61 (PR #406) fixed the same fault for a scratch Question only.
Compose hands the ink layer a made-up `ACTION_CANCEL` holding one pointer, number 0, of unknown tool type at (0, 0), whatever was down. The app read it as a finger's cancel and ignored it, then took the next pen down for a second pen and its moves for the old stroke.
A cancel now ends every touch that is down and saves nothing for it, so the next stroke starts clean.
A palm Android cancels on its own still leaves no ink and doesn't cut the pen.
Found by the device test: when a palm that landed before the pen lifts mid-stroke, Compose cancels the view's gesture too and never delivers the rest of that stroke. The old code joined the next stroke on to it. The ink written up to there is now kept as its own stroke.
Not in this ticket: getting the rest of that stroke, which needs pen events to reach the ink layer without going through Compose, and the same palm lift on a scratch Question (`viewer/`), which still drops the stroke. Both are ticket 77.
Spec: `docs/spec.md`, stories 19 and 29.

**Blocked by:** 61

**Status:** ready

**Touches:** core-touch, app-ink

**Effort:** medium

- [x] A test starts from the event sequence logged on the emulator, and fails on the code before this ticket
- [x] The same holds when the cancelled gesture had a second finger, a rejected palm or a Finger erase in it (tested)
- [x] On a Document page and the Redo pad: a palm that lands after the pen and is cancelled leaves no ink and the pen writes on, and a pen cancelled beside a palm leaves none (device test through a real Compose window)
- [x] On both: when a palm that landed first lifts mid-stroke, what was written stays as its own stroke and the next one is separate (same device test). The rest of that stroke is still lost, as it was before this ticket: ticket 77
- [ ] A real cancel straight after a palm that landed later lifts is not taken for that: Eraser erases nothing, Lasso selects nothing, a drawn stroke is dropped (same device test)
- [x] On the emulator, cancel a stroke then write another, with Pen and Highlighter: the Ink file gains only the second stroke, one Undo removes it, and closing and reopening shows the same ink
- [x] On the emulator, a cancelled Eraser gesture erases nothing and a cancelled Lasso selects nothing, and the next gesture with each works
- [x] On the emulator, a cancelled finger scroll leaves the next scroll working
- [x] On the emulator, a Document with ink from the build before keeps its Ink file byte for byte until a new stroke is kept

**Owner steps:** none: covered on the emulator.
