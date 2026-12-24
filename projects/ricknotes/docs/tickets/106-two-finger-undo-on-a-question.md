# 106: A two-finger tap undoes on a Question too

**What to build:** With their switches on in Settings, a two-finger tap on a Question undoes and a three-finger tap redoes, as on a Document's page.
The owner, asked on 24 Dec 2026 whether a Question should have them: "Yes, add it (Recommended)".

**How:** `viewer/QuestionPage` gives its `TouchInterpreter` the Settings' gestures, and `viewer/QuestionTaps` carries a tap out on that Question's own history. The toolbar's buttons use the same one (`OpenPad.history`), so a tap also gives up a Cut that waits, and then the toolbar acts on the scratch pad.

**Choice made here:** one finger still scrolls a Question, or turns to the next, with **Finger erase** on. Erasing there would take the swipe away.

**Blocked by:** 87, 89

**Status:** in progress

**Touches:** app-viewer (`Question*.kt`, `AskedHead.kt`, `ScratchPanel*.kt`)

**Effort:** low

- [ ] Each tap has its own switch, and with the switches off nothing changes (tested: `QuestionFingersTest`, device test `QuestionTapTest`)
- [ ] A pinch, two fingers that move, a finger beside a palm, and two fingers while the pen is near are no tap (same tests)
- [ ] A swipe still turns to the next Question after a tap, and with Finger erase on (tested)
- [ ] On the emulator: switched on in Settings while a Question shows, the tap works on the way back
- [ ] On the emulator: a tap on a Question leaves the page's ink alone, and a tap on the page leaves the Question's

**Owner steps:** none: covered on the emulator.
