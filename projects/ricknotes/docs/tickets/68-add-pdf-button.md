# 68: Add PDF button on the home screen

**What to build:** A PDF comes into the Study folder only by drag and drop (ticket 26) or Share → RickNotes (ticket 27).
An Add PDF button beside + Notebook and New folder on the home screen opens Android's file picker for PDFs, then asks for the folder, starting on the Course folder of the newest Recent Document (the top of the Study folder when there is none).
The folder is shown and can be changed before anything is copied. The PDF is then copied in with the same code as Share → RickNotes, and opened.
Not in this ticket: a button inside a Document, several files at once, anything but PDFs.

**Blocked by:** 67 (Course folders are two levels in)

**Status:** ready

**Touches:** app-home, app-imports

**Effort:** low

- [ ] The folder question starts on the newest Recent Document's Course folder, else the top (tested)
- [ ] A taken name becomes `(2)`; cancelling the file picker or the folder question copies nothing (tested where the state lives)
- [ ] Turning the tablet, or Android killing the app while the file picker is open, neither loses the pick silently nor copies it twice
- [ ] A picked file that can't be read, or isn't a PDF, shows the usual message and leaves nothing behind
- [ ] On the emulator: a PDF picked from Downloads and put in a course opens there; added again it becomes `(2)`; cancelling at each step adds nothing

**Owner steps:** none: covered on the emulator.
