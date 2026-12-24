# Split view, Tabs and tree drawer

Source: tickets `29-tabs-in-one-pane.md`, `30-split-into-two-panes.md`, `31-divider-and-moving-tabs.md`, `32-tree-drawer.md`, and `33-drops-and-missing-documents-in-panes.md`; `projects/ricknotes/docs/how-it-works.md` (Panes and Tabs, Tree drawer).

## What it does

Documents open as Tabs in up to two Panes side by side (in landscape) with a draggable divider, a `Study folder tree` drawer to open more Documents without going home, and a Layout persisted in settings and restored on app restart.

## Drive

1. Push two PDFs (`sample.pdf` and a copy `second.pdf`) into `/sdcard/RickNotesTest` and open `sample.pdf` as in `open-a-pdf.md`.
2. Tap `Study folder tree` (`tap-text.sh "Study folder tree"`), dump the UI, and tap `second.pdf` to open a second Tab in the same Pane; close the drawer with `Close the tree` if still open.
3. Tap `Open in the other Pane` (`tap-text.sh "Open in the other Pane"`), dump the UI, and capture a screenshot showing two side-by-side Panes.
4. Force-stop and relaunch without `--fresh` (`serial="$(bash .agents/skills/verify-ricknotes/helpers/emulator-serial.sh)" && adb -s "$serial" shell am force-stop com.rickphobia.ricknotes && adb -s "$serial" shell monkey -p com.rickphobia.ricknotes -c android.intent.category.LAUNCHER 1`), dump the UI, and confirm the two-Pane Layout is restored. Capture screenshot and logcat.
5. **Divider:** `input swipe` from the gap between the Panes moves it, and two quick `input tap`s on it make them equal. The pen can't drag it, nor a palm while the pen writes.
6. **A Tab to the other Pane:** `input motionevent DOWN` on the Tab, wait 0.9 s, `MOVE` in a few steps, wait 0.3 s, `UP` over the other Pane. `input draganddrop` often fails to pick the Tab up.

## Evidence

- Screenshot of two side-by-side Panes with Tabs visible.
- Screenshot after app restart showing the restored Layout.
- `$EVIDENCE/logcat.txt` containing `layout: 2 Panes,` and `layout restored: 2 Panes,`.

## Cleanup

Remove `/sdcard/RickNotesTest` on the emulator (`serial="$(bash .agents/skills/verify-ricknotes/helpers/emulator-serial.sh)" && adb -s "$serial" shell rm -rf /sdcard/RickNotesTest`) and run `bash .agents/skills/verify-ricknotes/helpers/shutdown.sh`.
