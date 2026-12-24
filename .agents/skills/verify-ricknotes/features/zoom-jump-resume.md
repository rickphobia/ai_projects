# Zoom, page jump and resume position

Source: tickets `05-zoom-jump-resume.md` and `28-two-finger-swipe-zooms.md`; `projects/ricknotes/docs/how-it-works.md` (`ZoomView`, `PageDetail`, `PageJump`).

## What it does

A Document shows a `N / M` page indicator that opens `Go to page` to jump straight to any page, remembers each Document's last page and zoom when reopened, and supports pinch-to-zoom with sharp partial re-rendering after 250 ms.

## Drive

- **Pinch and two-finger swipe,** with [`touches.sh`](../SKILL.md#pen-and-touch):
  1. Pinch out: `touches.sh 600 1130,800-880,800 1430,800-1680,800` takes 1x to about 2x. Swap start and end to pinch in.
  2. Two-finger swipe: `touches.sh 600 1000,900-1000,500 1400,900-1400,500` scrolls and leaves the zoom alone.
  3. Zoom starts once the fingers' distance has changed by 8 mm (about 100 px). It stops at 0.5x and 5x.
  4. The zoom reached is in the app's `shared_prefs/reading_positions.xml` as `page;zoom` (page from 0), about 1 s after it settles.
  5. Upright: `settings put system accelerometer_rotation 0`, then `user_rotation 1`. Starting the app with `monkey` turns auto-rotate back on, so set both again after it. `touches.sh` follows the screen as it is turned.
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
