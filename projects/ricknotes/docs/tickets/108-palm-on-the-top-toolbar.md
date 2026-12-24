# 108: A palm on the top toolbar presses nothing

**What to build:** The hand that has just written a stroke may rest on Undo in the Document's toolbar, and the stroke is gone. While the pen writes or hovers, and for half a second after, a palm on the toolbar or the tab bar presses nothing. A finger's own tap still works.

**Blocked by:** none (104 and 107 are on main)

**Status:** in review

**Touches:** `panes/PaneScreen.kt`, `PaneTabs.kt`, `TabBar.kt`; `viewer/DocumentScreen.kt`, `DocumentTopBar.kt`

**Effort:** low

**Cause:** only the row under the writing side and the Chapter bar followed the palm rule (`palmsOff` in `viewer/PenNearby`).

**Change:** `PaneScreen` already watched the pen in every Pane, for the divider between them. The toolbars and tab bars now follow that same watcher, so a hand writing in one Pane presses nothing in the other either: with the Panes stacked, the lower toolbar is right under the writing hand.

**Counted on the emulator** with a virtual pen and palm:

| Case | main b40f55b8 | this ticket |
|---|---|---|
| Palm on Undo right after a stroke: strokes kept | 4 of 20 | 20 of 20 |
| Finger on Undo 1 s after a stroke: undone | not counted | 18 of 20 |
| Finger on Undo 0.5 s after a stroke: undone | 20 of 20 | 0 of 20 |

The emulator draws in software and tells the app up to 0.6 s late that the pen has left, and the half second starts then. That is why it misses finger taps at 0.5 s and two at 1 s.

- [x] A palm on Undo right after a stroke, or while the pen writes, keeps the stroke; a finger later undoes it (`PalmOnToolbarTest`, which fails on the code before)
- [x] The same for the other Pane's toolbar and for the tab bar (same test)
- [x] The pen itself still presses Undo right after its stroke (same test)

**Other buttons a writing hand can reach** that don't follow the rule: the row of Questions above the scratch pad, the switch between the two sides, the AI panel, the page sidebar and the page menu. None takes ink away.

**Owner steps:** none: covered on the emulator.
