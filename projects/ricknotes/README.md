# RickNotes

An Android tablet app for studying PDFs with a pen: it writes ink beside each PDF instead of into it, and collects red-ink mistakes into a Revision log. Built for one owner and one tablet (Lenovo Xiaoxin Pad Pro 12.7, Android 16). The full picture is in [`docs/spec.md`](docs/spec.md).

## Status

`in progress` — tickets `01`–`52` are `done`. Every merge to `main` publishes a signed APK for Obtainium, and every green pull request publishes a signed Preview app. Earlier full status prose is archived in [`docs/history.md`](docs/history.md).

- **Milestones done:**
  - **Milestone 1** (tickets 01–06): Study folder picker, continuous PDF scroll, pinch-zoom, page jump, resume position, hidden pen test screen, Obtainium release and PR Preview pipeline.
  - **Milestone 2** (tickets 07–14, plus bug fix 28): shareable log, low-latency ink, safe auto-saving to `.ink.json`, Versions, pens and highlighter, eraser, undo/redo, Lasso, palm rejection and finger gestures.
  - **Revision log, Pictures and UI polish** (tickets 15–27, including shared safe saving in 19): icon toolbar and dark theme, floating Lasso menu, home screen tree with Recent Documents, Course folders, per-course Revision logs (Mistakes and Key points), Anki-style Review with Redo, dropped Pictures, dropped PDFs and Share → RickNotes.
  - **Milestone 4 — Split view** (tickets 29–33, including drops and missing Documents in Panes in 33): Tabs, up to two Panes with a draggable divider, dragging Tabs across Panes, tree drawer, and restored Layout.
  - **Milestone 3 — Folder tree editing, Notebooks, inserted pages, Send to and sync** (tickets 34–39, plus 46 and 47): create/rename/move folders and Documents, Orphaned ink linking, Inserted pages, Notebooks, Send to Gemini/Claude with Presets (one Document or Both Panes), Conflict copies and FolderSync setup for the Study folder mirror.
  - **Milestone 5 — Red ink and log PDF** (tickets 40–45): Red ink badge and list, Not a mistake, Add mistake from a Red mark, opening zoomed to the Red mark, duplicate suppression, and Revision log Export PDF.
  - **Milestone 6 — Export with ink** (tickets 48–51, 126): Versions taken only when ink changed, Getting old ink back, the **Export with ink** toolbar button (PDF pages with strokes, Inserted pages and Pictures), and ink-on Presets sending Exports.
  - **Export with ink** (ticket 52) — Choose **Send to → Save a copy…** to save the same PDF as Export with ink under `<document name> (with ink).pdf` in a folder you pick.
  - **Scratch pad** (tickets 53 Part 1, 54, 55, 60 and 61) — Open **Scratch pad** in the Document toolbar. Write with the pen, scroll with one finger and use **+** for a new Question. Tap a number or swipe sideways to switch.
    Loop strokes with the **Lasso**, then drag them, tap **Move** and touch the destination with the pen, or tap **Delete**. Tap **Undo** once per move or deletion. Fold the panel with **×** and tap its edge tab to return. After a restart it comes back as you left it. Questions save beside the Document and stay out of Export with ink and the Red ink list.
  - **One Undo and a drag bar** (ticket 86) — **Undo** and **Redo** in the toolbar act on the side you last used, the page or the Question showing, and never on the other. Drag the bar between the page and the scratch pad to share out the width, or double-tap it for equal halves. The width is remembered for every Document. Turning the tablet keeps both histories (ticket 96).
  - **Send a Question** — Tap **Done**, then choose a Confidence or **Skip**. **Stuck** sends immediately. RickNotes saves the Question before writing its Send marker in `<name>.pdf.scratch/sent/`. In a paired Course folder, FolderSync carries both files to Drive. A line by the buttons says what became of it. A double tap sends once.
  - **Instant Send** (ticket 71) — In **Settings → Instant Send**, type the address of a receiver you run, such as `https://example.test`, and tap **Save**. Each Done or Stuck then also goes straight there with a picture of the page.
    It only takes `https`. Empty means off, which is how it starts. If the receiver doesn't answer in 5 seconds, the line by the buttons says the Send goes by sync: the Send marker is always written first, so nothing is lost.
    What is sent is in [How it works](docs/how-it-works.md#instant-send).
  - **Keyboard and mouse** (ticket 56) — With the Scratch pad open and no text box focused, press **1–4** for Done at **100%, 75%, 50% or 25%** respectively, or **5** for Stuck. Holding a key sends once. Roll the mouse wheel over the Document or Question to scroll it.
  - **Notebook Chapters** (tickets 57 and 107) — The bar above a Notebook’s pages always shows which Chapter you are in. Tap **+ Chapter** at its end to start a new Chapter at the end with the Notebook’s paper. Use **‹** and **›** to switch Chapters and return to your place. **Add page** extends the current Chapter.
    A sideways swipe with one finger switches too (ticket 115), except while the pages are wider than the screen or **Finger erase** is on.
    The page counter starts over in each Chapter, and **Export with ink** includes them all in order.
  - **Chapter links** (ticket 58) — Long-press a Chapter name to rename it. **Undo** restores the old name. Tap the page counter to jump to a page of the Chapter shown. Red ink rows and **Open in Document** in the Revision log switch to the Chapter that holds the page.
  - **Course folders two levels in** (ticket 67) — `y1s1/circuit` is a Course folder without marking it, and home opens on the semester. Marks made by hand and existing Revision logs keep working.
  - **Add PDF** (ticket 68) — Tap **Add PDF** on the home screen, pick a PDF, then its folder. It starts on the course you last read. The copy opens, and a name already there gets `(2)`.
  - **Zoom out and lock** (ticket 70) — Pinch out to half size to see more pages at once. Tap the padlock in the toolbar to keep the zoom as it is: two fingers then only scroll. Tap it again to unlock. The lock is for that Tab only, and goes when you close the Tab or go home.
  - **Scratch pad zoom** (ticket 87) — Pinch a Question to zoom it from half size to 5x. One finger then moves it, sideways too. At the panel's width or smaller, a swipe still turns to the next Question. The padlock works here as well, and **Done** or **Stuck** always sends the whole page.
  - **Ring round the Eraser** (tickets 75, 120) — While the Eraser hovers over a page, a ring shows how far it reaches. Turn it off with **Settings → Ring round the Eraser**.
  - **Erase without the toolbar** (ticket 120) — Press the pen's side button for the Eraser, and again for what you had before. Or hold the tablet's volume-up key: the pen erases until you let go. Both work while a Document shows. Set the button to do nothing in the tablet's own pen settings, or its menu opens too.
  - **Scribble to erase** (ticket 121) — With a pen, scribble quickly back and forth over a word, at least three times each way. The word and the scribble go, on a page and in the scratch pad. One **Undo** brings the word back. Slow shading, a zigzag beside ink and the highlighter stay ink, and a long line alone needs the Eraser. Turn it off with **Settings → Scribble to erase**.
  - **Page sidebar** (ticket 72) — Tap **Page sidebar** in the toolbar to see the pages as thumbnails with their ink, and tap one to go there. A PDF with its own Outline has a second tab with its headings; the arrow unfolds one. Tap the button again, or swipe the sidebar left, to fold it away.
  - **Lasso colour, size and moving across pages** (tickets 73, 124 and 128) — Loop some strokes, then drag them across
    pages (holding near the top or bottom edge scrolls) or tap **Move** to scroll, jump or switch Chapters and tap
    where they go with the pen. Pictures inside the loop move along with them. Tap a colour in the menu to recolour
    the strokes, or drag the box's bottom-right corner to resize them, on a page or on a Question. Each is one **Undo**.
    Ink made red this way isn't offered in the Red ink list. There is a grey pen too. Tap a finger outside the
    selection to let go.
  - **Copy and paste pictures** (ticket 74) — Loop part of a page with the Lasso and tap **Copy as picture**, then **Paste** it on another page or in another app. To paste, use the page menu or hold a finger on the page. **Copy to new page** puts the area at the top of a new blank page after this one. Pictures copied in other apps paste too.
  - **Copy and cut ink** (ticket 89) — Loop ink with the Lasso, on a page or in the scratch pad, and tap **Copy** or **Cut**. Then hold a finger where you want it, on either side or in another Document, and tap **Paste**. It stays ink you can write on, move and erase.
    Cut ink stays where it was, faint, until you paste it. One **Undo** puts it all back. A picture the loop goes round comes along (ticket 117), except into the scratch pad, which can't hold pictures.
  - **Tap to undo in the scratch pad** (ticket 106) — With their switches on in Settings, a two-finger tap on a Question undoes and a three-finger tap redoes, as on a page.
  - **The screen holds still while you write** (ticket 118) — It doesn't turn if the tablet tips while the pen writes or hovers near. It turns 2 seconds after you take the pen away.
  - **Replies from the study chat** (ticket 76) — The answer to a Question shows below it in the scratch pad, newest last, soon after the sync brings it. Tap **Claude’s replies** to fold it away. An answer whose Question is gone is under **Loose replies**.
  - **Questions from the study chat** (ticket 81) — A question your study chat asks shows at the top of a new page in the scratch pad. Write under it and tap **Done** or **Stuck**: the question goes along with your answer. It opens by itself when your page is blank or sent. Otherwise tap **New question**.
    With a receiver’s address set, questions and answers come within seconds. Without one they come with the sync.
  - **AI panel** (ticket 90) — Tap **AI** in the Document toolbar to read your study chat's lessons (with their topic beside the heading when sent, ticket 127) and answers on the left while you write on the right.
    **Learning** shows your page and **Doing questions** the scratch pad. Tap an answer to see its Question. Some lessons have a machine you can move with your finger (ticket 119): drag on it to move it, and beside it to scroll. It works offline.
    Lesson headings link straight to their question pages, and a question page's **Notes** button jumps to the notes page written during that lesson (ticket 132).
    A new lesson or question turns the right side by itself, unless you have written since your last **Done**, **Stuck** or **Next**: then a dot shows on the switch. Tap **AI** again for the screen as it was.
  - **Next** (ticket 88) — Tap **Next** under your writing to tell your study chat to go on. If your answer isn't sent yet it asks first: **Send it** or **Skip it**. A double tap counts once.
  - **Ask** (tickets 91 and 125) — Tap **Ask**, under a Question or, with **AI** on, under your page, then circle
    what you don't get with the pen on the page, on a Question or on a Lesson, Reply or **You asked** in the AI panel.
    Lift to send, or tap **Undo** within 3 seconds. It shows in the AI panel as **You asked** (just the circled part on
    a white strip), and the answer comes below it. Circling in the AI panel needs a receiver that reports `circle`. It
    is never marked, and **Next** still asks about an answer you haven't sent.
  - **The waiting line** (ticket 103) — After **Done**, **Stuck**, **Next**, **Ask** or **Start** a line by the buttons says what became of it, until the answer comes: sent, your study chat is working on it, no study chat is open, or your computer can't be reached. Tap **×** to take it away.
    It needs a receiver that tells how a Send stands to know that a chat is working. Without one it says only what the app knows itself.
  - **Start** (tickets 92, 105 and 123) — Tap **Start** on the home screen or in the Document toolbar, then **Carry on**, something suggested, something from your queue, your own words, or a folder or PDF you want to be taught.
    **Add to queue** keeps it for later instead; it is also in the long-press menu of a folder or PDF on the home screen.
    Inside a Notebook, Start stays in it. From home or a lecture PDF it picks the course's last Notebook, or makes a new "Study notes".
    The window names the Notebook under **Carry on**, with **Change** to pick another Notebook of that course for this Start.
    That Notebook opens with **AI** on, and your study chat begins there. A wish of another course goes in that course's last Notebook and the note names it.
    It needs the receiver's address from **Instant Send**. If your computer can't be reached, a note says so and nothing is sent later. With an older receiver there is only the folder and PDF list.
  - **Stop and Rest** (ticket 110) — With **AI** on, both are at the bottom left. **Stop** sends the writing of the open Question as unfinished, then tells your study chat to mark it and wrap up. For 5 seconds **Undo** takes it back.
    **Rest** begins a break of 5, 15 or 25 minutes. The tablet rings at its end, for a minute at most, also with RickNotes closed and the screen off, and waits until you tap **I'm back**.
    At the first Rest it asks for leave to send notifications. Without it the break only rings while RickNotes is on the screen. Both need a receiver that knows them: otherwise **Stop** says so and sends nothing, and a break counts and rings without your study chat hearing of it.
- **What is next:**
  - **Milestone 7 — Simple UI** (`docs/spec.md`): waiting to be grilled before it is ticketed.
  - **Milestone 8 — Snips** (`docs/spec.md`): follows milestone 7.
- **Known open checks:**
  - **Ticket 24** (`docs/tickets/24-drop-a-screenshot.md`): unchecked item — record in [`docs/how-it-works.md`](docs/how-it-works.md) whether dragging the ZUXOS corner screenshot preview onto a page works on the tablet (see "Dragging the screenshot preview on ZUXOS" there).
  - **Ticket 45** (`docs/tickets/45-export-a-revision-log-as-pdf.md`): unchecked on-tablet check — export a course Revision log with Mistakes and Key points, open the PDF in another reader, and share it.

## Permissions

| Permission | Why |
|---|---|
| All files access | to read your PDFs and write the ink beside them (decision [0002](docs/decisions/0002-all-files-access.md)) |
| Internet | Instant Send, and what your study chat sends back |
| Notifications | the ring at the end of a **Rest** with the app closed. Asked for at the first one |
| Exact alarms (`USE_EXACT_ALARM`) | so a break ends to the second, also while the tablet sleeps. Android gives it without asking |
| Start after a restart (`RECEIVE_BOOT_COMPLETED`) | a restart wipes alarms, so a running break's is set again |
| Vibrate | the ring, on a device that can |

## Requirements

- Linux x86-64 (the home server runs Ubuntu 24.04), with `curl`, `unzip` and `sha1sum`
- Java 17 or newer on the `PATH` to start Gradle and the SDK installer (`sudo apt install openjdk-21-jre-headless`). The JDK that compiles the code is pinned by the build and downloaded on first run, so the installed Java's version doesn't matter beyond that.
- About 2 GB of disk for the Android SDK, Gradle and the JDK
- No Android Studio and no accounts

## Setup

```bash
cd projects/ricknotes
scripts/setup-android-sdk.sh   # installs the pinned Android SDK into ~/Android/Sdk, writes local.properties
```

Set `ANDROID_HOME` first to put the SDK somewhere else. The script is safe to run again. Since command-line tools 23.0 the SDK installer is the `android` CLI (it replaced `sdkmanager`); on first use it unpacks itself into `~/.android/cli`. The script runs it with `--no-metrics`.

A debug build needs nothing from `.env.example`. A release build and a Preview build each need their own signing variables (see [Signing key](#signing-key)).

## Build

```bash
./gradlew assembleDebug        # APK in app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease      # signed RickNotes:         app/build/outputs/apk/release/app-release.apk
./gradlew assemblePreview      # signed RickNotes Preview: app/build/outputs/apk/preview/app-preview.apk
```

The first build downloads Gradle, the JDK and the libraries, and takes a few minutes.

There are two apps from one codebase, and they install side by side, each with its own settings (so its own Study folder):

| Build type | App | Package | Built by CI from |
|------------|-----|---------|------------------|
| `release` | RickNotes | `com.rickphobia.ricknotes` | `main` |
| `preview` | RickNotes Preview | `com.rickphobia.ricknotes.preview` | pull requests |
| `debug` | RickNotes | `com.rickphobia.ricknotes` | (CI only checks it builds) |

`versionCode` and `versionName` are `RICKNOTES_BUILD_NUMBER` (CI's run number plus 1000; 1 when unset), so the home screen shows the same number as the release, and the Preview app's version ends in `-preview`.

## Test

```bash
./gradlew lintAll              # ktlint, detekt, Android lint, and the "core has no Android" check
./gradlew test                 # every JVM unit test
./gradlew ktlintFormat         # fix formatting that ktlint reports
```

```bash
scripts/tests/pr-try-link.test.sh   # the script CI uses to put the Preview link in a PR body
scripts/tests/retry-on-download-error.test.sh   # CI's retries of the build on a download error
```

To check a user-facing feature end to end on the local Android emulator, use the [`verify-ricknotes`](../../.agents/skills/verify-ricknotes/SKILL.md) skill.

CI (the `ricknotes` jobs in `.github/workflows/ci.yml`) runs shellcheck, the script tests and `./gradlew lintAll test
assembleDebug assembleDebugAndroidTest` on every pull request and `main` push that changes this folder. The last task only
compiles the device tests.

**The device tests run every night** at about 02:17 Malaysian time, on an emulated Pixel Tablet with a pretend pen
([`ricknotes-device-tests`](https://github.com/rickphobia/ai_projects/actions/workflows/ricknotes-device-tests.yml)).
Each run's page lists every test with its result. A red night blocks no merge. To run them on a branch, start that
workflow by hand on it, or run one class on a connected emulator with `adb shell am instrument`.

Lint reports are in `<module>/build/reports/`; CI uploads them when a run fails. When the checks pass, it also publishes (decision [0004](docs/decisions/0004-apks-from-github-releases.md)):

- **On `main`:** a signed RickNotes APK as the prerelease `ricknotes-v<N>`, which waits there until the owner
  [puts it on the tablet](#put-a-version-on-the-tablet). `N` is the run number plus 1000, so it keeps rising past the
  old `ricknotes` workflow's numbers.
- **On a pull request:** a signed Preview APK as the prerelease `ricknotes-pr-<PR>`, replaced on every green run, and a "▶ Try this version" link to the APK on the PR body's second line (`scripts/set-pr-try-link.sh`, which leaves the body alone if anything fails). Closing or merging the PR deletes the prerelease and its tag. PRs from forks and Dependabot get no secrets, so they get no Preview.

## Install on the tablet

### RickNotes, through Obtainium

[Obtainium](https://github.com/ImranR98/Obtainium) installs RickNotes from GitHub Releases and updates it. Checked against Obtainium 1.6.17 (its GitHub source in `lib/app_sources/github.dart`). The repo holds other projects too, so RickNotes must be told to follow only `ricknotes-v*` releases:

1. Install Obtainium from its GitHub releases page. Allow it to install apps when Android asks ("Install unknown apps").
2. In Obtainium, **Add app**, App source URL `https://github.com/rickphobia/ai_projects`.
3. In the GitHub options, set **Filter release titles by regular expression** to `^ricknotes-v[0-9]+$`. Leave **Include prereleases** off and **Fallback to older releases** on (both are the defaults): the newest release in the repo may be a Preview or another project's, and the fallback makes Obtainium look further back for a matching one.
4. **Add**, then **Install**. Obtainium checks for updates in the background and notifies you.

Obtainium reads the version from the tag `ricknotes-v<N>` and the installed app's version is `N`, so its standard version detection matches them.

### Put a version on the tablet

A merge alone changes nothing on the tablet: its version waits as a prerelease, which Obtainium passes over.

1. Open [RickNotes on my tablet](https://github.com/rickphobia/ai_projects/actions/workflows/ricknotes-tablet.yml)
   in a phone or laptop browser, signed in to GitHub, and tap **Run workflow**.
2. Leave the version empty for the newest, or type a number from the
   [releases](https://github.com/rickphobia/ai_projects/releases), such as `1423`. Tap the green **Run workflow**.
3. In about a minute the run's page says what happened. Then tap **Update** in Obtainium on the tablet.

**To go back,** type the older version's number. Android refuses a lower number, so CI builds that version again
under a new, higher one, which takes about 10 minutes. The settings stay, and so do the notes.
If that version can't open notes a newer one may have saved, nothing happens and the run's page says so. Tick
**Go back even if…** to do it anyway: those notes stay closed until the next update.

#### A new file format

A version learns to read a new format before a later one writes it, so going back opens every page. It covers the Ink
file (`InkFileCodec.kt`) and the Revision log (`RevisionLogCodec.kt`). A change an older app can't read is a new
format, and so is a new name in the file, such as a new tool or page background.

1. **Read it:** one release raises only `READS_UP_TO`. It still writes the old format. It must also keep what it reads:
   saving a file that came in the new format writes that format back, or the file opens read-only.
2. **Put that release on the tablet.** A prerelease doesn't count: the tablet never had it.
3. **Write it:** a later release raises `FORMAT_VERSION`, the format the app writes.

CI fails a change that raises `FORMAT_VERSION` too early (`.github/scripts/ricknotes-format-check.sh` at the repo
root): it compares that number with what the version last offered to the tablet opens. The button checks it again, in
case the tablet went back since the merge, and names the version to put there first. Both compare only the numbers:
that the release in step 1 really opens and keeps the new format needs tests of its own. An optional field that an
older app can ignore needs none of this.

### RickNotes Preview, from a pull request

Open the "▶ Try this version" link in the PR on the tablet; it downloads the APK. Open it and allow the browser to install apps. It installs as "RickNotes Preview" beside RickNotes; point it at a copy of the Study folder. A newer Preview installs over an older one; a build with a lower number (an older PR's rerun) won't, so uninstall the Preview first.
A Preview from before 24 Dec 2026 has the old key, so remove that one once too; RickNotes itself isn't touched.

### A local build, by hand

- **Over USB or adb:** turn on Developer options and USB debugging on the tablet, then `~/Android/Sdk/platform-tools/adb install -r app/build/outputs/apk/debug/app-debug.apk`.
- **Without adb:** copy `app-debug.apk` to the tablet (Drive, USB) and open it in Files; allow "Install unknown apps" for Files when asked.

A debug build is signed with this machine's debug key, so it won't install over the RickNotes from Obtainium (or over a debug build from another machine); uninstall first, which wipes the app's settings.

## Signing key

Android installs an update only if it is signed with the same key as the installed app, so each app keeps one key of its own:

| App | Key | Who gets it |
|-----|-----|-------------|
| RickNotes | the release key | only the `ricknotes-sign` job, on `main`, for a commit that is in `main` (`scripts/tests/ci-workflow.test.sh` at the repo root checks this) |
| RickNotes Preview | a throwaway key, which signs nothing else | pull request builds, which run the code the pull request holds |

The release secrets belong in the GitHub environment `ricknotes-release`, which only `main` may use: a branch that
edits the workflow file to name them gets nothing. Pull requests from forks get no secrets at all.

### The release key

Losing it means uninstalling RickNotes (losing its settings) to install a build signed with a new one.

Generate it once, on the home server, outside the repo (`keytool` comes with the JDK; `sudo apt install openjdk-21-jdk-headless` if it's missing):

```bash
mkdir -p ~/keys && chmod 700 ~/keys
keytool -genkeypair -keystore ~/keys/ricknotes-release.jks -storetype PKCS12 \
  -alias ricknotes -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=RickNotes"
```

It asks for a password; with PKCS12 the key password is the same as the store password.

**Back it up:** copy `ricknotes-release.jks` and its password to somewhere off the home server (a password manager holds both). Without the backup, a dead disk means a new key.

**Add the GitHub secrets** (repo Settings → Environments → `ricknotes-release` → Add environment secret). None of them
may also stand under the repository's own secrets, which every branch can read:

| Secret | Value |
|--------|-------|
| `RICKNOTES_KEYSTORE_BASE64` | output of `base64 -w0 ~/keys/ricknotes-release.jks` |
| `RICKNOTES_KEYSTORE_PASSWORD` | the password |
| `RICKNOTES_KEY_ALIAS` | `ricknotes` |
| `RICKNOTES_KEY_PASSWORD` | the password again |

**Build a signed APK locally:** export the four `RICKNOTES_KEY*` variables from `.env.example` (with `RICKNOTES_KEYSTORE_FILE` pointing at the `.jks`), then `./gradlew assembleRelease`. Without them it fails with `Release signing is not configured: set <names>`.

### The preview key

Only GitHub holds it, as the secrets `RICKNOTES_PREVIEW_KEYSTORE_BASE64`, `RICKNOTES_PREVIEW_KEYSTORE_PASSWORD`, `RICKNOTES_PREVIEW_KEY_ALIAS` and `RICKNOTES_PREVIEW_KEY_PASSWORD`.
There is no backup, on purpose: if it is lost or leaks, make a new one the same way and set the four secrets again (`gh secret set NAME < FILE`). The old Preview app must then be uninstalled once; RickNotes isn't touched.

To build a signed Preview locally, use any key: export the four `RICKNOTES_PREVIEW_KEY*` variables from `.env.example`, then `./gradlew assemblePreview`. It never falls back to the release key.

## Reference

- [`docs/how-it-works.md`](docs/how-it-works.md) — architecture, FolderSync setup, Conflict copies, Pictures, Panes/Tabs, Send to, Red ink, Log PDF, Export with ink, folder layout and pen buttons
- [`docs/configuration.md`](docs/configuration.md) — app settings, build environment variables, pinned versions and dependency locks
- [`docs/debugging.md`](docs/debugging.md) — [Getting old ink back](docs/debugging.md#getting-old-ink-back) and troubleshooting
- [`docs/history.md`](docs/history.md) — earlier README prose and doc changes

## Decisions

See [`docs/decisions/`](docs/decisions/) for why things are the way they are, starting with [0001 (native Kotlin and Compose)](docs/decisions/0001-native-kotlin-compose.md). How an Export is drawn: [0008 (PdfBox-Android onto the PDF's own pages)](docs/decisions/0008-export-with-pdfbox-android.md). The Study folder's layout and sync pairs: [0009 (the Study folder mirrors chosen course folders of Drive `usm/`)](docs/decisions/0009-study-folder-mirrors-usm.md).
