# 108: A palm on the top toolbar presses nothing

**What to build:** The hand that has just written a stroke may rest on Undo in the Document's toolbar, and the stroke is gone. While the pen writes or hovers, and for half a second after, a palm on the toolbar or the tab bar presses nothing. A finger's own tap still works.

**Blocked by:** none (104 and 107 are on main)

**Status:** in review

**Touches:** `panes/PaneScreen.kt`, `PaneTabs.kt`, `TabBar.kt`; `viewer/DocumentScreen.kt`, `DocumentTopBar.kt`

**Effort:** low

**Cause:** only the row under the writing side and the Chapter bar followed the palm rule (`palmsOff` in `viewer/PenNearby`).

**Change:** `PaneScreen` already watched the pen in every Pane, for the divider between them. The toolbars and tab bars now follow that same watcher, so a hand writing in one Pane presses nothing in the other either: with the Panes stacked, the lower toolbar is right under the writing hand.
