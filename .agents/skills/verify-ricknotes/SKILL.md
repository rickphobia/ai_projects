---
name: verify-ricknotes
description: "Check a RickNotes feature end to end on a local or Cloud VM Android emulator, capturing screenshots and logcat evidence. Use when verifying a RickNotes change or checking a named feature from the feature map."
---

# Verify RickNotes

Check one user-facing RickNotes feature at a time on the `ricknotes-tablet` Android emulator — never on the owner's tablet. Follow `verify-done`: only claim a feature passed when the screenshots and logcat captured in this session show it.

All helper paths below are relative to `.agents/skills/verify-ricknotes/` and called with `bash` so file execute bits do not matter.

## Launch

**Never run a local emulator and a RickNotes Gradle build at the same time.** The local emulator uses 4.0–4.8 GB of RAM. Gradle can run while the emulator runs on a [Cloud VM](emulator-vm.md). The helpers use the VM when `~/.config/ai-projects/emulator-vm.env` exists. Leave that file absent for a local boot.

**On the VM, take your turn first:** `bash .agents/skills/verify-ricknotes/helpers/emulator-lock.sh acquire` waits in line for a test tablet, and `who` shows the line. Hold it for one check, then run the same script with `release`, also when the check fails.

Your own `adb` commands, and those in the feature files, go through `emulator-lock.sh run COMMAND`: it points them at the tablet you hold, and with [several tablets](emulator-vm.md#a-second-tablet) plain `adb` finds none.

When every Cloud VM's start check says no, the same `emulator-lock.sh run` command runs a drive script on GitHub Actions. Put the steps in one script; the helpers work inside it. See [When no Cloud machine may start](emulator-vm.md#when-no-cloud-machine-may-start).

1. Build the debug APK first, then stop the Gradle daemon to free RAM:
   ```bash
   bash .agents/skills/verify-ricknotes/helpers/build-debug.sh
   ```
   Exports `ANDROID_HOME` (defaulting to `$HOME/Android/Sdk`), refuses if a local emulator is running, builds `projects/ricknotes/app/build/outputs/apk/debug/app-debug.apk` (application id `com.rickphobia.ricknotes`), and stops the Gradle daemon.
2. Boot the emulator (`ricknotes-tablet`, 2560x1600, API 36):
   ```bash
   bash .agents/skills/verify-ricknotes/helpers/boot-emulator.sh
   ```
   With the config, this starts the VM, runs `bash ~/boot-emu.sh` there, forwards the emulator's two ports through a detached SSH tunnel and waits for the emulator. Run it again to reconnect.

   Locally this starts the AVD headless (`-no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 3072 -cores 4`), waits for `sys.boot_completed=1` (~75 s), waits 30 s for System UI to settle, dismisses any "System UI isn't responding" dialog, and disables animations.
3. Install the debug APK, grant All files access (`MANAGE_EXTERNAL_STORAGE`), clear logcat, and launch RickNotes:
   ```bash
   bash .agents/skills/verify-ricknotes/helpers/install-and-start.sh --fresh
   ```
   `--fresh` uninstalls any existing `com.rickphobia.ricknotes` first (wiping its app data on the emulator so a local debug build can replace a newer or release build), then installs the debug APK. Omit `--fresh` to keep app settings across a restart via `adb -s "$serial" install -r` (which refuses version downgrades and tells you to rerun with `--fresh`).

## Doctor

Run before building or whenever a helper fails:

```bash
bash .agents/skills/verify-ricknotes/helpers/doctor.sh
```

What it checks:
- Android SDK at `${ANDROID_HOME:-$HOME/Android/Sdk}` with `adb`. VM mode checks the config and client tools. Local mode checks `emulator` and the AVD below.
- Local AVD `ricknotes-tablet` exists (`emulator -list-avds`). If missing, create it with:
  ```bash
  avdmanager create avd -n ricknotes-tablet \
    -k "system-images;android-36;google_apis_tablet;x86_64" -d pixel_tablet
  ```
- `java` (17+ for Gradle) and `python3` (for UI XML parsing) on `PATH`
- Whether a local emulator is already running (shut it down before running Gradle)
- Available RAM (warns under 4,500 MB)

## Drive

1. Read `.agents/skills/verify-ricknotes/features/<feature>.md` before touching the emulator.
2. Do every step it has for the emulator, pen steps included. Leave only what it lists under **Only on the tablet** (or a page that says **needs the tablet**), and say in your report that you did.
3. Create one evidence folder under `${TMPDIR:-/tmp}`, for example:
   ```bash
   EVIDENCE="${TMPDIR:-/tmp}/verify-ricknotes-<feature>-$(date +%Y%m%d-%H%M%S)"
   mkdir -p "$EVIDENCE"
   ```
4. Follow the feature file's `## Drive` steps in order.
5. **Dump and read the UI at every unfamiliar screen — never assume what appears next.** Call `dump-ui.sh` before tapping, especially inside Android's system folder picker (`Pick folder` opens `DocumentsUI`, whose buttons and layout vary by state).
6. Use `tap-text.sh "<exact text or content-desc>"` to tap UI elements. It reads a fresh UI dump and fails loudly (listing every label it saw) when zero or more than one node matches.

## Pen and touch

Send these through `emulator-lock.sh run adb -s "$serial" shell …`, with `serial` from `emulator-serial.sh`:

- **Pen stroke:** `input stylus swipe X1 Y1 X2 Y2 300`. A very short swipe can count as a tap.
- **Pen path or cancelled stroke:** `input stylus motionevent DOWN X Y`, then `MOVE` for each corner, then `UP` or `CANCEL`. Put them in one `shell` call.
- **Mouse wheel:** `input mouse scroll X Y --axis VSCROLL,-1`.
- **One finger:** `input swipe` scrolls, but never flings a list.
- **Several touches at once** (pinch, two-finger swipe, two- and three-finger taps, a palm beside the pen): `touches.sh MS [palm:|pen:]X,Y[-TO_X,TO_Y] …`, called like the other helpers.

Keep strokes and drags away from the screen's bottom edge: there Android takes them for the Home gesture.

**`touches.sh` leaves the tablet's shell as root until its next restart,** for the next chat too. A wrong path in an `adb` command can then break Android itself: write only to your test folder, `/sdcard/Download` and the app's own data. If apps stop starting, restart the tablet with `adb reboot` before you release it.

## Evidence

Save every artefact into `$EVIDENCE` (under `${TMPDIR:-/tmp}`):
- Screenshots captured with `bash .agents/skills/verify-ricknotes/helpers/screenshot.sh "$EVIDENCE/<step>.png"` — inspect each PNG to confirm the expected screen actually rendered.
- Filtered `RickNotes` logcat captured with `bash .agents/skills/verify-ricknotes/helpers/logcat.sh "$EVIDENCE/logcat.txt"`.
- Report every item named in the feature file's `## Evidence` section (file paths of screenshots plus the matching `RickNotes` logcat lines).

## Cleanup

Always clean up, even when a Drive step fails:

1. Run the feature file's `## Cleanup` step (for example removing `/sdcard/RickNotesTest` on the emulator, because `/sdcard` persists across `-no-snapshot` boots).
2. Shut down the local emulator to free RAM. In VM mode this only closes the tunnel. The after-merge pass stops the idle VM. Without the timer, stop it yourself as described in [VM setup](emulator-vm.md).
   ```bash
   bash .agents/skills/verify-ricknotes/helpers/shutdown.sh
   ```

## Helpers

Call every helper with `bash .agents/skills/verify-ricknotes/helpers/<name>.sh` from any folder. All helpers resolve the single running emulator via `emulator-serial.sh` and target only it (`adb -s "$serial"` — never `-e`, `-d`, or bare `adb`), print what they did, and exit non-zero on failure.

| Helper | Purpose |
|---|---|
| `doctor.sh` | Check SDK, `adb`, `emulator`, `ricknotes-tablet` AVD, `java`, `python3`, RAM |
| `emulator-serial.sh` | Print the serial (`emulator-<port>`) of the single ready emulator, refusing otherwise |
| `emulator-lock.sh` | Take turns on the VM emulators (`acquire`, `release`, `who`, `waits`) and `run` your own `adb` commands on the one you hold; boot, install, tap, push and shutdown refuse without it |
| `build-debug.sh` | Set `ANDROID_HOME`, refuse if local emulator running, run `./gradlew assembleDebug` and `--stop` |
| `boot-emulator.sh` | Boot locally or on the VM and wait for a ready emulator |
| `install-and-start.sh` | Optionally uninstall first (`--fresh`, wiping app data), install debug APK, grant All files access, start app |
| `push-test-pdf.sh` | Push a PDF (default `fixtures/sample.pdf`) into `/sdcard/RickNotesTest` |
| `dump-ui.sh` | Dump `/sdcard/ui.xml`, print every node with `text` or `content-desc`, optionally save XML |
| `tap-text.sh` | Find the single UI node matching exact `text` or `content-desc` and tap its centre |
| `touches.sh` | Put one to five touches (finger, palm or pen) on the screen at once and move them; switches `adb` to root |
| `screenshot.sh` | Capture a verified PNG screenshot into the given path |
| `logcat.sh` | Save `RickNotes:D` logcat lines (`*:S`) into the given file |
| `shutdown.sh` | Close the VM tunnel or send `adb -s "$serial" emu kill` locally and wait for shutdown |

## Features

| Feature | Where checked | Summary |
|---|---|---|
| [`open-a-pdf.md`](features/open-a-pdf.md) | Emulator (worked example) | Pick Study folder, open `sample.pdf`, first page renders |
| [`home-screen-tree.md`](features/home-screen-tree.md) | Emulator | Study folder tree, Recent row, mark/unmark Course folders |
| [`folder-tree-editing.md`](features/folder-tree-editing.md) | Emulator | New folder, Rename, and Move to… in the home screen tree |
| [`notebooks.md`](features/notebooks.md) | Emulator | Create A4 Notebook with paper background and Add page |
| [`add-pdf.md`](features/add-pdf.md) | Emulator | Add PDF button: file picker, folder dialog, copy opens |
| [`inserted-pages.md`](features/inserted-pages.md) | Emulator | Insert and remove paper pages inside a Document |
| [`zoom-jump-resume.md`](features/zoom-jump-resume.md) | Emulator | Page indicator, Go to page, resume position, pinch-zoom |
| [`split-view-and-tabs.md`](features/split-view-and-tabs.md) | Emulator | Multiple Tabs, Split button, two Panes, tree drawer, restore |
| [`ask-by-circling.md`](features/ask-by-circling.md) | Emulator | Circle page, Question, or AI panel item; Undo and settle |
| [`settings-and-share-log.md`](features/settings-and-share-log.md) | Emulator | Study folder setting, Favourite pens, Finger gestures, Share log |
| [`orphaned-ink.md`](features/orphaned-ink.md) | Emulator | Greyed Orphaned ink row and Link to PDF… |
| [`conflict-copies.md`](features/conflict-copies.md) | Emulator | Conflict copy banner with Keep mine and Keep the other |
| [`pen-writing-and-tools.md`](features/pen-writing-and-tools.md) | Emulator; tablet for feel, pressure, hover | Stylus drawing, pens/highlighter, eraser, undo/redo, Lasso |
| [`palm-rejection-and-gestures.md`](features/palm-rejection-and-gestures.md) | Emulator; tablet for a real hand | Palm lockout, Finger erase, two-/three-finger taps |
| [`ink-saving-and-versions.md`](features/ink-saving-and-versions.md) | Emulator | Auto-save to `.ink.json` (2 s, at most 10 s), safe writes, `.versions` |
| [`pen-test-screen.md`](features/pen-test-screen.md) | Emulator (touches); tablet for hover, button, pressure | Hidden Pen test screen for stylus events and buttons |
| [`pictures-and-pdf-drops.md`](features/pictures-and-pdf-drops.md) | Emulator; tablet for its screenshot preview | Drag images/PDFs in split screen; move/resize/delete Pictures |
| [`share-to-ricknotes.md`](features/share-to-ricknotes.md) | Emulator | Share → RickNotes for PDFs and images from another app |
| [`revision-log-and-review.md`](features/revision-log-and-review.md) | Emulator | Mistakes/Key points, Revision log, Review with Redo, Log PDF |
| [`red-ink-list.md`](features/red-ink-list.md) | Emulator | Red ink badge/list, Not a mistake, Add mistake, zoom to mark |
| [`send-to-with-presets.md`](features/send-to-with-presets.md) | Tablet | Send to Gemini/Claude with Presets and Both Panes |
| [`export-with-ink.md`](features/export-with-ink.md) | Emulator | Export PDF with strokes, Inserted pages, and Pictures |
| [`study-folder-sync.md`](features/study-folder-sync.md) | Tablet | FolderSync two-way mirror of Course folders with Drive |
