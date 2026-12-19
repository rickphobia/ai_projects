# 60: Lasso on a Question

**What to build:** The Lasso works on a scratch Question as on a Document: a loop selects strokes to move or delete them from the floating menu, as undo steps. Add mistake, Add key point and Snips stay Document-only, since scratch ink never goes to the Revision log. Spec: `docs/specs/tutor-and-chapters.md`, story 3 (Lasso part).

**Blocked by:** 54 (Scratch panel on the Document screen)

**Status:** ready

**Touches:** core-scratch, app-viewer

**Effort:** low

- [ ] Move and delete on a Question are undo steps in its editor (tested)
- [ ] The floating menu on a Question offers only Move and Delete
- [ ] On the emulator: select, move and delete strokes on a Question; screenshots in the PR
