# 107: Chapters always in sight in a Notebook

**What to build:** The bar above a Notebook's pages always shows: **‹**, the Chapter's name, **›** and **+ Chapter** at its end. Until now it came only with a second Chapter, and **+ Chapter** was one of many buttons in the toolbar. A study Notebook has one Chapter, so in learning the feature looked gone.

**Choices made here,** not the owner's picks:

- **Where the bar is narrower than 320 dp, + Chapter is only +.** The buttons then keep their place and the name keeps some room.
- **The only Chapter's name is saved once it is changed.** A lone Chapter was never written to the Ink file, so its new name was lost on the next open. A lone "Chapter 1" is still left out, so opening a Notebook or undoing the rename leaves the file without the field.

**Not in this ticket:** a sideways finger swipe between Chapters.

**Blocked by:** 58

**Status:** in progress

**Touches:** app-viewer, core-session (`InkHistory.kt` only)

**Effort:** medium

- [ ] The bar with one Chapter stored, none stored and a damaged list; none on a lecture PDF; on a read-only Notebook only with two or more (tested)
- [ ] Opening a Notebook leaves its Ink file byte for byte as it was (tested)
- [ ] Renaming the only Chapter lasts after closing, and is one undo step (tested)
- [ ] A palm on the bar while the pen writes adds nothing, and a finger does (device test)
- [ ] On the emulator, in `y1s1/circuit`: the Notebook Start makes, with the AI panel; add, write, switch, rename, undo; the scratch pad and back; close and reopen; Export order
- [ ] On the emulator: portrait, landscape and a split; a Notebook from an older build

**Owner steps:** none: covered on the emulator.
