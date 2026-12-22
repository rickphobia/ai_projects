# Add PDF

Source: ticket `68-add-pdf-button.md`; `projects/ricknotes/docs/how-it-works.md` (Add PDF).

## What it does

`Add PDF` on the home screen opens Android's file picker for PDFs, asks for the folder in the `Add PDF to` dialog (starting on the newest Recent Document's Course folder, else the top), copies the PDF in and opens it. A taken name becomes `(2)`.

## Drive

1. Push `sample.pdf` to `/sdcard/RickNotesTest/y1s1/circuit`, and a second PDF named `added.pdf` to `/sdcard/Download`. Pick `/sdcard/RickNotesTest` as in `open-a-pdf.md`.
2. Tap `Add PDF` and press Back in the file picker: home shows again with no dialog. Tap `Add PDF`, pick `added.pdf` (dump the UI in the file picker before each tap), and tap `Cancel` in `Add PDF to`. Confirm no `added*.pdf` in `/sdcard/RickNotesTest`.
3. Open `sample.pdf` and go back home, so it is the newest Recent Document. Tap `Add PDF`, pick `added.pdf`, confirm the dialog shows `y1s1/circuit`, and tap `Add here`. Confirm the Document opens and the file is in the course.
4. Do it again and confirm `added (2).pdf` opens.
5. Turn the screen with the dialog open (`adb -s "$serial" shell settings put system user_rotation 1`, with `accelerometer_rotation` 0): the dialog comes back. Open the file picker, kill the app with `adb -s "$serial" shell am kill com.rickphobia.ricknotes`, then pick: the dialog shows. Each adds one copy.
6. Pick a text file renamed to `.pdf`: `Only PDFs can be added to a folder.` shows and nothing is added. Delete the picked file from `/sdcard/Download` while the dialog is open, then tap `Add here`: `Couldn't read that PDF, so nothing was added.` shows.

## Evidence

- Screenshots of the button, of the `Add PDF to` dialog on the course, and of the opened copy.
- `adb -s "$serial" shell ls /sdcard/RickNotesTest/y1s1/circuit` after each step, and `$EVIDENCE/logcat.txt` with its `Add PDF` and `copied a PDF in` lines.

## Cleanup

Set `user_rotation` back to 0. Remove `/sdcard/RickNotesTest` and the test files in `/sdcard/Download` on the emulator, then run `bash .agents/skills/verify-ricknotes/helpers/shutdown.sh`.
