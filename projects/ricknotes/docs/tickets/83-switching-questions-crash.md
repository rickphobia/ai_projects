# 83: Switching Questions or Tabs while writing no longer closes the app

**What to build:** Write on a Question, tap the next one, write again: within a few rounds the whole app closed. The same
happened when switching Tabs. Jetpack Ink 1.0.0 closes a page's buffers while its own thread may still be drawing into
them. The app now makes that thread wait until they are closed (`ink/SafeInkClose`, decision
[0014](../decisions/0014-hold-inks-thread-while-it-closes.md)).

**Blocked by:** 79

**Status:** in progress

**Touches:** app-ink, app-viewer (`QuestionPage.kt` only)

**Effort:** high

- [x] A Document page, the Redo pad, a Question and both Panes of a split opened together: a page that goes away in the middle of a draw waits for it, and Ink's thread goes on afterwards (device test `InkCloseTest`; all four fail on the code before this ticket)
- [x] 20 Documents and 20 Questions closed in the middle of a stroke leave the app running (same device test; the Documents crashed the code before)
- [x] No stroke is lost that was kept before: with the pen landing together with the tap that switches Questions, 29 of 50 strokes were lost before and 20 of 36 now, all because the pen touched the old page first
- [ ] On the emulator, 60 rounds of switching Questions with a stroke each, five times in a row, leave the app running; the build before dies
- [ ] The same for Tabs, for a Document opened from the tree and for leaving the app in the middle of a stroke
- [ ] Strokes are in the right Question, Undo works after a switch, and the first stroke after a switch is kept
- [ ] The device tests of tickets 69, 77 and 79 still pass, run in one go
- [ ] The Preview build holds Ink's thread too
- [x] A unit test fails when the Jetpack Ink version changes

**Owner steps:** none: covered on the emulator.
