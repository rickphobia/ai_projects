# Conflict copies

Source: ticket `39-conflict-copies-and-sync-setup.md`; `projects/ricknotes/docs/how-it-works.md` (Conflict copies, Files changed on disk while open); `projects/ricknotes/docs/debugging.md`.

## What it does

When FolderSync or RickNotes leaves a Conflict copy beside a Document's Ink file (for example `<pdf>.ink.json.<timestamp>.foldersync.old`), opening the Document shows an error banner naming the copy with `Keep mine` and `Keep the other` buttons and keeps the Document read-only until one side is chosen. The unchosen side is moved into `.versions` so nothing is deleted.

## Drive

1. Push `sample.pdf` into `/sdcard/RickNotesTest/sample.pdf`, and create both `sample.pdf.ink.json` and a Conflict copy beside it:
   ```bash
   ADB="${ANDROID_HOME:-$HOME/Android/Sdk}/platform-tools/adb"
   serial="$(bash .agents/skills/verify-ricknotes/helpers/emulator-serial.sh)" && {
     INK='{"formatVersion":3,"pdfPageCount":1,"pages":[{"id":"pdf-1"}],"strokes":[]}'
     "$ADB" -s "$serial" shell "printf '%s\n' '$INK' > /sdcard/RickNotesTest/sample.pdf.ink.json"
     "$ADB" -s "$serial" shell "printf '%s\n' '$INK' > /sdcard/RickNotesTest/sample.pdf.ink.json.2026-11-23_23.34.39.foldersync.old"
   }
   ```
2. Pick `/sdcard/RickNotesTest` and open `sample.pdf` as in `open-a-pdf.md`.
3. Dump the UI and confirm the conflict banner, `Keep mine`, and `Keep the other` appear. Capture a screenshot.
4. Tap `Keep mine` (`tap-text.sh "Keep mine"`), wait 1 s, dump the UI to confirm the banner disappears, and verify the copy moved into `/sdcard/RickNotesTest/.versions/`. Capture screenshot and logcat.

## Evidence

- Screenshot showing the Conflict copy banner with `Keep mine` and `Keep the other`.
- Screenshot after tapping `Keep mine` showing the banner gone, plus `adb -s "$serial" shell ls -la /sdcard/RickNotesTest/.versions`.
- `$EVIDENCE/logcat.txt` containing `found Conflict copy` and `kept mine`.

## Cleanup

Remove `/sdcard/RickNotesTest` on the emulator (`serial="$(bash .agents/skills/verify-ricknotes/helpers/emulator-serial.sh)" && adb -s "$serial" shell rm -rf /sdcard/RickNotesTest`) and run `bash .agents/skills/verify-ricknotes/helpers/shutdown.sh`.
