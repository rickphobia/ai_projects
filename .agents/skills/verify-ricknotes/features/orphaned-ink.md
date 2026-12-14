# Orphaned ink

Source: ticket `35-orphaned-ink.md`; `projects/ricknotes/docs/how-it-works.md` (`home/StudyFolderTree`, `home/TreeEditDialogs`).

## What it does

An Ink file whose matching PDF is missing (for example after renaming a PDF on Drive) appears greyed in the home screen tree labelled `Orphaned ink`. Tapping or long-pressing it offers `Link to PDF…`, which lists PDFs in the same folder without ink and renames the Ink file, `.assets` and `.versions` to match the chosen PDF.

## Drive

1. Push `sample.pdf` into `/sdcard/RickNotesTest/sample.pdf`, and create a stray valid Ink file beside it:
   ```bash
   serial="$(bash .agents/skills/verify-ricknotes/helpers/emulator-serial.sh)" && \
     "${ANDROID_HOME:-$HOME/Android/Sdk}/platform-tools/adb" -s "$serial" shell \
       'printf "%s\n" "{\"formatVersion\":3,\"pdfPageCount\":1,\"pages\":[{\"id\":\"pdf-1\"}],\"strokes\":[]}" > /sdcard/RickNotesTest/old.pdf.ink.json'
   ```
2. Pick `/sdcard/RickNotesTest` as in `open-a-pdf.md`.
3. Dump the UI on the home screen and confirm `old.pdf` and `Orphaned ink` are shown. Capture a screenshot.
4. Tap `old.pdf` (`tap-text.sh "old.pdf"`), dump the UI, tap `Link to PDF…`, dump the UI in the link dialog, and tap `sample.pdf`.
5. Dump the UI again and confirm `Orphaned ink` is gone; check `adb -s "$serial" shell ls /sdcard/RickNotesTest` confirms `sample.pdf.ink.json` exists and `old.pdf.ink.json` does not. Capture screenshot and logcat.

## Evidence

- Screenshot of the home tree showing `old.pdf` labelled `Orphaned ink`.
- Screenshot after linking showing `Orphaned ink` gone, plus `ls /sdcard/RickNotesTest` showing `sample.pdf.ink.json`.
- `$EVIDENCE/logcat.txt` with no errors.

## Cleanup

Remove `/sdcard/RickNotesTest` on the emulator (`serial="$(bash .agents/skills/verify-ricknotes/helpers/emulator-serial.sh)" && adb -s "$serial" shell rm -rf /sdcard/RickNotesTest`) and run `bash .agents/skills/verify-ricknotes/helpers/shutdown.sh`.
