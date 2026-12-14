# Inserted pages

Source: ticket `36-inserted-pages.md`; `projects/ricknotes/docs/how-it-works.md` (Inserted pages).

## What it does

The page menu (`Page menu`) on any page of a Document inserts an A4 portrait Blank, Lined, Grid or Dotted page after the current page without modifying the PDF. Inserted pages live in the v3 `.ink.json` file, can be removed via `Remove page N`, and undo brings a removed page back.

## Drive

1. Open `sample.pdf` (1 page) as in `open-a-pdf.md` and record its byte size (`serial="$(bash .agents/skills/verify-ricknotes/helpers/emulator-serial.sh)" && adb -s "$serial" shell ls -l /sdcard/RickNotesTest/sample.pdf`).
2. Tap `Page menu` (`bash .agents/skills/verify-ricknotes/helpers/tap-text.sh "Page menu"`), dump the UI to confirm `Insert page after page 1`, and tap `Grid`.
3. Wait 1 s, dump the UI, confirm the page indicator now reads `2 / 2`, and capture a screenshot of the inserted grid page.
4. Tap `Page menu`, dump the UI to confirm `Remove page 2`, tap `Remove page 2`, and confirm the page indicator returns to `1 / 1`.
5. Tap `Undo` (`content-desc="Undo"`) and confirm the page indicator returns to `2 / 2`. Confirm `sample.pdf` size on `/sdcard` is unchanged. Capture screenshot and logcat.

## Evidence

- Screenshot of the inserted grid page with page indicator `2 / 2`.
- Screenshot after removing (`1 / 1`) and after `Undo` (`2 / 2`).
- `ls -l` output showing `sample.pdf` is unchanged and `sample.pdf.ink.json` was written beside it, plus `$EVIDENCE/logcat.txt`.

## Cleanup

Remove `/sdcard/RickNotesTest` on the emulator (`serial="$(bash .agents/skills/verify-ricknotes/helpers/emulator-serial.sh)" && adb -s "$serial" shell rm -rf /sdcard/RickNotesTest`) and run `bash .agents/skills/verify-ricknotes/helpers/shutdown.sh`.
