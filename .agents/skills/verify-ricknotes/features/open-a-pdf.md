# Open a PDF

Source: tickets `03-pick-study-folder.md` and `04-read-a-document.md`; `projects/ricknotes/docs/how-it-works.md` (How it works, `PdfPages`).

## What it does

On first launch (with All files access granted), RickNotes asks you to pick a Study folder, lists the PDFs inside it on the home screen, and tapping a PDF opens it as a Document with its first page rendered read-only.

## Drive

1. Follow `SKILL.md` **Launch**: build `app-debug.apk`, stop Gradle, boot `ricknotes-tablet`.
2. Push the bundled test PDF into `/sdcard/RickNotesTest/sample.pdf`:
   ```bash
   bash .agents/skills/verify-ricknotes/helpers/push-test-pdf.sh
   ```
3. Install and start RickNotes with clean app data:
   ```bash
   bash .agents/skills/verify-ricknotes/helpers/install-and-start.sh --fresh
   ```
4. Dump the UI and confirm the first screen shows `Pick your Study folder` and `Pick folder`:
   ```bash
   bash .agents/skills/verify-ricknotes/helpers/dump-ui.sh "$EVIDENCE/01-pick-folder.xml"
   bash .agents/skills/verify-ricknotes/helpers/screenshot.sh "$EVIDENCE/01-pick-folder.png"
   ```
5. Tap `Pick folder`:
   ```bash
   bash .agents/skills/verify-ricknotes/helpers/tap-text.sh "Pick folder"
   ```
6. **Do not assume what Android's system folder picker shows next.** After every tap inside the system picker, run `dump-ui.sh` and read the labels on screen before choosing the next tap:
   - Navigate to internal storage if needed (for example open the navigation drawer or root listing if `RickNotesTest` is not visible yet), tap `RickNotesTest`, tap `USE THIS FOLDER` (exact case from the UI dump), then confirm `ALLOW` if Android prompts for folder access.
7. Dump the UI on the home screen, confirm `sample.pdf` is listed, and capture a screenshot:
   ```bash
   bash .agents/skills/verify-ricknotes/helpers/dump-ui.sh "$EVIDENCE/02-home.xml"
   bash .agents/skills/verify-ricknotes/helpers/screenshot.sh "$EVIDENCE/02-home.png"
   ```
8. Tap `sample.pdf` to open it, wait briefly for rendering, then dump the UI and capture the open Document:
   ```bash
   bash .agents/skills/verify-ricknotes/helpers/tap-text.sh "sample.pdf"
   sleep 2
   bash .agents/skills/verify-ricknotes/helpers/dump-ui.sh "$EVIDENCE/03-document.xml"
   bash .agents/skills/verify-ricknotes/helpers/screenshot.sh "$EVIDENCE/03-document.png"
   ```
9. Confirm the UI dump includes `1 / 1` (page indicator) and `03-document.png` shows the white page with `RickNotes Verify Sample PDF`.
10. Capture logcat:
    ```bash
    bash .agents/skills/verify-ricknotes/helpers/logcat.sh "$EVIDENCE/logcat.txt"
    ```

## Evidence

- `$EVIDENCE/01-pick-folder.png` showing `Pick your Study folder` and `Pick folder`.
- `$EVIDENCE/02-home.png` showing the home screen tree with `sample.pdf`.
- `$EVIDENCE/03-document.png` showing the rendered first page (`RickNotes Verify Sample PDF`) and page indicator `1 / 1`.
- `$EVIDENCE/logcat.txt` containing `RickNotes` lines for `started`, `all files access granted: true`, `study folder chosen`, `opened sample.pdf: 1 pages`, and `rendered sample.pdf page 1`.

## Cleanup

Remove the test folder from the emulator and shut down:

```bash
serial="$(bash .agents/skills/verify-ricknotes/helpers/emulator-serial.sh)" && \
  "${ANDROID_HOME:-$HOME/Android/Sdk}/platform-tools/adb" -s "$serial" shell rm -rf /sdcard/RickNotesTest
bash .agents/skills/verify-ricknotes/helpers/shutdown.sh
```
