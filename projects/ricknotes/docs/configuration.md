# RickNotes configuration and pinned versions

## Configuration

App settings live in the app's private `settings` SharedPreferences file (`adapters/settings/SharedPreferencesSettingsSource.kt`), not in environment variables. These read and write it through `SettingsSource` / `SettingsStore`:

- `core/.../settings/SettingsLoader.kt`: Study folder (`study_folder`), Favourite pens (`favourite_pens`), and the Finger erase, two-finger tap and three-finger tap switches (`finger_erase`, `two_finger_tap_undo`, `three_finger_tap_redo`), validated strictly.
- `core/.../settings/EraserRingSwitch.kt` and `ScribbleEraseSwitch.kt`: the ring round the Eraser (`hover_dot`) and Scribble to erase (`scribble_erase`), both on unless saved as `false`.
- `core/.../settings/CourseFoldersLoader.kt`: manual Course folder marks and unmarks (`course_marks`, `course_unmarks`), validated strictly, and `course_three_levels_kept`, set once the Course folders of the old three-level default that hold a Revision log have been marked (decision [0011](decisions/0011-course-folders-two-levels-in.md)).
- `core/.../settings/ReceiverAddress.kt`: where instant Send posts to, and new questions and Replies are asked for (`receiver_address`), such as `https://example.test`. Missing or empty means off, and an unusable value turns it off with a warning.
  It must start with `https://` and have no user name, `?` or `#` part. It may have a port and a path; `/send` or `/new` is added to it. The address is never logged.
- `core/.../layout/LayoutLoader.kt`: open Panes, Tabs, Focused Pane and divider as JSON (`layout`); an unreadable value starts empty with a warning in the log.
- `core/.../studyfolder/RecentDocuments.kt`: the last 8 Documents opened (`recent_documents`), read leniently.
- `core/.../studyfolder/UnnamedNotebook.kt`: a new Notebook whose name dialog is still open (`unnamed_notebook`), so a rotation or restart can show it again.
- `panes/SideShare.kt` (app): the width the student left the drag bar at (`side_share_scratch`, below).
- `imports/AddPdf.kt` (app): the PDF picked with Add PDF until its copy ends (`picked_pdf`, its content URI), so a restart can ask for its folder again.

Each Document's last page and zoom are kept separately in the private file `reading_positions`, keyed by the PDF's path (`adapters/settings/SharedPreferencesReadingPositions.kt`). A saved position is fitted to the PDF when it reopens (a page past the end goes to the last page, a zoom outside 1x to 5x is brought inside), and an unreadable one is ignored with a warning in Logcat.

How each Document's scratch panel was left (open or folded, its Question and that Question's scroll) is kept the same way for each Pane in the private file `scratch_views` (`adapters/settings/SharedPreferencesScratchViews.kt`).
A renamed Document starts with the panel closed.
How the page and the scratch panel share the width is one setting for every Document: `side_share_scratch`, the page's share, in `settings` (`panes/SideShare.kt`). Missing or unusable means half.

What the receiver sent for a Document waits in the app's private `received` folder, with the cursor to ask on from, until the sync brings the same files (`core/.../scratch/ReceivedItems.kt`). It isn't in Android's backup.

The Study folder is checked on every start: if it is missing, not a folder or unreadable, the app goes back to the folder picker and says which folder and why. Only folders on the tablet's own storage can be picked, not an SD card or USB drive. Send to Presets live in `_ricknotes/presets.json` in the Study folder (`core/.../presets/PresetsFile.kt`).

Build-time values come from environment variables listed in `.env.example`:

| Variable | Required | What it does |
|----------|----------|--------------|
| `ANDROID_HOME` | no | Where the Android SDK lives. Default `~/Android/Sdk`; `local.properties` (written by the setup script) also points Gradle at it |
| `RICKNOTES_BUILD_NUMBER` | no | `versionCode` and `versionName`. Default 1; CI sets the run number plus 1000 |
| `MAVEN_CENTRAL_COPY` | no | Another server with Maven Central's files, asked before Maven Central. Unset by default; CI's retry of a failed download sets it to Google's copy |
| `RICKNOTES_KEYSTORE_FILE` | for release builds | Path to the release keystore (`.jks`) |
| `RICKNOTES_KEYSTORE_PASSWORD` | for release builds | The keystore's password |
| `RICKNOTES_KEY_ALIAS` | for release builds | The key's alias in the keystore (`ricknotes`) |
| `RICKNOTES_KEY_PASSWORD` | for release builds | The key's password |
| `RICKNOTES_PREVIEW_KEYSTORE_FILE` | for Preview builds | Path to the preview keystore, never the release one |
| `RICKNOTES_PREVIEW_KEYSTORE_PASSWORD` | for Preview builds | The preview keystore's password |
| `RICKNOTES_PREVIEW_KEY_ALIAS` | for Preview builds | The preview key's alias |
| `RICKNOTES_PREVIEW_KEY_PASSWORD` | for Preview builds | The preview key's password |

In CI the keystore comes from the `RICKNOTES_KEYSTORE_BASE64` secret on `main` and `RICKNOTES_PREVIEW_KEYSTORE_BASE64` on a pull request, decoded to a temporary file for the build and deleted after it.

## Pinned versions

Every version is pinned: tools and libraries in `gradle/libs.versions.toml`, Gradle in `gradle/wrapper/gradle-wrapper.properties` (with its checksum), the build JDK in `gradle/gradle-daemon-jvm.properties`, the SDK command-line tools and package revisions in `scripts/setup-android-sdk.sh`.
Those that ticket 99 raised (Gradle, the Android plugin, Kotlin, the Compose BOM, serialization and the ktlint plugin) were the newest stable releases on 2026-12-25, the others on 2026-10-04, checked at the source:

| What | Version | Checked at |
|------|---------|------------|
| Gradle | 9.9.4 | services.gradle.org/versions/current |
| JDK (build toolchain, Temurin via foojay) | 21 | Gradle `updateDaemonJvm` |
| Android Gradle Plugin | 9.5.3 | Google Maven `com.android.tools.build:gradle` |
| Kotlin | 2.5.0 | Maven Central `org.jetbrains.kotlin:kotlin-gradle-plugin` |
| Compose BOM | 2026.12.00 | Google Maven `androidx.compose:compose-bom` |
| Activity Compose | 1.13.0 | Google Maven `androidx.activity` |
| Core KTX | 1.19.1 | Google Maven `androidx.core` |
| Lifecycle | 2.11.0 | Google Maven `androidx.lifecycle` |
| Jetpack Ink (before changing it: decision [0014](decisions/0014-hold-inks-thread-while-it-closes.md)) | 1.0.0 | Google Maven `androidx.ink` |
| AndroidX Webkit (cuts drawings off the network, decision [0015](decisions/0015-drawings-are-cut-off-with-a-dead-proxy.md)) | 1.18.0 (latest stable; checked 2026-12-26) | Google Maven `androidx.webkit` |
| PdfBox-Android (without Bouncy Castle, decision [0008](decisions/0008-export-with-pdfbox-android.md)) | 2.0.27.0 (latest; checked 2026-11-23) | Maven Central `com.tom-roush:pdfbox-android` |
| kotlinx.serialization JSON | 1.13.0 | Maven Central `org.jetbrains.kotlinx:kotlinx-serialization-json` |
| JUnit | 4.13.2 | Maven Central `junit:junit` |
| ktlint / ktlint Gradle plugin | 1.8.0 / 15.0.1 | Maven Central `com.pinterest.ktlint`, Gradle Plugin Portal |
| detekt | 1.23.8 (2.0 is still alpha) | Maven Central and Gradle Plugin Portal |
| foojay toolchain resolver | 1.0.0 | Gradle Plugin Portal (version in `settings.gradle.kts`) |
| SDK platform (Compose 1.13 needs at least 37.1) | API 37.1 (`android-37.1`, revision 1) | `android sdk list --all` |
| Build tools / platform tools | 37.0.0 / 37.0.1 | `android sdk list --all` |
| SDK command-line tools | 23.0 | dl.google.com/android/repository/repository2-3.xml |

The app requires API 36 (Android 16, the tablet's version) and targets API 37. Android lint's "newer version available" checks are off on purpose: a version bump is a reviewed change to these files, not a build that turns red overnight.

### Dependencies

Direct versions in `gradle/libs.versions.toml` and `settings.gradle.kts` are exact, but transitive dependency versions and downloaded artifact bytes are not pinned by version declarations alone.
Because `main`'s build holds the release signing key, every Gradle configuration (settings, build scripts, root, `core`, and `app`) has dependency locking enabled
(`settings-gradle.lockfile`, `buildscript-gradle.lockfile`, `gradle.lockfile`, and each module's `buildscript-gradle.lockfile` and `gradle.lockfile`), and `gradle/verification-metadata.xml` pins the SHA-256 checksum of every resolved artifact and metadata file.

CI (the `ricknotes` job in `.github/workflows/ci.yml`) runs `lintAll`, `test`, `assembleDebug`, `assembleDebugAndroidTest` (compiles the device tests without running them), and on pull requests `assemblePreview`. On `main`, the `ricknotes-sign` job runs `assembleRelease`.
The regeneration must run every one of those tasks, so all configurations are in the lock files and all artifacts have checksums.
They can run in one command or, on a machine short of memory, in several commands one after another: a later run adds its entries and keeps the ones already written.

After changing a version in `gradle/libs.versions.toml` (or the settings plugin in `settings.gradle.kts`), refresh both the lock files and `gradle/verification-metadata.xml` from `projects/ricknotes/` on Linux x86-64 (so native artifacts such as `aapt2` match CI):

```bash
export GRADLE_USER_HOME="$(mktemp -d)"
rm -f gradle/verification-metadata.xml
./gradlew --write-locks --write-verification-metadata sha256 \
  --no-configuration-cache --rerun-tasks \
  lintAll test assembleDebug assembleDebugAndroidTest assembleRelease assemblePreview
```

The empty `GRADLE_USER_HOME` makes Gradle download and read every file, as CI's fresh runner does.
With a warm cache it skips parent POMs and BOM modules it has already read, leaves their checksums out, and CI then fails verification.
`rm -f gradle/verification-metadata.xml` clears old-version entries before regenerating;
`--no-configuration-cache --rerun-tasks` prevents cached tasks from skipping resolution.
Without their signing variables exported, `assembleRelease` stops at `checkReleaseSigning` and `assemblePreview` at `checkPreviewSigning`; add `-x checkReleaseSigning -x checkPreviewSigning` to refresh lock files and checksums without loading a key.

Then verify the build passes offline with the new files, and online from a second empty Gradle home, as CI runs it:

```bash
./gradlew lintAll test assembleDebug assembleDebugAndroidTest --offline
GRADLE_USER_HOME="$(mktemp -d)" ./gradlew lintAll test assembleDebug assembleDebugAndroidTest
```

Review the diff in the `*.lockfile` files and `gradle/verification-metadata.xml` and commit them with the version change.
