# 62: + Notebook fixes from the audit of PR #391

**What to build:** Fix what the audit of ticket 59's PR (#391, Sonnet 5.5, 20 Dec 2026) found in + Notebook.
The name dialog is lost on rotation or process death after the Notebook's PDF is already made.
The Study folder tree beside a Document may not show a Notebook made from the toolbar.
A split with focus on the second Pane was never checked.
`LocalNewNotebook` crashes when read outside the Document screen.
Start each fix from the finding's own input: a test that fails on `main` first. A finding that can't be reproduced is dropped, with what was tried in the PR body. Spec: `docs/specs/tutor-and-chapters.md`, stories 22–23.

**Blocked by:** 58 (tickets 57 and 58 change the same Document toolbar)

**Status:** ready

**Touches:** app-home, app-viewer (the toolbar button only)

**Effort:** low

- [ ] Rotating or killing the app with the name dialog open never leaves a new Notebook unnamed and unopened: the dialog comes back, or the Notebook opens under its default name with a short note (tested at the state seam)
- [ ] The Study folder tree beside a Document shows a Notebook made from the toolbar without a reload
- [ ] In a split, + Notebook in the toolbar uses the course of the Focused Pane's Document (tested where that course is picked)
- [ ] Reading `LocalNewNotebook` outside the Document screen doesn't crash
- [ ] The comment on why moving a Document to the folder it is already in is disabled is back in `TreeEditDialogs.kt`
- [ ] On the emulator: a split with focus on the second Pane makes the Notebook in that Document's course; rotating with the name dialog open keeps the Notebook named and opened

**Owner steps:** the on-tablet check (in the PR body): + Notebook from the toolbar in a split, then rotate the tablet with the name dialog open.
