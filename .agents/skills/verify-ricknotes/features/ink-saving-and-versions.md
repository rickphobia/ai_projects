# Ink saving and Versions

Source: tickets `09-save-and-reopen.md`, `10-versions.md`, and `48-versions-only-when-ink-changed.md`; `projects/ricknotes/docs/how-it-works.md` (`DocumentSession`, `VersionStore`); `projects/ricknotes/docs/debugging.md` (Getting old ink back).

## What it does

Ink auto-saves to `<pdf>.ink.json` 2 s after the last stroke and immediately on backgrounding or closing, via a hidden `.tmp` file flushed and atomically renamed. Opening an inked Document takes a Version in `.versions/` only when the Ink file differs from the newest Version (and at most every 15 minutes while writing, keeping 10). A damaged Ink file opens read-only without overwriting it.

## Drive

Needs the tablet: not checkable on the emulator end to end. Creating real strokes to verify 2 s auto-save, background save, force-close recovery, and `.versions/` rotation requires the stylus on the tablet. (Unit tests in `core` cover `DocumentSession` and `VersionStore` with a fake clock.)

## Evidence

On the tablet, write strokes with the pen, wait 2 s or switch apps, force-close and reopen to verify all strokes persist, and inspect `saved <file>.ink.json:` in Settings → Share log or logcat.

## Cleanup

No emulator resources are used. On the tablet, remove any throwaway test PDF and its `.ink.json` / `.versions/` files from the test copy of the Study folder.
