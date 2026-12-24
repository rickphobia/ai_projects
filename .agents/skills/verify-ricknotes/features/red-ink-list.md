# Red ink list

Source: tickets `40-red-ink-list.md`, `41-not-a-mistake.md`, `42-add-mistake-from-a-red-mark.md`, `43-open-zoomed-to-the-red-mark.md`, and `44-no-duplicates-from-lasso-or-deletes.md`; `projects/ricknotes/docs/how-it-works.md` (Red ink).

## What it does

Red pen strokes (not highlighter) drawn close in time and space are grouped into Red marks once 60 s have passed since the group's last stroke. A `Red ink · N` toolbar badge lists them with thumbnails; each row jumps to the mark, hides it with `Not a mistake`, or logs it with `Add mistake` (opening zoomed to the mark in Revision log/Review without re-offering logged marks).

## Drive

1. Push a PDF into `/sdcard/RickNotesTest/y1s1/circuit` (a Course folder), pick `RickNotesTest` as the Study folder and open the PDF, as in `open-a-pdf.md`.
2. Tap `Red pen` and draw two strokes close together. After 60 s the toolbar shows `Red ink · 1`.
3. Tap it: the row shows the page number and a thumbnail of the mark, with any Picture under it. Tap `Not a mistake`: the row goes, and with the last one the list closes and the badge disappears.
4. Draw another mark, wait 60 s and tap `Add mistake`. Its Entry has the whole page with the mark outlined on the back.
5. Recolour a stroke to red with the Lasso: the badge doesn't count it.

**Not tried on the emulator yet,** so try it when your change touches it: tapping a row to jump to its mark.

## Evidence

Screenshots of the badge, the list and the Entry.

## Cleanup

Remove the test folder and shut down as in `open-a-pdf.md`.
