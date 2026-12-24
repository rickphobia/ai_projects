# 107: Chapters always in sight in a Notebook

**What to build:** The bar above a Notebook's pages always shows: **‹**, the Chapter's name, **›** and **+ Chapter** at its end. Until now it came only with a second Chapter, and **+ Chapter** was one of many buttons in the toolbar. A study Notebook has one Chapter, so in learning the feature looked gone.

**Choices made here,** not the owner's picks:

- **Where the bar is narrower than 320 dp, + Chapter is only +.** The buttons then keep their place and the name keeps some room.
- **The only Chapter can't be renamed yet.** The Ink file leaves a lone Chapter out, so its new name would be lost on the next open. Long-press works from two Chapters on, as before.

**Not in this ticket:** a sideways finger swipe between Chapters. Renaming the only Chapter comes in a pull request of its own, as it changes what is saved.

**Blocked by:** 58

**Status:** in progress

**Touches:** app-viewer

**Effort:** medium

- [ ] The bar with one Chapter stored, none stored and a damaged list; none on a lecture PDF; on a read-only Notebook only with two or more (tested)
- [ ] Opening a Notebook leaves its Ink file byte for byte as it was (tested)
- [ ] The only Chapter can't be renamed; from two on each can, and not while read-only (tested)
- [ ] A palm on the bar while the pen writes adds nothing, and a finger does (device test)
- [ ] On the emulator, in `y1s1/circuit`: the Notebook Start makes, with the AI panel; add, write, switch, rename, undo; the scratch pad and back; close and reopen; Export order
- [ ] On the emulator: portrait, landscape and a split; a Notebook from an older build

**Owner steps:** none: covered on the emulator.
