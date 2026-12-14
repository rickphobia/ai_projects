# Folder tree editing

Source: ticket `34-rename-move-and-new-folder.md`; `projects/ricknotes/docs/how-it-works.md` (`home/TreeEditDialogs`, `home/TreeEditing`).

## What it does

From the home screen you can create folders (`New folder`), rename folders and Documents (`Rename`), and move them to another folder (`Move to…`). Renaming or moving a Document carries its `.ink.json`, `.assets` and `.versions` along.

## Drive

1. Push `sample.pdf` into `/sdcard/RickNotesTest` and pick `/sdcard/RickNotesTest` as in `open-a-pdf.md`.
2. On the home screen, tap `New folder`, dump the UI, enter `Unit1` (`serial="$(bash .agents/skills/verify-ricknotes/helpers/emulator-serial.sh)" && adb -s "$serial" shell input text Unit1`), and tap `Create`. Confirm `Unit1` appears in the tree.
3. Dump the UI to get `sample.pdf`'s bounds, long-press its centre (`adb -s "$serial" shell input swipe X Y X Y 800`), dump the UI, and tap `Move to…`.
4. Dump the UI inside the Move dialog, tap `Unit1`, then tap `Move here`. Confirm `sample.pdf` is now inside `Unit1` (check via `adb -s "$serial" shell ls /sdcard/RickNotesTest/Unit1`).
5. Long-press `sample.pdf`, tap `Rename`, replace the name, and tap `Rename` to confirm. Capture screenshots and logcat.

## Evidence

- Screenshot of the home tree showing `Unit1` and the moved/renamed PDF inside it.
- Output of `adb -s "$serial" shell ls -R /sdcard/RickNotesTest` showing the file at its new path.
- `$EVIDENCE/logcat.txt` with no tree-edit errors.

## Cleanup

Remove `/sdcard/RickNotesTest` on the emulator (`serial="$(bash .agents/skills/verify-ricknotes/helpers/emulator-serial.sh)" && adb -s "$serial" shell rm -rf /sdcard/RickNotesTest`) and run `bash .agents/skills/verify-ricknotes/helpers/shutdown.sh`.
