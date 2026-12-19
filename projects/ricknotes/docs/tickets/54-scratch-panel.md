# 54: Scratch panel on the Document screen

**What to build:** A scratch button in the Document toolbar opens a side panel holding the Document's Scratch pad (ticket 53 Part 1's saved Questions). It lists the numbered Questions, starts a new one, and switches by tap or swipe.
The Question's page is written on with the toolbar's pens, highlighter and eraser, and its own Undo and Redo (the Lasso comes in ticket 60) and grows downward as the pen nears its bottom. Each change is saved through `ScratchStore`. The panel folds to an edge tab without losing work. Spec: `docs/specs/tutor-and-chapters.md`, stories 1–4.

**Blocked by:** 53 (A scratch pad per Document)

**Status:** ready

**Touches:** core-scratch, app-viewer

**Effort:** medium

- [ ] The toolbar button opens the panel; folding it to the edge tab and back keeps the Question and its ink
- [ ] The panel lists numbered Questions; + starts the next number; tap or swipe switches; each reopens as it was left
- [ ] Pens, highlighter, eraser, Undo and Redo work on a Question; the page grows as the pen nears its bottom, and a Question three screens tall reopens whole
- [ ] Scratch ink never shows on the Document, in Export with ink, or in the Red ink list (tested at the core seam where it can be)
- [ ] On the emulator with `verify-ricknotes`: open the panel, write, grow, switch Questions, fold, reopen the Document; screenshots in the PR

**Owner steps:** the on-tablet check in the Preview app (in the PR body): write two Questions with the pen, one long enough to grow, fold the panel, force-close, reopen.
