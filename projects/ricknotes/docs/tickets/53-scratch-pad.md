# 53. A scratch pad per Document

Each PDF or Notebook has its own numbered Questions. A Question is one fixed-width page that grows downwards. Scratch ink stays out of Export with ink, the Revision log and the Red ink list.

## Part 1. Saved files and core logic

- [x] Reopen two Questions, including one three screens tall.
- [x] Save each Question as `<name>.pdf.scratch/<id>.json`. The positive Question number is its ID. The one-page Ink file also holds `questionId` and `heightPt` in PDF points. Keep previous Versions inside the pad.
- [x] Send saves the strokes first, then writes one `sent/<id>-<timestamp>.json` inside the pad. It contains `questionId`, `heightPt` and `timestamp` in epoch milliseconds. A failed save leaves no signal.
- [x] Hide the pad in the tree. Rename and move it with the Document and roll back failed edits.
- [x] Check that Export produces the same pages with and without the pad.

**Status:** done

Part 1 is built. Part 2 moved to tickets 54–56 (`docs/specs/tutor-and-chapters.md`): the planned watcher is dropped, and Send becomes Done and Stuck.

## Part 2. Document screen and tablet check (moved to tickets 54–56)

- [ ] Open the right panel from the toolbar and fold it to an edge tab without losing work.
- [ ] List numbered Questions, start a new one and switch by swipe or tap.
- [ ] Grow the page as the pen nears the bottom. Support the same pens, eraser, Lasso and Undo.
- [ ] Wire Send to Claude to the core save and signal operation. FolderSync carries both files to Drive for the watcher to wake the open chat once.
- [ ] On the emulator, write, grow and send a Question with verify-ricknotes.
