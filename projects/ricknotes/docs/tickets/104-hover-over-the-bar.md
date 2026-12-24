# 104: A stroke after the pen passed over the bar between the two sides is kept

**What to build:** On main, most strokes were lost when the pen had hovered over the bar between the two sides (the scratch pad, the AI panel, two Panes) just before. The first stroke after a turn of the mouse wheel over a page was lost too. Both must be kept.

**Blocked by:** none

**Status:** in review

**Touches:** app-ink (`PenLandings.kt` only), app-viewer (`PenNearby.kt`, `MouseWheel.kt`, `PageList.kt`, `QuestionPage.kt`)

**Effort:** high

**Cause:** Compose leaves an Android View out until every touch has lifted once it sees an event of the view's own taken.

- `keepOff`, on the bar and the button row, took hovers. It now takes touches only.
- The mouse wheel's turn was taken over a page. It no longer is there.
- One hover event that jumps over the bar reaches both pages; Compose's own wrapper round the first takes it, and the second is left out. The app can't stop that, so `PenLandings` sees that a landing never reached the view and hands the pen over, as it did already beside a palm elsewhere.

**Every place that takes an event:**

| Place | Takes | Loses a stroke? |
|---|---|---|
| `PenNearby.keepOff` | touches and, before, hovers | yes, fixed |
| `MouseWheel` | the wheel's turn | yes over a page, fixed; the AI panel and the Reply shelf still take it, or they would scroll twice |
| `PenLandings` | the landing of a pen it hands over | no |
| `PaneDivider`, `TabBar`, `PageSidebar`, `StudyFolderTree` | a drag, so only something that touches | no |

**Counted on the emulator** with a virtual pen that hovers; strokes kept:

| Case | main before (8241bfbd) | this ticket, on main 928721fb |
|---|---|---|
| No crossing | 16 of 16 | 16 of 16 |
| Bar beside the scratch pad, both ways | 0 of 24 | 12 of 12 |
| The same with a palm on the page | 0 of 12 | 12 of 12 |
| Bar between two Panes, both ways | 0 of 24 | 12 of 12 |
| The same with a palm on the page | 0 of 12 | 12 of 12 |
| Page, over the AI panel's bar and back | 0 of 24 | 6 of 6 |
| AI panel to page | 17 of 24 | 6 of 6 |
| Both of these with a palm on the page | 7 of 12 | 12 of 12 |
| Scratch pad, slowly (about 6 px an event) | not counted | 24 of 24 |
| After a wheel turn, on the page and on the Question | 0 of 10 | 10 of 10 |

Half landed at once and half after 1 s. Before main was merged in, the fix kept 24 of 24 in each of the four cases without a palm.

- [x] Every stroke after a crossing is kept in the three layouts (table)
- [x] The same after a wheel turn
- [x] Device tests cross the bar, jump from page to page and turn the wheel, then write; all fail on the code before (`StrokeAfterHoverTest`)
- [x] A landing is handed over once, also for a tap or a cancelled pen, and a palm's never (`UnheardLandingTest`, which fails on the code before too)
- [x] A palm on the bar while the pen writes still does nothing, the pen can't drag it and a finger can (device tests of tickets 79, 86 and 97)
- [x] A palm on the scratch pad's buttons just after a stroke still does nothing, and a finger there later presses them (driven on the emulator)
- [x] The device tests of tickets 87, 95, 98 and 100 pass together with this

**Known limit:** a finger's first swipe right after such a jump may do nothing. No ink is lost.

**Owner steps:** none: covered on the emulator.
