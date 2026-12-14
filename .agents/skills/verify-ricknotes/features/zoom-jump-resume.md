# Zoom, page jump and resume position

Source: tickets `05-zoom-jump-resume.md` and `28-two-finger-swipe-zooms.md`; `projects/ricknotes/docs/how-it-works.md` (`ZoomView`, `PageDetail`, `PageJump`).

## What it does

A Document shows a `N / M` page indicator that opens `Go to page` to jump straight to any page, remembers each Document's last page and zoom when reopened, and supports pinch-to-zoom with sharp partial re-rendering after 250 ms.

## Drive

- **Pinch-to-zoom and two-finger swipe:** needs the tablet: not checkable on the emulator (requires hardware multi-touch gestures).
- **Page jump and resume (emulator):**
  1. Open `sample.pdf` as in `open-a-pdf.md`, then insert a second page (as in `inserted-pages.md`) or push a 2+-page PDF so the indicator reads `1 / 2`.
  2. Tap `1 / 2` (`tap-text.sh "1 / 2"`), dump the UI to confirm `Go to page`, type `2` (`serial="$(bash .agents/skills/verify-ricknotes/helpers/emulator-serial.sh)" && adb -s "$serial" shell input text 2`), and tap `Go`.
  3. Confirm the indicator reads `2 / 2` and capture a screenshot.
  4. Wait 1 s for position save, tap `Back` (`tap-text.sh "Back"`), reopen the Document from the home screen, and confirm it reopens at `2 / 2`. Capture screenshot and logcat.

## Evidence

- Screenshot of the `Go to page` dialog and of page `2 / 2` after reopening.
- `$EVIDENCE/logcat.txt` containing `jumping to page 2 of` and `reopening` at page 2.

## Cleanup

Remove `/sdcard/RickNotesTest` on the emulator (`serial="$(bash .agents/skills/verify-ricknotes/helpers/emulator-serial.sh)" && adb -s "$serial" shell rm -rf /sdcard/RickNotesTest`) and run `bash .agents/skills/verify-ricknotes/helpers/shutdown.sh`.
