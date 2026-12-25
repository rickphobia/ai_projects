# 118: The screen doesn't turn while the pen writes

**What to build:** If the tablet tips while the student writes, Android turns the screen and drops the strokes made
meanwhile. The app holds the screen as it is while the pen is near, and lets it turn once the pen has left.

**How:** `ink/TurnHold` sees every pen event of the window before Compose does and asks Android for
`SCREEN_ORIENTATION_LOCKED`. A trial on Android 16 (a tablet, target 37) showed that it obeys this, and ignores
`NOSENSOR` and `LANDSCAPE`.

**Choices made here,** not the owner's picks:

- **Let go 2 s after the pen has left:** the gap between two words or lines doesn't let a turn through.
- **A hovering pen holds too,** so the hold is there before the pen lands.

**Blocked by:** 96

**Status:** in progress

**Touches:** app (`MainActivity.kt`), app-ink (`TurnHold.kt`)

**Effort:** medium

- [ ] Ten tips while writing lose no stroke and no part of one, and the screen turns once the pen has left (device test `TurnHoldOnDeviceTest`, which fails on the code before)
- [ ] A hovering pen holds, a finger doesn't, and a palm neither ends nor keeps the hold (same device test)
- [ ] Leaving the app lets go (tested: `TurnHoldTest`)
- [ ] On the emulator, with auto-rotate on and its motion sensor tipped: the same by hand
- [ ] `TurnedScreenTest` still passes

**Not covered:** a turn that has begun before the pen comes near can still lose strokes.

**Owner steps:** none: covered on the emulator.
