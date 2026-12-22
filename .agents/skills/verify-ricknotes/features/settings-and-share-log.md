# Settings and Share log

Source: tickets `03-pick-study-folder.md`, `07-shareable-log.md`, `11-pens-and-highlighter.md`, and `14-palm-safety-and-gestures.md`; `projects/ricknotes/docs/how-it-works.md` (Logging); `projects/ricknotes/docs/debugging.md`.

## What it does

The `Settings` screen shows the active `Study folder` with `Change folder`, the `Favourite pens` order editor, `Finger gestures` switches (`Finger erase`, `Two-finger tap to undo`, `Three-finger tap to redo`), and `Share log`, which copies the rolling log file into cache and opens Android's share chooser.

## Drive

1. Pick `/sdcard/RickNotesTest` as in `open-a-pdf.md` so RickNotes is on the home screen.
2. Tap `Settings` (`tap-text.sh "Settings"`), dump the UI, and confirm `Study folder`, `Change folder`, `Favourite pens`, `Finger gestures`, and `Share log` are shown. Capture a screenshot.
3. Tap `Share log` (`tap-text.sh "Share log"`), wait 1 s, dump the UI, and capture a screenshot confirming the Android share chooser (`Send the RickNotes log`) opened.
4. Capture logcat (`logcat.sh "$EVIDENCE/logcat.txt"`).

## Evidence

- Screenshot of the `Settings` screen showing the Study folder path, Favourite pens, Finger gestures, and Share log.
- Screenshot of the Android share chooser after tapping `Share log`.
- `$EVIDENCE/logcat.txt` containing `sharing the log (` with a non-zero byte count.

## Cleanup

Remove `/sdcard/RickNotesTest` on the emulator (`serial="$(bash .agents/skills/verify-ricknotes/helpers/emulator-serial.sh)" && adb -s "$serial" shell rm -rf /sdcard/RickNotesTest`) and run `bash .agents/skills/verify-ricknotes/helpers/shutdown.sh`.
