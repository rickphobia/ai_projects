# Dropped Pictures and PDF drops

Source: tickets `24-drop-a-screenshot.md`, `25-move-resize-delete-picture.md`, and `26-drop-a-pdf.md`; `projects/ricknotes/docs/how-it-works.md` (Pictures, Dropping a PDF in).

## What it does

Dragging a PNG, JPEG or WebP image (up to 50 MB) from another app in split screen onto an open page copies it into `<pdf>.assets/` and places it as a Picture under the ink, where the Lasso can move, resize or delete it. Dragging a PDF onto a home-tree folder or open page copies it safely into that folder and opens it in a new Tab.

## Drive

The emulator's Files app is the other app.

1. Put a PNG and a PDF in `/sdcard/Download`, then open a Document in RickNotes.
2. **Split screen:** open Files with `am start -n com.google.android.documentsui/com.android.documentsui.files.FilesActivity`, send `input keycombination META_LEFT CTRL_LEFT DPAD_RIGHT` and tap `RickNotes` in the launcher. Tap it: `am start` ends the split. Both halves take a few seconds to draw.
3. **Drag:** hold one file for 0.8 s to select it and let go. Then `input motionevent DOWN` on it, wait 1 s, `MOVE` in about eight steps, wait 0.3 s and `UP`. Without the first hold, Files selects more files instead.
4. Drop the PNG on a page: a Picture appears there and its image in `<pdf>.assets/`.
5. Drop the PDF on a page, then on a folder row of the home tree. Each time a copy lands in that folder (`name (2).pdf` if the name is taken) and opens in a new Tab.
6. **Picture:** with `Lasso` on, tap it with the pen (a loop never selects a Picture). Drag it, drag its bottom-right corner to resize it, and undo. Keep the corner away from the screen's bottom edge, or the drag goes home.

**Not tried on the emulator yet,** so try it when your change touches it: `Delete` on a selected Picture.

**Only on the tablet:** dragging its own screenshot preview.

## Evidence

Screenshots of the split screen before and after each drop, `ls` of the folder and of `.assets/`, and the Picture's position and size in the Ink file after each step.

## Cleanup

Delete the two files from `/sdcard/Download`. Remove the test folder and shut down as in `open-a-pdf.md`.
