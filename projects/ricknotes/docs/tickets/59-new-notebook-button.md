# 59: + Notebook button

**What to build:** A + Notebook button on the home screen and in the Document toolbar runs New Notebook (ticket 37: background choice, naming, `pnotes`) in the course I'm in: the Course folder of the Document in the Focused Pane, or on home the newest Recent Document's. With no course to work out, it asks for the folder. The long-press stays. Spec: `docs/specs/tutor-and-chapters.md`, stories 22–23.

**Blocked by:** None (can start immediately)

**Status:** ready

**Touches:** app-home, core-studyfolder, app-viewer (the toolbar button only)

**Effort:** low

- [ ] Picking the folder (Focused Pane's Course folder, newest Recent Document's, or ask) is tested in the Study folder
- [ ] The button shows on home and in the Document toolbar and opens the new Notebook
- [ ] On the emulator: + Notebook from an open lecture makes `Notes <date>.pdf` in that course's `pnotes`
