# RickNotes

An Android tablet app for studying PDFs with a pen: it writes ink beside each PDF instead of into it, and collects red-ink mistakes into an error log. Built for one owner and one tablet (Lenovo Xiaoxin Pad Pro 12.7, Android 16). The full picture is in [`docs/spec.md`](docs/spec.md).

## Status

`in progress`: tickets 01-06 (milestone 1, waiting on its check on the tablet), 07 (shareable log), 08 (first ink), 09 (saving ink), 10 (Versions), 11 (pens and highlighter), 12 (eraser, undo and redo), 13 (Lasso), 14 (palm safety and finger gestures; with these, milestone 2 waits on its check on the tablet), 15 (polished Document screen), 16 (floating Lasso menu), 17 (home screen tree), 18 (Course folders), 20 (Add mistake and Add key point), 21 (Revision log screen), 22 (Review), 23 (Redo), 24 (drop a screenshot), 25 (move, resize and delete a Picture), 26 (drop a PDF in) 27 (Share → RickNotes), 29 (Tabs in one Pane), 30 (split into two Panes), 31 (divider and moving Tabs), 32 (tree drawer), 34 (rename, move and new folder), 35 (Orphaned ink), 36 (Inserted pages), 37 (Notebooks), 38 (Send to with Presets) 39 (Conflict copies and the FolderSync setup), 40 (Red ink list), 41 (Not a mistake), 42 (Add mistake from a Red mark), 43 (open zoomed to the Red mark), 44 (no duplicates from the Lasso or deletes), 45 (export a Revision log as PDF), 46 (Send both Panes), 47 (sync setup for the `usm` mirror), 48 (Versions only when the ink changed), 49 (Export with ink), 50 (Inserted pages and Pictures in the Export) and 51 (Presets send with ink). On first launch the app asks for "All files access", then for the Study folder. The home screen shows a "Review · N due" button, then Recent Documents (the last 8 opened), above a tree of the Study folder that opens on the most recently used semester; folders collapse and expand, folders three levels in (`Y1/Sem1/EE2001`) show as Course folders, long-pressing a folder marks or unmarks it as one, and Ink files, `.assets`, `.versions`, `_revision_log`, `_ricknotes` and temporary files are hidden. On the home screen, long-pressing a folder also offers New folder, New Notebook, Rename and Move to… (a folder picker), and long-pressing a Document offers Rename and Move to…; a New folder button makes one at the top. A renamed or moved Document takes its Ink file, `.assets` and Versions with it (they move first, and are moved back if a step fails), a name that is taken refuses the whole change with a message, and nothing is ever overwritten; its Tabs, Recent Documents, reading position, any Course folder marks and its Revision log Entries follow the new name (decision 0007). New Notebook asks for a blank, lined, grid or dotted background and makes a one-page A4 PDF with it printed in, named `Notes <date>.pdf` (`(2)`, `(3)` … when taken), in the long-pressed folder or in its `pnotes` folder when it is a Course folder that has one; a name box offers a new name, and Open (or Keep this name) opens it. On a Notebook's last page, Add page beside the page menu adds an Inserted page with the same background. There is no Delete. An Ink file whose PDF is missing (say, the PDF was renamed with a file manager) shows greyed in the tree as Orphaned ink, and tapping or long-pressing it offers "Link to PDF…": a list of the PDFs in the same folder with no ink yet, and picking one renames the Ink file, `.assets` and Versions to match it (a name that is taken refuses with nothing moved). Settings has "Change folder" and "Share log", and long-pressing its title opens a hidden pen test screen. Tapping a PDF opens it as a Document that scrolls continuously from page to page, in a Tab of the Document screen (or selects its Tab if it is already open); the tab bar scrolls when full, tapping a Tab switches to it with its page, zoom and undo history kept, and its ✕ or Ctrl+W closes it. The split button in the toolbar, or Ctrl+\\, opens the current Document in a second Pane at the same page (or, with two Panes open, in the other one): side by side in landscape, stacked in portrait. The Pane last touched is the Focused Pane, marked with a thin outline, and a Document opened from home goes there; closing a Pane's last Tab closes the Pane. The divider between the Panes drags to resize them (each keeps at least a quarter of the screen) and a double-tap makes them equal; a Tab long-pressed and dragged onto the other Pane moves there with its page, zoom and undo history (moving a Pane's last Tab closes that Pane).amp; The tree button in the toolbar opens a drawer over the Document screen with the same tree as home, on the same semester: tapping a Document opens it in the Focused Pane, and long-pressing and dragging it onto a Pane opens it there; either closes the drawer. Each Pane scrolls, zooms and takes ink on its own, and the same Document in both shares its ink live and one undo history until its last Tab closes. Back goes home and keeps the Panes and Tabs, and they come back at their pages, with the Focused Pane and the divider, after a restart. A damaged or password-protected PDF shows a message instead. The pen writes with the pen or highlighter picked in the toolbar, erases whole strokes with the eraser, or with the Lasso draws a loop round strokes to select them (or taps a Picture to select it, and drags its corner to resize it), then drags them elsewhere on the page or deletes them from a small menu that floats beside the selection. The same menu has Add mistake and Add key point, which work even on a loop round no strokes: one tap adds an Entry to the Revision log of the Document's Course folder (`<course>/_revision_log/revision_log.json`, saved and Versioned like an Ink file) with two PNG Snips of the area, without and with ink, and an "Added to EE2001 · Edit" note sets a Mistake's category and a "why" line; a Document in no Course folder says how to mark one, and a damaged log is never written; Undo and Redo step through the changes made since the Document was opened. An open Course folder in the tree starts with a Revision log row: its Entries newest first, filterable by Mistakes and Key points; an Entry shows its Snips without and with ink, its category and "why" (editable), "Open in Document" (which opens at its page, or says "Document not found") and Delete after a confirmation; a Conflict copy of `revision_log.json` shows a warning and is never merged; a save that finds the log or an Ink file changed on disk since the app read it (say, brought down by the sync app) keeps that file as a Conflict copy instead of writing over it. Export PDF on that screen writes the Entries the filter shows, newest first, to `<course> revision log.pdf` in the Course folder, replacing the last export (it shows in the tree like any other Document), then opens the Share sheet: on A4 pages, each Entry shows its kind, Document, page and date, its category and "why", over its Snip with ink (cropped to the box for one from a Red mark), and no Entry is split across two pages. An empty list says there is nothing to export, and a write that fails says so and leaves the last export whole. Review shows every Entry due today from every Revision log in the Study folder (any `_revision_log`, so unmarking a folder hides nothing), one course at a time, with a course picker to review only one: a card's front is its Snip without ink, with a blank area under a Mistake's front where the pen writes an optional Redo; Show answer adds the Snip with ink and the why line beside it, and Again or Good schedules it and keeps the Redo with its Entry (as strokes in the log), where the Entry screen lists every earlier Redo with its date. A new Entry is first due 3 days after it was added, Good multiplies the gap by 2.3 (3 → 7 → 16 → 37 days), and Again brings it back tomorrow and starts over; each rating is kept in the log at once, so leaving halfway loses nothing, and there is no daily limit. One finger scrolls (and flings), two fingers pinch-zoom (1x to 5x) and pan; a finger never draws. A resting palm does nothing: fingers are ignored while the pen hovers or touches and for half a second after, and so is any contact wider than a fingertip. Settings has switches, all off at first, for Finger erase (one finger erases whole strokes instead of scrolling), two-finger tap to undo and three-finger tap to redo. Strokes stay on their spot of the page at any zoom and are saved to an Ink file beside the PDF 2 seconds after the last stroke and whenever the app goes to the background, so they are there after a force-close; a Version of the Ink file is kept on every open where the ink changed since the last Version, and every 15 minutes of writing (newest 10; see "Getting old ink back"). A failed save shows "Not saved" until a retry works; an unreadable Ink file opens the Document read-only and is never overwritten; a PDF whose page count changed shows a warning; a Document whose Ink file has a Conflict copy from the sync app asks Keep mine or Keep the other before the pen writes, and the side not kept becomes a Version. Share → RickNotes from another app takes PNG, JPEG and WebP images and PDFs: a PDF opens a folder picker at the last Document's folder and is copied there and opened; an image opens the last Document at its page with the Picture in the middle of the screen, selected so the pen can move it, and a "Different Document…" choice; with no Document opened yet it asks for one first. Pages turn sharp again a moment after the view stops moving. The Document toolbar is icons (long-press one for its name) and the app follows the tablet's dark mode, with PDF pages staying white. The page indicator ("12 / 100") jumps to a page when tapped, and each Document reopens at the page and zoom it was left at. The ⋮ button beside it is the page menu for the page on screen: Insert page after, with a blank, lined, grid or dotted background, adds an A4 Inserted page and scrolls to it, and Remove page (only on an Inserted page) removes it, asking first if it has ink; both are undo steps, and page numbers count Inserted pages. The Send to button in the toolbar lists the Presets under the Gemini app and the Claude app: choosing one puts its prompt on the clipboard and shares the PDF to that app, which opens in split screen beside RickNotes where the tablet allows it and full screen otherwise (or through the full share menu when it is not installed); each Preset row says "with ink" or "no ink": an ink-off Preset sends the bare PDF, and an ink-on one sends an Export of the Document with its ink (made as Export with ink makes it, behind the same progress bar with Cancel), putting the prompt on the clipboard only once the Export is ready; a Document with no ink goes as it is. A cancel or failure shares nothing and leaves the clipboard alone; a Document whose Ink file can't be read goes bare with a note that the ink was left out, and one with a Conflict copy waiting asks for Keep mine or Keep the other first. When the two Panes show two different PDFs, the menu starts with This Document or Both Panes (naming both, This Document picked each time it opens): Both Panes sends the two PDFs in one share, the one Send to was opened from first, with any Preset; with an ink-on Preset each goes with its own ink. A new Presets file also has "Overview with tutorial" for the lecture and its tutorial. Export with ink, the menu's last row, makes a new PDF of the whole Document named like it (`Week 3 tutorial.pdf`): the PDF's own pages kept as they are, sharp with selectable text, with the pen, red ink and see-through highlighter strokes drawn on them as on screen, Inserted pages in their place as A4 pages with their blank, lined, grid or dotted background, and Pictures where they sit on the page, under the strokes. A progress bar ("Page 12 of 100") with Cancel shows while it is made, then the Share sheet opens; no copy is kept in the Study folder, and the PDF itself never changes. A Document with no ink shares the PDF as it is; one whose Ink file can't be read says "Ink can't be read, so it can't be exported" and points to Getting old ink back, one with a Conflict copy waiting asks for Keep mine or Keep the other first, one whose Picture image is missing from `.assets` says so, and a cancelled or failed Export says so; none of these shares anything. A "Red ink · N" badge in the Document toolbar counts the Red marks (red pen strokes grouped by when and where they were written, each offered once a minute old); tapping it lists them in page order with a small picture and the page number, and a row jumps to its page with a box around it. Add mistake on a row adds it to the Revision log as a Mistake whose Snips are the whole page, the one with ink with a box around the Red mark, and shows the "Added to EE2001 · Edit" note; a Red mark added never comes back, nor does red ink inside a Lasso loop added with Add mistake, or that of an Entry later deleted (its stroke IDs stay in the log). In Review and on its Entry screen such a Mistake opens zoomed to the Red mark with a margin, and pinching zooms out to the whole page and back in. Not a mistake on a row hides that Red mark for good (its stroke IDs are kept in the Ink file). Outside a Course folder the badge says how to mark one, and it is hidden while the Document or its Revision log is read-only. Every merge to `main` publishes a signed APK for Obtainium, and every green pull request a signed Preview app. Next: milestone 7, Simple UI, once it is grilled.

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

A debug build needs nothing from `.env.example`. A release or Preview build needs the signing variables (see [Signing key](#signing-key)).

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
scripts/tests/retry-on-download-error.test.sh   # CI's one retry of the build on a download error
```

CI (the `ricknotes` jobs in `.github/workflows/ci.yml`) runs shellcheck, the script tests and `./gradlew lintAll test assembleDebug` on every pull request and `main` push that changes this folder. Lint reports are in `<module>/build/reports/`; CI uploads them when a run fails. When the checks pass, it also publishes (decision [0004](docs/decisions/0004-apks-from-github-releases.md)):

- **On `main`:** a signed RickNotes APK as the GitHub Release `ricknotes-v<N>` (`N` is the run number plus 1000, so it keeps rising past the old `ricknotes` workflow's numbers), marked latest.
- **On a pull request:** a signed Preview APK as the prerelease `ricknotes-pr-<PR>`, replaced on every green run, and a "▶ Try this version" link to the APK on the PR body's second line (`scripts/set-pr-try-link.sh`, which leaves the body alone if anything fails). Closing or merging the PR deletes the prerelease and its tag. PRs from forks get no secrets, so they get no Preview.

## Install on the tablet

### RickNotes, through Obtainium

[Obtainium](https://github.com/ImranR98/Obtainium) installs RickNotes from GitHub Releases and updates it. Checked against Obtainium 1.6.17 (its GitHub source in `lib/app_sources/github.dart`). The repo holds other projects too, so RickNotes must be told to follow only `ricknotes-v*` releases:

1. Install Obtainium from its GitHub releases page. Allow it to install apps when Android asks ("Install unknown apps").
2. In Obtainium, **Add app**, App source URL `https://github.com/rickphobia/ai_projects`.
3. In the GitHub options, set **Filter release titles by regular expression** to `^ricknotes-v[0-9]+$`. Leave **Include prereleases** off and **Fallback to older releases** on (both are the defaults): the newest release in the repo may be a Preview or another project's, and the fallback makes Obtainium look further back for a matching one.
4. **Add**, then **Install**. Obtainium checks for updates in the background and notifies you.

Obtainium reads the version from the tag `ricknotes-v<N>` and the installed app's version is `N`, so its standard version detection matches them.

### RickNotes Preview, from a pull request

Open the "▶ Try this version" link in the PR on the tablet; it downloads the APK. Open it and allow the browser to install apps. It installs as "RickNotes Preview" beside RickNotes; point it at a copy of the Study folder. A newer Preview installs over an older one; a build with a lower number (an older PR's rerun) won't, so uninstall the Preview first.

### A local build, by hand

- **Over USB or adb:** turn on Developer options and USB debugging on the tablet, then `~/Android/Sdk/platform-tools/adb install -r app/build/outputs/apk/debug/app-debug.apk`.
- **Without adb:** copy `app-debug.apk` to the tablet (Drive, USB) and open it in Files; allow "Install unknown apps" for Files when asked.

A debug build is signed with this machine's debug key, so it won't install over the RickNotes from Obtainium (or over a debug build from another machine); uninstall first, which wipes the app's settings.

## Signing key

Android installs an update only if it is signed with the same key as the installed app, so every RickNotes and Preview APK is signed with one release key. Losing it means uninstalling RickNotes (losing its settings) to install a build signed with a new one.

Generate it once, on the home server, outside the repo (`keytool` comes with the JDK; `sudo apt install openjdk-21-jdk-headless` if it's missing):

```bash
mkdir -p ~/keys && chmod 700 ~/keys
keytool -genkeypair -keystore ~/keys/ricknotes-release.jks -storetype PKCS12 \
  -alias ricknotes -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=RickNotes"
```

It asks for a password; with PKCS12 the key password is the same as the store password.

**Back it up:** copy `ricknotes-release.jks` and its password to somewhere off the home server (a password manager holds both). Without the backup, a dead disk means a new key.

**Add the GitHub secrets** (repo Settings → Secrets and variables → Actions → New repository secret):

| Secret | Value |
|--------|-------|
| `RICKNOTES_KEYSTORE_BASE64` | output of `base64 -w0 ~/keys/ricknotes-release.jks` |
| `RICKNOTES_KEYSTORE_PASSWORD` | the password |
| `RICKNOTES_KEY_ALIAS` | `ricknotes` |
| `RICKNOTES_KEY_PASSWORD` | the password again |

**Build a signed APK locally:** export the four `RICKNOTES_KEY*` variables from `.env.example` (with `RICKNOTES_KEYSTORE_FILE` pointing at the `.jks`), then `./gradlew assembleRelease`. Without them it fails with `Release signing is not configured: set <names>`.

## Configuration

App settings (the Study folder, Favourite pens, and the Finger erase, two-finger tap and three-finger tap switches) live in the app's private storage and are loaded, validated and saved in one place, `core/.../settings/SettingsLoader.kt`. They are not environment variables. Each Document's last page and zoom are kept separately in the private file `reading_positions`, keyed by the PDF's path (`adapters/settings/SharedPreferencesReadingPositions.kt`); a saved position is fitted to the PDF when it reopens (a page past the end goes to the last page, a zoom outside 1x to 5x is brought inside), and an unreadable one is ignored with a warning in Logcat. The Study folder is checked on every start: if it is missing, not a folder or unreadable, the app goes back to the folder picker and says which folder and why. Only folders on the tablet's own storage can be picked, not an SD card or USB drive.

Build-time values come from environment variables listed in `.env.example`:

| Variable | Required | What it does |
|----------|----------|--------------|
| `ANDROID_HOME` | no | Where the Android SDK lives. Default `~/Android/Sdk`; `local.properties` (written by the setup script) also points Gradle at it |
| `RICKNOTES_BUILD_NUMBER` | no | `versionCode` and `versionName`. Default 1; CI sets the run number |
| `RICKNOTES_KEYSTORE_FILE` | for release and Preview builds | Path to the release keystore (`.jks`) |
| `RICKNOTES_KEYSTORE_PASSWORD` | for release and Preview builds | The keystore's password |
| `RICKNOTES_KEY_ALIAS` | for release and Preview builds | The key's alias in the keystore (`ricknotes`) |
| `RICKNOTES_KEY_PASSWORD` | for release and Preview builds | The key's password |

In CI the keystore comes from the `RICKNOTES_KEYSTORE_BASE64` secret, decoded to a temporary file for the build and deleted after it.

## Pinned versions

Every version is pinned: tools and libraries in `gradle/libs.versions.toml`, Gradle in `gradle/wrapper/gradle-wrapper.properties` (with its checksum), the build JDK in `gradle/gradle-daemon-jvm.properties`, the SDK command-line tools and package revisions in `scripts/setup-android-sdk.sh`. Each was the newest stable release on 2026-10-04, checked at the source:

| What | Version | Checked at |
|------|---------|------------|
| Gradle | 9.8.0 | services.gradle.org/versions/current |
| JDK (build toolchain, Temurin via foojay) | 21 | Gradle `updateDaemonJvm` |
| Android Gradle Plugin | 9.4.1 | Google Maven `com.android.tools.build:gradle` |
| Kotlin | 2.4.20 | Maven Central `org.jetbrains.kotlin:kotlin-gradle-plugin` |
| Compose BOM | 2026.09.00 | Google Maven `androidx.compose:compose-bom` |
| Activity Compose | 1.13.0 | Google Maven `androidx.activity` |
| Core KTX | 1.19.1 | Google Maven `androidx.core` |
| Lifecycle | 2.11.0 | Google Maven `androidx.lifecycle` |
| Jetpack Ink | 1.0.0 | Google Maven `androidx.ink` |
| PdfBox-Android (without Bouncy Castle, decision [0008](docs/decisions/0008-export-with-pdfbox-android.md)) | 2.0.27.0 (latest; checked 2026-11-23) | Maven Central `com.tom-roush:pdfbox-android` |
| kotlinx.serialization JSON | 1.11.0 | Maven Central `org.jetbrains.kotlinx:kotlinx-serialization-json` |
| JUnit | 4.13.2 | Maven Central `junit:junit` |
| ktlint / ktlint Gradle plugin | 1.8.0 / 14.2.0 | Maven Central `com.pinterest.ktlint`, Gradle Plugin Portal |
| detekt | 1.23.8 (2.0 is still alpha) | Maven Central and Gradle Plugin Portal |
| foojay toolchain resolver | 1.0.0 | Gradle Plugin Portal (version in `settings.gradle.kts`) |
| SDK platform | API 37 (`android-37.0`, revision 2) | `android sdk list --all` |
| Build tools / platform tools | 37.0.0 / 37.0.1 | `android sdk list --all` |
| SDK command-line tools | 23.0 | dl.google.com/android/repository/repository2-3.xml |

The app requires API 36 (Android 16, the tablet's version) and targets API 37. Android lint's "newer version available" checks are off on purpose: a version bump is a reviewed change to these files, not a build that turns red overnight.

### Dependencies

Direct versions in `gradle/libs.versions.toml` and `settings.gradle.kts` are exact, but transitive dependency versions and downloaded artifact bytes are not pinned by version declarations alone. Because the build holds the release signing key, every Gradle configuration (settings, build scripts, root, `core`, and `app`) has dependency locking enabled (`settings-gradle.lockfile`, `buildscript-gradle.lockfile`, `gradle.lockfile`, and each module's `buildscript-gradle.lockfile` and `gradle.lockfile`), and `gradle/verification-metadata.xml` pins the SHA-256 checksum of every resolved artifact and metadata file.

CI (the `ricknotes` job in `.github/workflows/ci.yml`) runs `lintAll`, `test`, `assembleDebug`, and then either `assembleRelease` (on `main`) or `assemblePreview` (on pull requests). Every one of those tasks must be included in a single regeneration pass so all configurations stay in the lock files and all artifacts have checksums.

After changing a version in `gradle/libs.versions.toml` (or the settings plugin in `settings.gradle.kts`), refresh both the lock files and `gradle/verification-metadata.xml` from `projects/ricknotes/` on Linux x86-64 (so native artifacts such as `aapt2` match CI):

```bash
rm -f gradle/verification-metadata.xml
./gradlew --write-locks --write-verification-metadata sha256 \
  --no-configuration-cache --rerun-tasks \
  lintAll test assembleDebug assembleRelease assemblePreview
```

`rm -f gradle/verification-metadata.xml` clears old-version entries before regenerating; `--no-configuration-cache --rerun-tasks` prevents cached tasks from skipping resolution. Without the four `RICKNOTES_KEY*` signing variables exported, `assembleRelease` and `assemblePreview` stop at `checkReleaseSigning`; add `-x checkReleaseSigning` to refresh lock files and checksums without loading the release key.

Then verify the build passes offline with the new files:

```bash
./gradlew lintAll test assembleDebug --offline
```

Review the diff in the `*.lockfile` files and `gradle/verification-metadata.xml` and commit them with the version change.

## How it works

Two Gradle modules:

- **`core`**: plain Kotlin on the JVM with no Android code. It will hold all the rules (Ink files, the Document session, the touch interpreter, settings). Today it has the settings model and loader, the Stroke model with screen-to-page coordinates (`ink/`), the Ink file format (`inkfile/`), the Document session that loads it and saves it through `AutoSave`, the safe write, Versions and save timing that the Revision log will reuse too (`session/`), the touch interpreter with its palm rejection and finger gestures (`touch/`), and the Study folder tree and Recent Documents (`studyfolder/`), which the home screen lists off the main thread. A build check (`:core:checkNoAndroidDependencies`, part of `check` and `lintAll`) fails if an Android library or an `android`/`androidx` import gets into it, so it always runs its tests on a plain JVM. A second check (`:core:checkAndroidApis`, also in `check` and `lintAll`) reads `core`'s compiled classes and fails on any Java API call that Android doesn't have at `minSdk`, from the SDK's `platforms/android-<compileSdk>/data/api-versions.xml`: the desktop JDK the tests run on has newer APIs, and Android lint only checks `app`, so a call like `Files.readString` (Android 36.1; the tablet is on 36.0) would otherwise pass every test and crash on the tablet.
- **`app`**: the Android app. `MainActivity` only wires things together: it checks "All files access" on every resume (decision [0002](docs/decisions/0002-all-files-access.md)) and hands the SharedPreferences adapter to `RickNotesApp`, which picks the screen: the permission explanation, the folder picker, the home screen, Settings, or the open Documents' Tabs. The system folder picker returns a tree document ID (`primary:Study`), which `files/TreeDocumentPaths` turns into a normal path.

A Document is drawn by `viewer/PdfPages`, the `PdfRenderer` adapter. `PdfRenderer` isn't safe to share between threads, so each open Document gets its own render thread and every renderer call runs there. The PDF is opened with `MODE_READ_ONLY` and nothing writes to it. Drawn pages are kept in an `LruCache` limited to a quarter of the app's heap limit; a page that scrolls away before its turn on the render thread is never drawn. `viewer/PageList` lays the pages out in a `LazyColumn`, each box sized to its page's shape before the page arrives, so the list never jumps.

Zoom (`viewer/ZoomView`, 1x is the page filling the screen's width, up to 5x) makes the list wider than the screen and slides it sideways; one finger scrolls up and down (and sideways when zoomed), two fingers pinch about the point between them and pan. Whole pages are only ever drawn at the screen's width, because a whole page at 5x would be hundreds of MB; while zooming they are stretched. Once the view has been still for 250 ms, each zoomed page on screen gets a second, sharp image of just the part that shows, plus an eighth of the screen to spare (`viewer/PageDetail` decides, `PdfPages.renderPart` draws it with a transform). It is drawn over the stretched page, kept while scrolls stay inside it, and redrawn when they leave it or the zoom changes. The page filling most of the screen (the earlier one on a tie, so a page jumped or reopened to at the top stays current) is the current page, shown by `viewer/PageJump`'s indicator, and saved with the zoom half a second after either changes and again when the Document closes. Every touch on the pages goes to the ink layer over them (`ink/InkLayer`), an Android View because low-latency ink needs the raw `MotionEvent`s. It turns each one, and the pen's hover events, into plain events (`ink/RawPointer`, with the contact's width from `getTouchMajor`) for `core`'s `TouchInterpreter`, which says what it means: the pen draws (only a stylus counts as a pen), one finger scrolls (or erases, with Finger erase on, and a second finger landing calls that erase off), two fingers pinch, and two- and three-finger taps undo and redo when switched on. `core`'s `HandRejection` keeps a resting hand out: a finger that lands while the pen hovers or touches, or within `penLockoutMs` after, is ignored until it lifts, and so is one whose contact is ever wider than `maxFingertipMm`. A finger already down when the pen comes near does nothing until the pen has gone, and an erase it was making is called off. A palm the screen itself detects arrives as a pointer Android cancels, which is dropped too. The limits are in `core`'s `TouchThresholds` (0.5 s lockout, 15 mm fingertip, a tap at most 300 ms with no finger moving over 3 mm, and two fingers zoom only once their distance apart has changed by 8 mm since they landed, so a two-finger swipe only scrolls); millimetres are turned into pixels with the screen's real density. `ink/DocumentTouch` carries that out: fingers move the list through `viewer/PageNavigation` (`ink/FingerTouch`), both the pen eraser and Finger erase go through `ink/StrokeEraser`, and a pen stroke goes to Jetpack Ink's `InProgressStrokesView`, which draws it straight to the screen's front buffer for the lowest lag. The stroke belongs to the page the pen went down on (`core`'s `pageAt`; none in the gap between pages), and its points are converted to that page's PDF points as it is drawn. Once finished, Ink hands it back; it becomes a `core` Stroke kept in `ink/DocumentInk`, and each page draws its own strokes scaled to its width (`PageInk`), so they stay put while scrolling and zooming. The wet copy stays in Ink's layer until the page has drawn the stroke once (`ink/WetInkHandoff`, at most 250 ms): removing it at handover, as Ink suggests, left a frame with the stroke nowhere, which flickered on pen up.

Ink is saved by `core`'s Document session (`session/DocumentSession`), which `ink/DocumentInk` gets from `ink/InkSessions` (one session per PDF) (decision [0003](docs/decisions/0003-ink-beside-the-pdf.md)). `Week 1.pdf` gets `Week 1.pdf.ink.json`: readable JSON (`inkfile/InkFileCodec`) with a format version, the PDF's page count, the page list (`pdf-1`, `pdf-2`, ...) and the strokes, whose points are packed as difference-encoded whole numbers in text (`inkfile/PointPacking`, positions to 1/100 PDF point). A save runs 2 seconds after the last stroke, and at once when the app goes to the background or the Document closes, on the app's one save thread (`ink/SaveThread`). It writes the hidden `.Week 1.pdf.ink.json.tmp`, flushes it to disk, and renames it over the Ink file in one step, so a crash mid-save leaves the old file whole; a temporary file left behind is ignored on open and written over by the next save. A failed save keeps the strokes in memory, shows "Not saved" and retries every 5 seconds. Closing a Document saves it; if that save fails, its session stays in `InkSessions` and keeps retrying, and reopening the Document gets that same session back, so no newer ink is replaced by an older file. On open, strokes are rebuilt into Jetpack Ink meshes with the same brush. An Ink file that can't be read (bad JSON, bad points, or a newer format version) opens the Document read-only with a message, and the pen draws nothing until it is fixed.

**Versions** (`session/VersionStore`): opening a Document whose Ink file can be read copies that file into the hidden `.versions` folder beside it, before any new stroke, as `.versions/Week 1.pdf.ink.json.<time in ms>.version`. While you write, the save that comes at least 15 minutes after the last Version first takes another one of the Ink file as it was before that save. Only the newest 10 per Document are kept. Versions are written the same safe way as the Ink file (via a hidden `.tmp` file in `.versions`). A Version that can't be written doesn't stop the Document opening or saving; it is tried again at the next save. A damaged Ink file gets no Version, so it can't push a good one out. Opening takes no Version when the Ink file is byte for byte the same as the newest one, so the 10 kept are 10 different moments (the same applies to a Revision log). To restore one, see [Getting old ink back](#getting-old-ink-back).

**Sync app:** the Study folder is a folder on the tablet's own storage that mirrors the Course folders the owner studies from Drive, pairing only each course's own class folder (what the course-files job writes; the seniors' material stays on Drive unless a folder of it gets its own pair), with each in a short folder of the owner's choosing on the tablet. A course folder that isn't three levels down is marked as a Course folder by long-pressing it in the tree, once. Revision log Entries keep tablet paths, so a course folder isn't renamed once Entries exist (decision [0009](docs/decisions/0009-study-folder-mirrors-usm.md), spec [`docs/specs/one-study-folder.md`](docs/specs/one-study-folder.md)). FolderSync syncs it with one two-way folder pair per Course folder, so the tablet holds only the courses that are paired, plus one small pair for the Presets file (`_ricknotes/` on both sides). Every pair uses a Google Drive account signed in as the study account, the account the course-files job uploads as, with the course folders under "Shared with me" (decision [0010](docs/decisions/0010-sync-deletions-on.md)). Google lets only a file's owner delete it, so with any other account a delete on the tablet of a file the course-files job put there fails.

The owner's own pairs (which account, which Drive and tablet folders, which courses) and the one-off cut-over steps are personal setup notes, so they live in `docs/sync-setup.local.md` on the owner's machine, not in this public repo (git ignores `*.local.md`; see "Personal setup notes" in the root README). To add a course, copy an existing pair (FolderSync's Copy) and change its two folders. To leave part of a course off the tablet (say `Labs/`), add an exclude filter for that folder to its pair. RickNotes' Study folder ("Change folder" in Settings) is the tablet's mirror folder itself, not a course; it stays on internal storage, since RickNotes refuses an SD card.

Set up every pair the same way:

1. **Sync type:** two-way, between the folder on the tablet and its course folder on Drive.
2. **Schedule:** every 15 minutes.
3. **Instant sync:** on. It syncs when a file in the pair changes, and RickNotes saves the moment it goes to the background, so leaving the app sends the ink up. FolderSync only allows instant sync on a scheduled folder pair, which the schedule above covers.
4. **Sync deletions:** on. A delete, rename or move on either side follows through to the other, with no duplicate. The cost, seen in the behaviour table: a Course folder that is **empty** on the tablet deletes from Drive everything the study account owns in it. A missing folder only stops the sync. Files the study account doesn't own, such as the seniors' material, can't be deleted from the tablet. Everything a sync deletes goes to the study account's Drive Trash for 30 days (see "Drive lost files" below).
5. **Conflicts** (sync option "If both local and remote file have been modified", default "Skip file"): **Rename oldest**, so both are kept and RickNotes asks which to keep. Never "Use local file", "Use remote file" or an overwrite option: they silently replace one side's ink. Leave "Overwrite old files" on Always: that is how a newer file replaces the older one on the other side.
6. **Filters** (four excludes): File extension `.tmp`, the app's half-written saves. File extension `.del`: the tablet's file manager doesn't delete a file but renames it to `.fmtrashed-<name>.del` in the same folder (its recycle bin), which would otherwise upload. Folder name equals `.versions`: Versions are per tablet. Folder name equals `needs review`: answer packs that still need checking, and preview packs, wait in `answer packs/needs review/` on Drive and must never reach the tablet. The `.ink.json` files and `.assets` folders must sync.
7. **File encryption:** off, so the course-files job, the laptop and the ink backup can read the files.
8. FolderSync needs Android's "All files access" to write the tablet folders; without it every sync fails with `SyncFailedException`.

**Rules for the Study folder:**

- **Never empty or delete a Course folder on the tablet while its pair exists.** Remove the pair in FolderSync first. An empty folder deletes the course's course-files job files and ink on Drive.
- **A seniors' file deleted on the tablet comes back failing.** The study account can't delete it on Drive, so the pair shows Failed ("File deletion error") on every sync until it is restored from the file manager's recycle bin. Other files still sync. To keep part of a course off the tablet, use an exclude filter on its pair instead.
- **Notebooks and dropped PDFs go inside a Course folder.** Only Course folders and `_ricknotes` are paired, so a Notebook, a dropped or shared PDF, or a new folder anywhere else (the top of the tree, a year folder) stays on the tablet only, with no copy on Drive.

**FolderSync behaviour** (the spec's step 2): what a two-way pair with the settings above really does, checked by the owner on the tablet on 23–24 Nov 2026 with a throwaway pair, with the settings above. The first rounds ran with Sync deletions off and FolderSync signed in as the owner's own account; the duplicates and the refused deletes they gave are why both changed.

| Check | With deletions off, as the owner's own account | With deletions on, as the study account (the settings above) |
|---|---|---|
| Delete on the tablet | Stays on Drive, then comes back to the tablet | Deleted on Drive (into the study account's Trash). A file the study account doesn't own is refused: "File deletion error", run marked Failed, other files still sync |
| Delete on Drive | Copied back from the tablet | Deleted on the tablet |
| Rename on either side | Both names on both sides (a duplicate) | The new name only, on both sides |
| Move to… in RickNotes | The PDF and its Ink file in both folders (a duplicate) | In the new folder only |
| Keep mine on a Conflict copy | The copy comes back from Drive and RickNotes asks again on every sync | Stays resolved: the copy is deleted on Drive too |
| PDF in `needs review` on Drive | Never reaches the tablet | Never reaches the tablet |
| Tablet folder renamed away (missing) | — | "Folder not found", nothing deleted on Drive |
| Tablet folder present but empty | — | Everything the study account owns in the pair is deleted on Drive; `rclone backend untrash` put all of it back |

**Drive lost files** (a sync deleted what it shouldn't, say after a Course folder was emptied on the tablet): first remove that course's pair in FolderSync so nothing syncs back. Then on the home server, `rclone backend untrash "<drive remote>:<course folder>"` puts back everything in the study account's Trash under that folder; it works for 30 days after the delete. Ink is also in the nightly ink backup on the home server, and the course-files job keeps its own copy of its files there. Check the folder on Drive, then make the pair again. The remote's name and the backup's folder are in `docs/sync-setup.local.md`.

**Conflict copies** (ticket 39): when the tablet and Drive both changed an Ink file before a sync, FolderSync keeps both, and the renamed one is the Conflict copy. FolderSync names it after the Ink file with the time and `.foldersync.old` added, like `Week 1.pdf.ink.json.2026-11-23_23.34.39.foldersync.old` (seen on the tablet 23 Nov 2026). `core`'s `session/ConflictCopyNames` counts a file beside the Ink file only when its whole name is a copy of that Ink file's in one of three forms: FolderSync's (`<Ink file>.<UTC time>.foldersync.old`), the app's own (`<Ink file>.<UTC time>.ricknotes.old`, see below) or `<Ink file less .json> (<n>).json`. Another Document's files never count, even when its name starts with this one's: the copies of `Week 1.pdf.ink-notes.pdf`'s Ink file are not `Week 1.pdf`'s. Opening such a Document shows a warning naming the copy, with **Keep mine** and **Keep the other**, and the pen draws nothing until one is picked (the Document session is read-only until then, in every Tab that shows it). Keep mine moves the Conflict copy into `.versions` as a Version (a rename, so it's never copied and deleted). Keep the other reads the copy first (a damaged one is refused with a message and nothing moves), takes a Version of the current Ink file, then renames the copy over it in one step, as the safe write does, and shows its ink. Either way no file is deleted, and with two copies each is asked about in turn. Nothing is ever merged. A Version taken in the same millisecond as another goes one millisecond later rather than writing over it. Renaming or moving the Document in the app carries its Conflict copies too. The log says which copy was found and which side was kept, by file name only. An unreadable Ink file isn't offered its copies, since it is never written; copy one over it by hand.

**Files changed on disk while open:** a save never writes over an Ink file or `revision_log.json` that changed on disk since the app read it or last saved it, say because FolderSync brought down a newer one while the Document or log was open. `core`'s `session/SeenFile` notes the file's size, modified time and a SHA-256 of its bytes when it is read and after each of the app's own saves. Before writing, `session/DiskGuard` compares: the same size and time count as unchanged; otherwise the file is read, and only different bytes count as a change, so a sync app that just touches the time makes no copy. A changed file is first copied whole beside itself as a Conflict copy named like FolderSync's, `<name>.<UTC time>.ricknotes.old` (`-2`, `-3` … when taken; when that, with its hidden temporary file, would pass the 255-byte name limit, `<name>` is cut at a character boundary and ends with `~` and 8 hex digits of the whole name's SHA-256, so the copy fits and belongs to that file only), and then the save writes the open session's contents under the real name. So the session's changes keep the name and the other side becomes the copy, as with FolderSync's "Rename oldest". An Ink file's copy is offered with Keep mine and Keep the other the next time the Document opens; the open session stays writable, so the pen never stops mid-page. A Revision log's copy shows in the Revision log screen's warning. A file deleted on disk is written again, with nothing to keep; a file that appeared after an open that found none is kept as a copy like a changed one. A change that leaves the size and modified time exactly as the app's last save (possible where the time ticks in 1–2 s steps) isn't caught. Revision log sessions are held only while something uses them: the Revision log screen, Review, the "Added · Edit" note, or a moment for the home screen's due count and the Red ink badge. The last one to close saves the log and lets the session go (or keeps it, retrying, until the save works, then lets it go at the next use of the sessions), so the next open reads the log from disk again.

**Pictures** (ticket 24): dragging an image onto an open page, from the screenshot preview or from another app in split screen, places it as a Picture where it is let go. `viewer/PictureDrop` takes the drop, asks Android for read permission on the dropped content, and `imports/ReceivedImage` reads it into the app's cache, checking by decoding its header (not by the type the other app claims) that it is a PNG, JPEG or WebP of at most 50 MB; anything else shows a message and is logged with its type and size only. `core`'s `fitPicture` sizes it to at most half the page's width and height (never past one pixel per point), centred where it was let go and kept on the page; a drop in the gap between pages goes on the nearer page. The Document session copies the image into `<pdf name>.assets/` (for example `Week 1.pdf.assets/<id>.png`) through the safe write before the Ink file refers to it, then adds the Picture as one undo step in the same history as strokes. The Ink file (format version 2) lists each Picture's page, image name, position and size in PDF points; a version 1 Ink file opens with no Pictures. Undo leaves the image in `.assets`, so redo and Versions still find it. Pictures are drawn over the page and under the ink (`viewer/PagePictures`), so the pen writes over them. The original file is only read. The `.assets` folders must sync with the `.ink.json` files.

**Inserted pages** (ticket 36): an Inserted page lives only in the Ink file's page list (format version 3), with an ID of its own (`inserted-<uuid>`) and its background, so inserting renumbers no stroke; the PDF is never changed. A version 1 or 2 Ink file opens unchanged, and an older app refuses a version 3 file rather than saving its Inserted pages back as PDF pages. `core`'s `ink/Paper` holds the paper geometry (A4, lines 8 mm, grid and dots 5 mm, light grey, 20 mm top margin) that Notebooks will share; `viewer/PaperDrawing` draws it as shapes, so it is sharp at any zoom. Insert and remove are Document session steps in the same undo history as strokes; removing a page keeps its strokes and Pictures in the step, so undo brings them back. `viewer/DocumentPage` turns the Ink file's pages into the list the viewer shows. A Revision log Entry keeps the page number it was added on, so pages inserted before it later shift where "Open in Document" lands.

**Dropping a PDF in** (ticket 26): a PDF dragged from another app in split screen onto a folder row in the home tree is copied into that folder; dropped onto an open page, it is copied into that Document's folder. Either way the copy then opens in a new Tab. `imports/PdfDrop` hands it to `imports/PdfCopyIn`, which reads the content into the app's cache, checks it starts with `%PDF-`, and `core`'s `copyPdfInto` copies it in through the safe write (streamed, so a big textbook isn't held in memory) under the name the other app gives it. A taken name becomes `tuto3 (2).pdf`, `tuto3 (3).pdf` …, never overwriting. The original is only read. It logs the size and whether the name clashed, never the name or content.

**Share → RickNotes** (ticket 27): the activity takes `ACTION_SEND` for PNG, JPEG, WebP and PDF, and is `singleTask`, so a share while the app is open arrives in `onNewIntent` on the open screen instead of starting a second copy of the app on the same Document. `imports/IncomingShare` reads the intent and `imports/ShareRoute` decides where it goes from the Recent Documents (skipping ones that were moved): a PDF to the folder picker (`imports/ShareFolderPicker`) at the last Document's folder, then `PdfCopyIn` as for a drop; an image to the last Document, where `viewer/PictureDrop` places it in the middle of the page view, once the pages are laid out, and selects it with the Lasso. "Different Document…" takes the Picture off again (one undo step; the image stays in `.assets`) and goes home to pick another Document. A share before a Study folder is picked, or of another type, shows a message.

**Tabs** (ticket 29): the open Documents are `core`'s Layout (`layout/Layout`): plain data with operations, so the rules are tested without Android. Today it holds one Pane, an ordered list of Tabs and the selected one; each Tab is a Document's path relative to the Study folder with its page and zoom. Opening a Document adds a Tab after the others, or selects its Tab where it was if it is already open; closing the selected Tab selects the one that took its place (or the one before it, when it was last), and closing the last goes home. `settings/LayoutSetting` saves the Layout as JSON in the app settings (key `layout`, through `core`'s `LayoutLoader`) on every change, including each Tab's page and zoom half a second after they settle, and restores it on start; with Tabs open the app starts on the Document screen. A saved Layout that can't be read starts empty, with a warning naming the problem (not the paths) in the log. `panes/PaneScreen` draws the tab bar (`panes/TabBar`) and keeps every Tab that has been selected open, ink and undo history included, but only the selected one draws pages; the others keep their Document session and position and draw nothing. Tabs stay open while the Document screen shows; going home closes their sessions (after saving), and a second Pane with shared sessions comes in ticket 30. Ctrl+W reaches the screen through `panes/KeyShortcuts`, which `MainActivity` hands every Ctrl key no view took (`onKeyShortcut`), since Compose only passes keys to a focused element and the page list never takes focus. The log records the number of Panes and Tabs when they change, never the paths.

**Tree drawer** (ticket 32): `panes/TreeDrawer` draws `home/StudyFolderTree` over the Panes, listed by the same `home/Listing` as the home screen and walked again each time it opens; it leaves out the Revision log rows and PDF drops onto folders. A Document row long-pressed and dragged reports where the finger is in screen coordinates, and `panes/TabDragging` opens it in the Pane under the finger (`panes/DropSpot`, which ignores a drop on the drawer itself) and focuses that Pane.

**Send to** (ticket 38): `core`'s `presets/PresetsFile` reads `_ricknotes/presets.json` in the Study folder each time the Send to menu opens, so edits synced from the laptop show at once. When the file is missing it is written with the main spec's Default Presets through the safe write; after that it is never written again. A file that can't be read, isn't valid JSON, has no Presets, or has a Preset with no name, no prompt or a repeated name gives the Default Presets, with the reason at the top of the menu and in the log; the file is left as it was. Each Preset is `{"name": ..., "prompt": ..., "inkOn": true|false}` inside `{"presets": [...]}` (`inkOn` may be left out and is then off). `sendto/SendTarget` puts the prompt on the clipboard, then sends `ACTION_SEND` with the PDF as a `FileProvider` content URI (in both `EXTRA_STREAM` and `ClipData`, with read permission for that one URI) straight to the Gemini app (`com.google.android.apps.bard`) or the Claude app (`com.anthropic.claude`), or through the full share menu when that app isn't installed; the manifest's `<queries>` lets the app see them. Both Panes (ticket 46): `core`'s `layout/otherPaneDocument` gives, for a Pane, the other Pane's selected Tab when there are two Panes, their selected Tabs are different Documents and the other isn't missing; the Document screen asks it with its own Pane as the menu opens. Both Panes sends `ACTION_SEND_MULTIPLE` with both URIs in `EXTRA_STREAM` and `ClipData`, read permission for those two only. Every direct send adds `FLAG_ACTIVITY_LAUNCH_ADJACENT` with `FLAG_ACTIVITY_NEW_TASK`, which Android honours only on large screens from 12L; elsewhere the app opens full screen, which is not an error. The fallback share menu goes without them, as it is a sheet over RickNotes. With ink (ticket 51), `core`'s `presets/PresetSend` asks the Export plan for each Document, with ink only when the Preset is ink on, and `sendto/InkExportRun` makes each Export in its own cache subfolder (`shared/export/0`, `1`), so two same-named PDFs don't clash, then sends the Exports in place of the PDFs; the other Pane's ink is read from its open session (`ink/InkSessions.snapshot`). The log records the target, the Preset name, how many Documents went and whether ink went, never the prompt or the Documents' names.

Default Presets are only written to a new Presets file, so an existing `_ricknotes/presets.json` doesn't get "Overview with tutorial". To add it, paste this into the `presets` list on the laptop, with a comma after the Preset before it:

```json
{
  "name": "Overview with tutorial",
  "prompt": "One PDF is lecture slides and the other is the tutorial for the same topic; tell them apart by their content. Give me a chapter overview of the lecture: list the major concepts; under each, the smaller concepts; for each smaller concept, an explain-like-I'm-five explanation, the key formula, and the tutorial questions that use it, by their number in the tutorial. Then list any tutorial question that no concept covers. Use the notation on the slides. Do not solve the tutorial questions.",
  "inkOn": false
}
```

**Red ink** (ticket 40): `core`'s `redink/RedMarks` finds a Document's Red marks from its strokes, the time now and the stroke IDs to leave out. Only pen strokes in the red pen's colour count, never the highlighter. Per page, in the order they were drawn, a stroke joins the group before it when it starts at most 60 s after the group's last stroke ended (`TIME_LIMIT_MS`) and its box is at most a fifth of the page's shorter side from the group's box (`DISTANCE_LIMIT_SHARE`); otherwise it starts a new group. A group is offered once its last stroke ended more than 60 s ago (`SETTLE_MS`). `viewer/RedInk` reads the strokes on the main thread and groups them on a background one, half a second after the ink changes (in any Tab of the Document) and then once a minute, so ink written before this ticket counts too. `viewer/RedInkList` shows the badge and the list; each row's picture is drawn when it shows (`viewer/RedMarkPicture`, about 480 px on its long edge) and never saved; `viewer/RedMarkJump` scrolls to a picked row and outlines it until the ink changes. Red marks leaves out the stroke IDs hidden as Not a mistake (kept in the Ink file) and those logged in the Revision log: once there are Red marks, `viewer/RedInk` opens the Course folder's Revision log, asks it for this Document's logged red stroke IDs (`revisionlog/loggedRedStrokes`) and groups again without them; it also hides the badge if the log is read-only. Add mistake (ticket 42) goes through the same `revisionlog/RevisionLogAdder` as the Lasso menu: it draws the whole page as both Snips off the main thread (capped like any Snip), outlines the Red mark on the back (`snip/SnipRenderer`), and adds an Entry that keeps the mark's red stroke IDs and its box; both are optional fields of `revision_log.json`, so its format version stays 1. The log records how many Red marks were found, never the strokes. The distance limit is a first guess; record here whether it merges or splits marks wrongly on real tutorial pages.

**Log PDF** (ticket 45): `core`'s `logpdf/LogPdfLayout` decides which Entries go on which A4 portrait page, in the order and filter the Revision log screen shows. Each Entry is a text block of `LABEL_LINES` lines (`TEXT_BLOCK_HEIGHT_PT`) over its back Snip, scaled to the printable width (inside `MARGIN_PT`) but no taller than half the printable height (`MAX_SNIP_HEIGHT_PT`); an Entry with a box (from a Red mark) is cropped to the box grown by the same margin it opens with on screen (`snip/SNIP_ZOOM_MARGIN_PT`). An Entry that doesn't fit on what is left of a page starts the next one, so none is split, and an empty list throws `NothingToExport`. `logpdf/LogPdfFile` writes `<course> revision log.pdf` in the Course folder through the hidden temporary file and one rename, like the safe write, so a failed export leaves the last one whole. In `app`, `revisionlog/ExportPdfButton` runs `logpdf/exportLogPdf` off the main thread with a spinner: it reads each back Snip's size, lays out the pages, draws them with Android's `PdfDocument` (`logpdf/LogPdfDrawing`, one Snip decoded at a time) and then opens the Share sheet through the `FileProvider` (`share/sharePdf`). The log records the Entry count, page count and size in bytes, or the failure, never Snips or "why" text.

**Export with ink** (ticket 49): `core`'s `export/ExportPlan` decides what goes from a `DocumentSnapshot` (the session's pages, strokes and Pictures read together under its lock as Export with ink is tapped, so later ink is left out) and whether ink is wanted: Bare (ink not wanted, or no strokes, Pictures or Inserted pages), With ink (every page in order, each the PDF's page by index or an A4 Inserted page, with its strokes in the order written; pages the PDF no longer has are left out), Ink unreadable, or Pick a side first. In `app`, `sendto/InkExportRun` acts on it: Bare shares the PDF itself, the refusals show a dialog, and With ink runs `export/exportWithInk` off the main thread behind a progress dialog (pages done of all) with Cancel, then shares through `share/sharePdf`, as the Log PDF export does. `export/ExportDrawing` opens the PDF with PdfBox-Android (decision [0008](docs/decisions/0008-export-with-pdfbox-android.md)), appends one content stream to each PDF page that has strokes (its own content is copied unchanged and wrapped in `q`…`Q`), adds Inserted pages after the page before them, and saves the Export, without the PDF's encryption, as `cache/shared/export/<Document name>.pdf`; that folder is emptied before each Export. Strokes are mapped from the app's top-left page points through the page's crop box and rotation, and each is the outline of the mesh Jetpack Ink builds with the on-screen brush, filled with the non-zero rule in its colour; a colour with alpha (the highlighter) gets a graphics state with that alpha. Cancel stops between pages; a cancel or failure deletes the partial file and shares nothing. The log records each Export's page count, Inserted pages, stroke count, size in bytes and time, a cancel, a failure with its step (emptying the folder, reading the PDF, drawing, writing), and a refusal, never strokes or file names.

**How each app receives a shared PDF** (checked on the tablet 2026-10-30, after the Send to crash fix in PR #316): the Gemini and Claude apps both open a new chat with the PDF attached, and the prompt pasted from the clipboard goes in with it. A share made while a chat is open still starts a new chat. Both apps also accept two PDFs in one share (tried from a file manager), which Send both Panes (ticket 46) relies on. Typing `/` in the Gemini app lists skills, which replace Gems from 17 November 2026; a share can't open a chat inside one, so Presets carry their full instructions.

**Dragging the screenshot preview on ZUXOS:** not checked on the tablet yet. Record here whether the corner preview can be dragged into RickNotes; if it can't, Share → RickNotes (ticket 27) covers it.

A PDF that can't be opened raises `DocumentOpenException` (`Missing`, `PasswordProtected` or `Damaged`), and the screen shows its message, which names the file and the reason.

Logging goes through `logging/AppLog`, which writes every line to logcat and to a rolling file in the app's private storage (`files/logs/`): `logging/RollingLogFile` moves `ricknotes.log` to `ricknotes.1.log` when it would pass 1 MB, so the log never takes more than 2 MB. "Share log" in Settings copies both into one file in the cache and sends it through the Android share menu with a `FileProvider`. The file leaves the tablet, so it holds file names, timings and errors only: never stroke data, page images or clipboard text (the pen test screen logs to logcat only for that reason).

## Folder layout

```
core/src/main/kotlin/com/rickphobia/ricknotes/core/
  settings/            Settings model, SettingsSource port, SettingsLoader
  studyfolder/         Study folder tree listing (app files hidden), Recent Documents, which folders start open
  ink/                 Stroke and Picture models, page IDs, screen to page coordinates and back, sizing a dropped Picture
  inkfile/             Ink file model, JSON codec, point packing
  layout/              Layout: Panes, their Tabs and where each is, and saving it in the settings as JSON
  session/             Document session: load, save timing, safe write, Pictures' `.assets` folder, Clock port
  revisionlog/         Revision log session: Entries, their JSON codec, Snip files in `_revision_log`
  redink/              Red marks: a Document's red pen strokes grouped into one mark per mistake
  logpdf/              Log PDF layout: which Entries go on which page of a Revision log's PDF; writing that file safely
  export/              Export plan: what an Export of a Document sends (bare PDF, pages with their strokes, or why not)
  touch/               touch interpreter: plain touch events in, actions (draw, erase, scroll, pinch, undo, redo) out; palm rejection, thresholds
core/src/test/kotlin/  JUnit tests, mirroring core's packages
app/src/main/kotlin/com/rickphobia/ricknotes/
  MainActivity.kt      entrypoint: wiring only
  RickNotesApp.kt      which screen shows (Screen.kt lists them; DocumentRoutes.kt and ShareRoutes.kt lead to them)
  adapters/settings/   SharedPreferences-backed settings and reading-position storage
  logging/             AppLog and the rolling log file behind "Share log"
  files/               picker result to path, the PdfEntry a Document opens with
  studyfolder/         "All files access" and folder picker screens
  home/                home screen: Recent Documents row and Study folder tree (Compose)
  settings/            Settings screen ("Change folder", Favourite pens, finger gestures)
  diagnostics/         hidden pen test screen: raw stylus events, newest first
  ink/                 touch layer over the pages: MotionEvent conversion, Jetpack Ink strokes, drawing finished strokes, Document sessions and the save thread
  imports/             reading dropped content into the app and checking it is an image or a PDF
  panes/               Document screen: the Pane with its tab bar, Ctrl+W
  viewer/              open Document: PdfRenderer adapter, zoomable page list, Pictures and dropping them, finger navigation, page jump, reading position, open errors, the Red ink badge and list
  snip/                renders a Lasso area of a page as front (no ink) and back (with ink) PNGs
  revisionlog/         Add mistake / Add key point and the Revision log screen: one Revision log session per Course folder while a screen uses it, the "Added" note and edit dialog, Export PDF
  logpdf/              draws a Revision log's PDF pages with Android's PDF writer
  sendto/              Send to menu: Presets by target app, Both Panes, Export with ink and its progress dialog
  export/              draws an Export with PdfBox-Android: strokes onto the PDF's own pages, Inserted pages between them
  share/               opens the Share sheet for a PDF through the FileProvider (Log PDF and Export with ink)
app/src/test/kotlin/   JUnit tests for app code that runs on the JVM
app/src/preview/res/   the Preview app's label
config/detekt.yml      detekt rules on top of the defaults
gradle/                version catalog, wrapper, pinned daemon JDK, dependency verification metadata
scripts/               setup-android-sdk.sh; pr-try-link.sh (CI's PR-body link); retry-on-download-error.sh (CI's build retry), with tests in scripts/tests/
docs/                  spec, tickets, decisions
```

## Pen buttons

Which buttons of the Lenovo Xiaoxin Stylus 2023 reach the app on ZUXOS, as seen on the pen test screen (Settings, long-press the "Settings" title). Draw, hover or press buttons in the grey area; each row shows the event, tool type, buttons held, pressure, hover state and key code. Rows are also logged at debug level (`adb logcat RickNotes:D '*:S'`). Ticket 15 was to build the Pen button settings from this table; see the results below.

Results, 2026-10-04 (ZUXOS 1.15.10.060, Android 16):

| Button | Action tried | What the app received |
|---|---|---|
| Side button (the pen has one) | press while touching | nothing: no button state on touch events, no key event |
| Side button | press while hovering | nothing: no button state on hover events, no key event |
| Side button | press with the pen away from the screen | nothing |
| Eraser end | — | the pen has none |

ZUXOS keeps the side button for itself: by default, hold creates a note and press shows or hides the system pen menu (Settings → stylus). With both of those turned off, the button still sends nothing to apps. So no Pen button is available on this pen.

## Getting old ink back

There is no restore screen in the app. To bring back the ink a Document had earlier (say, yesterday's):

1. Close the Document on the tablet (its Tab too), so RickNotes doesn't save over what you put back.
2. On a laptop, in Google Drive, right-click the Document's Ink file (`Week 1.pdf.ink.json`) → **Manage versions**, and download the version from the time you want.
3. Upload it back over the Ink file in Drive with the same name, as a new version of it (Manage versions → Upload new version).
4. Let FolderSync bring it down to the tablet before opening the Document.

**Last resort, on the tablet:** the hidden `.versions` folder beside the PDF holds up to 10 earlier copies, `Week 1.pdf.ink.json.<time in ms>.version` (newest time last). With the Document closed, copy one over the Ink file with a file manager and rename it to `Week 1.pdf.ink.json`.

## Debugging

- The app logs to Logcat with the tag `RickNotes` (`adb logcat -s RickNotes`) and to the rolling log file that Settings → "Share log" sends.
- **The app crashes:** the crash is written to the log before the app closes (`logging/CrashRecorder`). Reopen the app, go to Settings → "Share log", and look for "crashed on thread": the full stack trace follows it.
- **Stuck on the "All files access" screen:** turn the setting on for this app (RickNotes and RickNotes Preview are listed separately), then press Back.
- **"The Study folder ... does not exist" on start:** the folder was renamed, moved or deleted; pick it again.
- **A PDF shows "Can't open ...":** the message says why. "password-protected": remove the password in another app (RickNotes doesn't ask for one). "damaged or not a PDF": Android's PDF reader couldn't parse it; check it opens elsewhere. Logcat has the underlying error. Page open and render times are logged at debug level (`adb logcat RickNotes:D '*:S'`), with "(part)" for the sharp part of a zoomed page.
- **Ink missing after reopening:** the log (logcat, or "Share log") has "loaded N strokes for <file>" on open and "saved <file>.ink.json: B bytes in T ms" after each save; "save failed" lines (error level) give the reason. Check that `<file>.ink.json` is beside the PDF and was moved with it.
- **"Not saved" stays up:** saves keep failing; the "save failed" line in the log says why (full storage, no permission to the folder). The ink is kept in memory and saved as soon as a retry works, even after the Document is closed (log: "closed <file> with ink not yet saved"); but if Android stops the app first it is lost, so fix the cause before leaving the app.
- **"can't be read ... open read-only":** the Ink file is damaged or from a newer app version. It is left untouched; copy it somewhere safe before doing anything else, then follow [Getting old ink back](#getting-old-ink-back).
- **A `.ricknotes.old` file appeared beside an Ink file or `revision_log.json`:** the app found the file changed on disk at a save and kept what was there (see "Files changed on disk while open" above). The log has "<file> changed on disk since it was read; kept it as <copy>". For an Ink file, open the Document and pick Keep mine or Keep the other; for a Revision log, compare the two and delete the copy you don't need by hand.
- **"The sync app made a Conflict copy":** pick Keep mine or Keep the other (see "Conflict copies" above); the pen waits for that. The log has "found Conflict copy <name>" on open and "Conflict copy <name>: kept mine" (or "kept the other") after. If a choice fails, the message under the warning says why and nothing has moved. If FolderSync names its copies in a way the warning misses, a copy that ends in `.pdf.ink.json` shows in the tree as Orphaned ink instead; record its real name here and widen `InkFileStore.conflictCopies`.
- **The pen doesn't draw:** on a read-only Document it never does (see above). Otherwise a stroke starts only on a page, not in the grey gap beside or between pages (Logcat at debug level says "pen down outside any page"). Only a stylus draws; the pen test screen shows which tool type the tablet reports.
- **A finger doesn't scroll or erase, or a palm does:** every finger the touch interpreter rejects is logged at debug level with its reason (`adb logcat RickNotes:D '*:S'`): "touch N ignored: the pen is near or just lifted", or "contact X mm is wider than a fingertip (15.0 mm)". If real fingertips are rejected for size, or palms get through, tune `maxFingertipMm` or `penLockoutMs` in `core/.../touch/TouchThresholds.kt` from the sizes logged. A finger landing within half a second of the pen lifting is meant to be ignored.
- **A zoomed page stays blurry:** the sharp part is drawn only once the view has been still for 250 ms; Logcat should then show a "(part)" render for each page on screen. A "Can't draw page" error there means `PdfRenderer` failed on it, and the stretched page stays.
- **A Document reopens at the wrong place:** Logcat logs "reopening <file> at page N, zoom Z" on open. Positions are keyed by the PDF's path: a rename or move in the app carries them, but a PDF renamed or moved outside the app starts at page 1.
- **No new Version on open:** none is taken when the Ink file is the same as the newest Version; Logcat at debug level says "no Version of <file> on open: same as the newest".
- **`SDK location not found`:** run `scripts/setup-android-sdk.sh`, or set `ANDROID_HOME`.
- **`Release signing is not configured: set ...`:** a release or Preview build needs the named variables; see [Signing key](#signing-key). In CI, a missing `RICKNOTES_KEYSTORE_BASE64` secret fails the signing step with its own message.
- **No Preview link on a PR:** the `preview` job in the PR's `ricknotes` run publishes it; check that run's log. A PR that doesn't touch `projects/ricknotes/` doesn't run it.
- **Obtainium finds no update or the wrong app:** check the app's **Filter release titles by regular expression** is `^ricknotes-v[0-9]+$` and **Include prereleases** is off.
- **"App not installed" on an update:** the APK is signed with a different key from the installed app (a debug build, or a new key); uninstall first.
- **`Cannot find a Java installation ... matching {languageVersion=21}`:** Gradle couldn't download the JDK (offline?). Install a JDK 21 and rerun.
- **`core must stay free of Android`:** something in `core` imports `android`/`androidx` or depends on an Android library. Move that code into an adapter in `app`.
- **ktlint failures:** `./gradlew ktlintFormat` fixes most of them.

## Decisions

See [`docs/decisions/`](docs/decisions/) for why things are the way they are, starting with [0001 (native Kotlin and Compose)](docs/decisions/0001-native-kotlin-compose.md). How an Export is drawn: [0008 (PdfBox-Android onto the PDF's own pages)](docs/decisions/0008-export-with-pdfbox-android.md). The Study folder's layout and sync pairs: [0009 (the Study folder mirrors chosen course folders of Drive `usm/`)](docs/decisions/0009-study-folder-mirrors-usm.md).
