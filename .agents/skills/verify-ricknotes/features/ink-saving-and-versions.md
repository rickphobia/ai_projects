# Ink saving and Versions

Source: tickets `09-save-and-reopen.md`, `10-versions.md`, and `48-versions-only-when-ink-changed.md`; `projects/ricknotes/docs/how-it-works.md` (`DocumentSession`, `VersionStore`); `projects/ricknotes/docs/debugging.md` (Getting old ink back).

## What it does

A stroke is kept the moment the pen lifts. Ink auto-saves to `<pdf>.ink.json` 2 s after the last stroke, at most 10 s after the oldest unsaved one while the pen keeps writing, and immediately on backgrounding or closing. A failed save is tried again every 5 s.
Each save goes via a hidden `.tmp` file flushed and atomically renamed. Opening an inked Document takes a Version in `.versions/` only when the Ink file differs from the newest Version (and at most every 15 minutes while writing, keeping 10). A damaged Ink file opens read-only without overwriting it.

## Drive

1. Open a PDF as in `open-a-pdf.md` and draw a stroke. After 3 s it is in `<pdf>.ink.json`, and logcat says `saved <pdf>.ink.json`.
2. **Writing without a pause:** draw strokes less than 2 s apart for 30 s, then `am force-stop` the app. Only strokes from about the last 10 s may be missing.
3. **Leaving:** draw a stroke, then go home, close the Tab or switch Tabs at once. The stroke is in the file.
4. **Versions:** close the Tab and open it again. `.versions/` beside the PDF gets one Version, and none on the next open if the ink didn't change.
5. **Damaged Ink file:** stop the app, write `{ broken` into the Ink file and open the PDF. It says the file can't be read and opens read-only. A pen stroke leaves the file as it was.
6. **Update:** when your change touches saving, write ink with the older build, install the new one without `--fresh`, and compare the files' checksums.

Count strokes in the file, not on the screen. Just after the app comes back, Android may have no window to give the pen to: `InputDispatcher: No new touched window` names strokes that never reached the app.

## Evidence

Stroke counts or checksums before and after each step, `ls` of `.versions/`, a screenshot of the read-only message and the `saved` lines in logcat.

## Cleanup

Remove the test folder and shut down as in `open-a-pdf.md`.
