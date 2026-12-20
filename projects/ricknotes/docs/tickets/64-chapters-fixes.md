# 64: Chapters fixes from the audit of PR #397

**What to build:** Fix what the audit of ticket 57's PR (#397, Sonnet 5.5, 20 Dec 2026) found.
Bad `chapters` boundaries make the whole Notebook unopenable, though the field is optional.
Add page can land after Chapter 1, or throw from the click handler, when a boundary page is missing.
Undo then redo of + Chapter brings back the old Chapter's scroll and zoom.
Switching Chapters is saved to the Layout only after the save delay.
Hidden-Tab tracking reads the unfiltered page list.
Two ticked criteria have a test that can't fail, or none.
Red ink jumps and renaming are ticket 58's, not this one. Start each fix from the finding's own input: a test that fails on `main` first, and drop what can't be reproduced, with what was tried, in the PR body. Spec: `docs/specs/tutor-and-chapters.md`, stories 12–15, 17, 19–21 and "Chapters".

**Blocked by:** 58 (Rename a Chapter; links open in its Chapter)

**Status:** ready

**Touches:** core-ink, app-viewer

**Effort:** medium

- [ ] An Ink file whose `chapters` boundaries are bad (unknown page ID, out of order, not starting at the first page) opens as one Chapter with a logged warning, never as a damaged file; its ink stays editable (tested)
- [ ] Add page and Insert page after never throw from a click; with a missing boundary they add inside the Chapter shown, not after Chapter 1 (tested)
- [ ] Undo then redo of + Chapter starts the re-created Chapter at its first page and the current zoom (tested)
- [ ] The open Chapter is saved with the Layout when it changes, so a kill right after switching reopens it
- [ ] Hidden-Tab position tracking uses the Chapter's own page list, the one the viewer shows (tested)
- [ ] A test of the Export plan that fails if Chapters change the page order (ticket 57's Export test builds both plans from one list, so it can't fail)
- [ ] The viewer's Chapter logic (‹ › only with 2+ Chapters, each Chapter's scroll place, the open Chapter restored) moves out of the Composables into code with a unit test (ticket 57's viewer criterion was ticked with no test)
- [ ] A newly visited Chapter starts at the current zoom; `DocumentInk.chapters` has a declared type
- [ ] On the emulator: a Notebook with a hand-damaged `chapters` field opens; + Chapter, undo, redo; switch Chapters and kill the app at once: it reopens on that Chapter

**Owner steps:** the on-tablet check (in the PR body): switch Chapters, close the app at once, reopen.
