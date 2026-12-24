# 107: Chapters always in sight in a Notebook

**What to build:** The bar above a Notebook's pages always shows: **‹**, the Chapter's name, **›** and **+ Chapter** at its end. Until now it came only with a second Chapter, and **+ Chapter** was one of many buttons in the toolbar. A study Notebook has one Chapter, so in learning the feature looked gone.

**Choices made here,** not the owner's picks:

- **Where the bar is narrower than 320 dp, + Chapter is only +.** The buttons then keep their place and the name keeps some room.
- **The only Chapter's name is saved once it is changed.** A lone Chapter was never written to the Ink file, so its new name was lost on the next open. A lone "Chapter 1" is still left out, so opening a Notebook or undoing the rename leaves the file without the field.

**Not in this ticket:** a sideways finger swipe between Chapters.

**Blocked by:** 58

**Status:** done

**Touches:** app-viewer, core-session (`InkHistory.kt` only)

**Effort:** medium

- [x] The bar with one Chapter stored, none stored and a damaged list; none on a lecture PDF; on a read-only Notebook only with two or more (tested)
- [x] Opening a Notebook leaves its Ink file byte for byte as it was (tested)
- [x] Renaming the only Chapter lasts after closing, is one undo step, and also lasts when a second Chapter is added and undone (tested)
- [x] On the emulator: a Notebook whose only Chapter was renamed opens in the build before this one, with its ink whole
- [x] A palm on the bar while the pen writes adds nothing, and a finger does (device test)
- [x] On the emulator, in `y1s1/circuit`: the Notebook Start makes, with the AI panel; add, write, switch, rename, undo; the scratch pad and back; close and reopen; Export order
- [x] On the emulator: portrait, landscape and a split; a Notebook from an older build

**Owner steps:** none: covered on the emulator.
