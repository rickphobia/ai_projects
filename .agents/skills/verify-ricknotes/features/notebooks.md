# Notebooks

Source: ticket `37-notebooks.md`; `projects/ricknotes/docs/spec.md` (story 59); `projects/ricknotes/docs/how-it-works.md` (`home/NotebookPdf`, `viewer/PageMenu`).

## What it does

Long-pressing a folder offers `New Notebook`, which asks for a background (`Blank`, `Lined`, `Grid`, or `Dotted`), creates an A4 portrait PDF with that background printed in, offers a rename dialog (`Open` / `Keep this name`), and opens it with an `Add page` button on its last page.

## Drive

1. Create `/sdcard/RickNotesTest/NotesTest` (with `sample.pdf` inside so the tree is non-empty) and pick `/sdcard/RickNotesTest` as in `open-a-pdf.md`.
2. Dump the UI on the home screen, long-press `NotesTest` (`serial="$(bash .agents/skills/verify-ricknotes/helpers/emulator-serial.sh)" && adb -s "$serial" shell input swipe X Y X Y 800`), dump the UI, and tap `New Notebook`.
3. Dump the UI, tap `Lined`, then in the `Notebook made: name it` dialog tap `Keep this name`.
4. Confirm the new Notebook opens (`1 / 1` and `Add page` visible in `dump-ui.sh`), take a screenshot, then tap `Add page` and confirm the page indicator updates to `2 / 2`. Capture a second screenshot and logcat.

## Evidence

- Screenshot of the opened lined Notebook on page `1 / 1` showing `Add page`.
- Screenshot after tapping `Add page` showing page `2 / 2`.
- `$EVIDENCE/logcat.txt` and `adb -s "$serial" shell ls /sdcard/RickNotesTest/NotesTest` confirming the generated `Notes *.pdf` file exists.

## Cleanup

Remove `/sdcard/RickNotesTest` on the emulator (`serial="$(bash .agents/skills/verify-ricknotes/helpers/emulator-serial.sh)" && adb -s "$serial" shell rm -rf /sdcard/RickNotesTest`) and run `bash .agents/skills/verify-ricknotes/helpers/shutdown.sh`.
