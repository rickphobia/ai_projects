# 05: Eliminate, restore, rename

**What to build:** The host can switch a die off when it's eliminated: it greys out and is struck through, keeps this round's result, and doesn't roll or take changes from the next roll. Switching it back on makes it roll again from the next roll. Any die can be renamed anytime by tapping its name.

**Blocked by:** 04

**Status:** ready

**Touches:** night, board-screen

**Effort:** low

- [ ] Eliminate and restore actions, each recorded with its round
- [ ] An eliminated die keeps this round's result and any change made before, can still be accused this round, and has no result in later rounds until restored
- [ ] A change on a die eliminated before this round's roll is a rule error
- [ ] Eliminating or restoring a die never changes another die's rolled number (tested with a fixed seed)
- [ ] Rename action: 1 to 24 characters after trimming; empty goes back to the default "Die N"; duplicate names allowed
- [ ] Tests for each rule above
