# 06: Undo

**What to build:** An Undo button steps back the last action, one at a time, as far as the night's start: a roll, a secret change or clearing one, an accusation, an elimination or restore, or a rename. Rolling again after undoing a roll gives the same numbers. Undo still works after a reload.

**Blocked by:** 03, 05

**Status:** ready

**Touches:** night, storage, board-screen

**Effort:** medium

- [ ] Undo keeps whole earlier nights on a stack (one per action), capped at the last 500 actions; tested at the cap
- [ ] Undo of each kind of action restores the night exactly (tested per action)
- [ ] Undo then roll repeats the round's numbers (tested)
- [ ] The undo stack is saved and loaded with the night by the storage adapter; old saves without a stack still load
- [ ] Undo is disabled when there's nothing to undo; there is no redo
