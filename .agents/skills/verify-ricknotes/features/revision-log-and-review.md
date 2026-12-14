# Revision log, Review with Redo and Log PDF

Source: tickets `20-add-mistake-and-key-point.md`, `21-revision-log-screen.md`, `22-review.md`, `23-redo.md`, and `45-export-a-revision-log-as-pdf.md`; `projects/ricknotes/docs/how-it-works.md` (Log PDF, `RevisionLogScreen`, `ReviewScreen`).

## What it does

Lassoing an area offers `Add mistake` and `Add key point`, saving front/back Snips into the Course folder's `_revision_log/revision_log.json`. The Course's `Revision log` filters (`All`, `Mistakes`, `Key points`), edits, deletes, opens Entries in their Document, and exports `<course> revision log.pdf` (`Export PDF`).

`Review` runs Anki-style spaced repetition (`Show answer`, `Again`, `Good`) with a pen Redo pad for Mistakes.

## Drive

Needs the tablet: not checkable on the emulator end to end. Creating Entries via the Lasso menu and writing Redos in Review require the stylus, and verifying the exported `<course> revision log.pdf` opens cleanly requires a second PDF reader app on the tablet.

## Evidence

On the tablet, add a Mistake and Key point via Lasso inside a Course folder, filter and inspect them in `Revision log`, run `Export PDF` and open the result in another PDF reader, and complete a `Review` card with a handwritten Redo.

## Cleanup

No emulator resources are used. On the tablet, delete the throwaway Entry and `<course> revision log.pdf` from the test Study folder copy.
