# 96: Turning the tablet keeps Undo

**What to build:** Turning the tablet emptied Undo and Redo, on the page and in the scratch pad. The ink stayed.
Android restarted the screen, so every Tab closed and its session ended, and the new screen opened a new one.
The app now tells Android it needs no restart (`configChanges` in the manifest), and the Panes keep one layout both ways (`panes/PaneRow`): a `Row` turned into a `Column` made every Tab anew too.
The same goes for the split screen with another app, dark mode, the text size, bold text and a keyboard.

**Blocked by:** 93

**Status:** ready

**Touches:** app-panes, app (`MainActivity.kt` and the manifest)

**Effort:** medium

- [ ] Write, turn, Undo, turn back, Redo: on a page, on a Question and in both Panes of a split (device test `TurnedScreenTest`, which fails on the code before)
- [ ] Dark mode and a larger text size keep the undo history (same device test), and the status bar can be read after dark mode
- [ ] On the emulator, in `y1s1/circuit`: the same by hand, and the pen writes where it touches after a turn
- [ ] A stroke written just before a turn is kept, also when the app is left and killed right after
- [ ] Rename and Move work after a turn
- [ ] The split, the drag bar's width, the zoom and the page showing are right after a turn

**Not changed:** a new display size or language still restarts the screen, and Undo starts empty then. The Redo pad reads the display size once.

**Owner steps:** none: covered on the emulator.
