# 58: Rename a Chapter; links open in its Chapter

**What to build:** Long-pressing a Chapter's name renames it (an undo step). A page jump, a Red ink row and an Entry's "Open in Document" open the Chapter that holds the page first, then the page. Spec: `docs/specs/tutor-and-chapters.md`, stories 16 and 18.

**Blocked by:** 57

**Status:** ready

**Touches:** core-ink, app-viewer

**Effort:** low

- [ ] Rename is saved in the Ink file and undoable (tested)
- [ ] Finding the Chapter for a page ID is tested, including Inserted pages and a removed first page
- [ ] Page jump, Red ink rows and Entries open the right Chapter
- [ ] On the emulator: rename a Chapter; a Red mark in Chapter 3 opened from the Red ink list lands in Chapter 3
