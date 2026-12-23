# 96: Turning the tablet keeps Undo

**What to build:** Turning the tablet emptied Undo and Redo, on the page and in the scratch pad. The ink stayed.
Android restarted the screen, so every Tab closed and its session ended, and the new screen opened a new one.
The app now tells Android it needs no restart (`configChanges` in the manifest), and the Panes keep one layout both ways (`panes/PaneRow`): a `Row` turned into a `Column` made every Tab anew too.
A turn also saves waiting ink at once (`SaveThread.runWaitingNow`), as the restart did by closing every Document.
The same goes for the split screen with another app, dark mode, the text size, bold text and a keyboard.

**Blocked by:** none

**Status:** done

**Touches:** app-panes, app (`MainActivity.kt` and the manifest), app-ink (`SaveThread.kt` only)

**Effort:** medium

- [x] Write, turn, Undo, turn back, Redo: on a page, on a Question and in both Panes of a split (device test `TurnedScreenTest`, which fails on the code before)
- [x] Dark mode and a larger text size keep the undo history (same device test), and the status bar can be read after dark mode
- [x] On the emulator, in `y1s1/circuit`: the same by hand, and the pen writes where it touches after a turn
- [x] A stroke written just before a turn is in the file as soon as before this ticket (about 1 s), on a page and a Question; without the save at the turn it took 2 s
- [x] Rename and Move work after a turn
- [x] The split, the drag bar's width, the zoom and the page showing are right after a turn

**Not changed:** a new display size or language still restarts the screen, and Undo starts empty then. The Redo pad reads the display size once.
A stroke drawn while Android is still turning the screen can be lost, no more often than before.

**Owner steps:** none: covered on the emulator.
