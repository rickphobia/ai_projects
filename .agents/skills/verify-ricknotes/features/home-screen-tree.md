# Home screen tree and Course folders

Source: tickets `17-home-screen-tree.md` and `18-course-folders.md`; `projects/ricknotes/docs/how-it-works.md` (`home/StudyFolderTree`, Sync app).

## What it does

The home screen shows a Recent Documents row (once a Document has been opened) and the Study folder as an expandable tree. App files (`.ink.json`, `.versions`, `.tmp`) are hidden. Long-pressing a folder marks or unmarks it as a Course folder, showing a `Course` label and a `Revision log` row inside it.

## Drive

1. Set up `/sdcard/RickNotesTest` with a subfolder (`CourseA`) containing `sample.pdf` plus a hidden companion `sample.pdf.ink.json`, then pick `/sdcard/RickNotesTest` as in `open-a-pdf.md`.
2. Run `dump-ui.sh` on the home screen: confirm `CourseA` appears and `sample.pdf.ink.json` does not. Tap `CourseA` to expand it, tap `sample.pdf` to open it, then tap `Back` (`content-desc="Back"`) and confirm `Recent` appears on the home screen.
3. Dump the UI to find `CourseA`'s bounds, long-press its centre (`serial="$(bash .agents/skills/verify-ricknotes/helpers/emulator-serial.sh)" && adb -s "$serial" shell input swipe X Y X Y 800`), dump the UI, and tap `Mark as course`.
4. Expand `CourseA` if closed and run `dump-ui.sh`: confirm `Course` and `Revision log` appear. Capture screenshots and logcat.

## Evidence

- Screenshot of the home screen showing the `Recent` row, `CourseA` marked `Course`, its `Revision log` row, and no `.ink.json` rows.
- `$EVIDENCE/logcat.txt` with `RickNotes` startup and Document open/close lines and no errors.

## Cleanup

Remove `/sdcard/RickNotesTest` on the emulator (`serial="$(bash .agents/skills/verify-ricknotes/helpers/emulator-serial.sh)" && adb -s "$serial" shell rm -rf /sdcard/RickNotesTest`) and run `bash .agents/skills/verify-ricknotes/helpers/shutdown.sh`.
