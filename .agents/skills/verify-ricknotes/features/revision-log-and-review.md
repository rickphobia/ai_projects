# Revision log, Review with Redo and Log PDF

Source: tickets `20-add-mistake-and-key-point.md`, `21-revision-log-screen.md`, `22-review.md`, `23-redo.md`, and `45-export-a-revision-log-as-pdf.md`; `projects/ricknotes/docs/how-it-works.md` (Log PDF, `RevisionLogScreen`, `ReviewScreen`).

## What it does

Lassoing an area offers `Add mistake` and `Add key point`, saving front/back Snips into the Course folder's `_revision_log/revision_log.json`. The Course's `Revision log` filters (`All`, `Mistakes`, `Key points`), edits, deletes, opens Entries in their Document, and exports `<course> revision log.pdf` (`Export PDF`).

`Review` runs Anki-style spaced repetition (`Show answer`, `Again`, `Good`) with a pen Redo pad for Mistakes.

## Drive

1. Push a PDF into `/sdcard/RickNotesTest/y1s1/circuit` (a Course folder), pick `RickNotesTest` as the Study folder and open the PDF, as in `open-a-pdf.md`.
2. Tap `Lasso`, loop part of the page with the pen and tap `Add mistake`. Loop another part and tap `Add key point`.
3. Open the course's `Revision log`: both Entries are there. The front has the page and its Pictures, the back the ink too.
4. **Review:** new cards aren't due yet. Stop the app, set their due dates in `_revision_log/revision_log.json` to today and open `Review`. Write on the Redo pad with the pen, tap `Show answer`, then `Good`. The Redo is saved with that card.
5. **Log PDF:** tap `Export PDF`, pull `<course> revision log.pdf` with `adb` and look at its pages.
6. When your change touches Entries, update from an older build that has some: the log and the Snips stay byte for byte the same.

**Not tried on the emulator yet,** so try it when your change touches it: the filters (`All`, `Mistakes`, `Key points`), editing or deleting an Entry, and opening it in its Document.

## Evidence

Screenshots of both Entries, a card's front and back and the Redo, and the pages of the pulled PDF.

## Cleanup

Remove the test folder and shut down as in `open-a-pdf.md`.
