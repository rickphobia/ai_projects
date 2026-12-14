# Red ink list

Source: tickets `40-red-ink-list.md`, `41-not-a-mistake.md`, `42-add-mistake-from-a-red-mark.md`, `43-open-zoomed-to-the-red-mark.md`, and `44-no-duplicates-from-lasso-or-deletes.md`; `projects/ricknotes/docs/how-it-works.md` (Red ink).

## What it does

Red pen strokes (not highlighter) drawn close in time and space are grouped into Red marks once 60 s have passed since the group's last stroke. A `Red ink · N` toolbar badge lists them with thumbnails; each row jumps to the mark, hides it with `Not a mistake`, or logs it with `Add mistake` (opening zoomed to the mark in Revision log/Review without re-offering logged marks).

## Drive

Needs the tablet: not checkable on the emulator. Writing live red pen strokes to verify grouping distance/timing, jumping to marks, `Not a mistake`, and `Add mistake` requires the real stylus on the tablet.

## Evidence

On the tablet, draw red pen marks on two pages inside a Course folder, wait 60 s, verify `Red ink · N` appears, tap a row to jump, hide one with `Not a mistake`, and add the others with `Add mistake` confirming no duplicates remain.

## Cleanup

No emulator resources are used. On the tablet, remove the test Entries and throwaway red ink from the test Study folder copy.
