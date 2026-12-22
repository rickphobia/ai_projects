# Compose sees one tool for a gesture's first pointer

`MainActivity` hands every touch to `ink/SteadyTouch` before Compose gets it. When a gesture's first pointer would
change tool (a palm lands, the pen writes, the palm lifts, and the pen is now first), Compose gets a copy that still
shows the first tool. The ink views read the real event back, so they still know the pen from a finger.

**Why:** Compose takes such a change for a new device. `AndroidComposeView.handleMotionEvent` cancels the whole gesture
(`hasChangedDevices`), and `MotionEventAdapter.clearOnDeviceChange` gives the pen a new ID, whose moves never reach an
Android View because it saw no `ACTION_DOWN`. So the rest of the pen's stroke was lost (ticket 77; seen on Compose UI
1.12.1). Compose UI 1.14.0-alpha03, the newest on 22 Dec 2026, has the same code for touchscreens, so updating doesn't help.

**A pen that comes down on something else:** while a palm rests on the page, Compose sends the page's View every event
whole, also the pen's tap on the toolbar, the Lasso menu or the other Pane. Its cancel used to hide that. Now
`ink/PenLandings` notes from Compose's own hit test whether a touch landed on the View, and the View ignores a pen that
came down elsewhere.

**Considered:** handing a pen's gesture straight to the view that took it, round Compose. The view would have to ignore
what Compose still sends it, and let go on every lift, cancel and removal; and after its own cancel Compose would take
the pen for a new touch on whatever lies under the page. With the copy, Compose still decides which view a touch goes to, each
event arrives once, and a cancel at a view is a real one.

**Trade-offs:** in such a gesture Compose's own controls see the pen as a finger, or a finger as the pen; none of ours
tells them apart. The copy leaves out the points Android batched, which only the ink views use. It relies on Compose
passing a View the same event object it was given, and on when it sends a View a gesture: `PalmFirstPenTest` and
`PalmElsewherePenTest` fail if an update changes that, but CI doesn't run device tests, so **run both on the emulator with
every Compose update.**

**A palm that landed first on something else** (the other Pane, the toolbar, the tree): Compose sends an Android View
nothing of a gesture whose `ACTION_DOWN` it never saw. `PenLandings` is a Compose modifier on the View, so it does hear
that a pen landed there, and hands the View the pen's part of the real event (ticket 79). It mirrors Compose's own rule:
Compose sends the View a gesture from an `ACTION_DOWN` that landed on it until every touch that did has lifted. Outside
that, the View takes a pen from `PenLandings` only, and `touchesIn` leaves that pen out of whatever Compose may still
send, so no touch is followed twice. A cancel Compose keeps to itself then is passed on too.

**Why that isn't the second touch system turned down above:** Compose still decides what each touch lands on, when it
ends and when it is cancelled. Only the View's copy of the pen's events takes another way.

**Limit:** only a pen is handed over. A finger that lands on a page while another touch rests elsewhere does what it
did before, mostly nothing: it may be the hand that holds the pen.
