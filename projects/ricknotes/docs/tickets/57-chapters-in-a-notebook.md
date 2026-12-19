# 57: Chapters in a Notebook

**What to build:** A Notebook can be split into Chapters. **+ Chapter** adds an Inserted page after the Notebook's last page with its background and starts a Chapter there named "Chapter N". The Document screen shows one Chapter at a time, its pages scrolling down, with ‹ › and the Chapter's name at the top; ‹ › returns to the page left in each Chapter. Add page and Insert page after stay inside the current Chapter. The page indicator counts within the Chapter. The Ink file gains an optional `chapters` list (`name`, `firstPage`); the page list itself is unchanged, so Export with ink comes out continuous. A Notebook without the field looks as today. Spec: `docs/specs/tutor-and-chapters.md`, stories 12–15, 17, 19–21.

**Blocked by:** 54

**Status:** ready

**Touches:** core-ink, app-viewer

**Effort:** medium

- [ ] Ink file round trip with and without `chapters`; an older file opens as one Chapter (tested)
- [ ] Document session: + Chapter, Add page inside a Chapter, removing a Chapter's first page (next page becomes first) and refusing its only page, each an undo step (tested)
- [ ] Export plan gives the same pages in the same order with and without Chapters (tested)
- [ ] ‹ › and the Chapter name show only on a Notebook with two or more Chapters; each Chapter keeps its scroll place; the open Chapter comes back with the Layout
- [ ] On the emulator: make a Notebook, add three Chapters, write a mark in each, switch with ‹ ›, export, and check page order in the exported PDF

**Owner steps:** the on-tablet check (in the PR body): a Notebook with three Chapters, ‹ › between them, Export opened in another reader.
