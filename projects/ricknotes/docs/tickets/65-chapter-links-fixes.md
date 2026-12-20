# 65: Chapter links and rename fixes from the audit of PR #398

**What to build:** Fix what the audit of ticket 58's PR (#398, Sonnet 5.5, 20 Dec 2026) found.
Opening an Entry's page catches only a damaged Ink file inside a bare `scope.launch`, so any other read error crashes the app, and a double tap opens it twice.
A saved page index past the end of the page list throws when the Chapters view opens.
Page jump asks for a Notebook-wide number while the indicator counts within the Chapter.
An Entry's page is ignored for a Tab that is already open.
Rename's edge cases and the open-in-Chapter routes have no test.
Start each fix from the finding's own input: a test that fails on `main` first, and drop what can't be reproduced, with what was tried, in the PR body. Spec: `docs/specs/tutor-and-chapters.md`, stories 16 and 18.

**Blocked by:** 64 (the same Chapter navigation code)

**Status:** ready

**Touches:** core-ink, app-viewer

**Effort:** low

- [ ] Open in Document never crashes on an Ink file it can't read: it opens at the recorded page and logs why; a double tap opens it once (tested at the route)
- [ ] A saved page index past the end of the page list, or an empty list, opens the Notebook's first page instead of throwing (tested)
- [ ] Page jump counts the way the indicator does: within the Chapter shown, with the Chapter's page count as the limit (tested)
- [ ] An Entry's "Open in Document" moves an already open Tab to the Entry's Chapter and page (tested)
- [ ] Renaming tests cover a blank name (refused, not thrown), surrounding spaces trimmed, and an unknown Chapter; `savedPageIndex` tests cover a missing and a removed page
- [ ] The "why" comments ticket 58 dropped are back ("not an undo step" in `DocumentInk`), and its KDoc is well-formed
- [ ] On the emulator: kill the app mid-sync of a Notebook and open an Entry from it: no crash; jump to page 2 inside Chapter 3: Chapter 3's second page

**Owner steps:** the on-tablet check (in the PR body): open a Red ink row and an Entry that sit in Chapter 3.
