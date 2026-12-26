# RickNotes debugging and recovery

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
- **The app closes on its own and the log has no "crashed on thread":** it died in Android's own code; `adb logcat -b crash` has the trace. `RenderThread` in it, after "closed an Ink page in the middle of a draw" or "no Ink thread to hold" in the log, is decision [0014](decisions/0014-hold-inks-thread-while-it-closes.md)'s crash.
- **Memory grows with every page opened:** `adb shell dumpsys meminfo com.rickphobia.ricknotes` shows it, and `adb
  shell ps -T -p <pid>` lists the `CanvasIn...` threads Ink draws on. A handful is normal; one more with every switch
  is decision [0014](decisions/0014-hold-inks-thread-while-it-closes.md)'s fault again. To see
  what holds the pages, take a heap dump (`adb shell am dumpheap -g com.rickphobia.ricknotes /data/local/tmp/app.hprof`)
  and look for the way from a GC root to `QuestionView`. An `InProgressStrokesView` without a parent is expected there.
- **Stuck on the "All files access" screen:** turn the setting on for this app (RickNotes and RickNotes Preview are listed separately), then press Back.
- **"The Study folder ... does not exist" on start:** the folder was renamed, moved or deleted; pick it again.
- **A PDF shows "Can't open ...":** the message says why. "password-protected": remove the password in another app (RickNotes doesn't ask for one). "damaged or not a PDF": Android's PDF reader couldn't parse it; check it opens elsewhere. Logcat has the underlying error. Page open and render times are logged at debug level (`adb logcat RickNotes:D '*:S'`), with "(part)" for the sharp part of a zoomed page.
- **Ink missing after reopening:** the log (logcat, or "Share log") has "loaded N strokes for <file>" on open and "saved <file>.ink.json: B bytes in T ms" after each save; "save failed" lines (error level) give the reason. Check that `<file>.ink.json` is beside the PDF and was moved with it.
- **"Not saved" stays up:** saves keep failing; the "save failed" line in the log says why (full storage, no permission to the folder). The ink is kept in memory and saved as soon as a retry works, even after the Document is closed (log: "closed <file> with ink not yet saved"); but if Android stops the app first it is lost, so fix the cause before leaving the app.
- **"can't be read ... open read-only":** the Ink file is damaged or from a newer app version. It is left untouched; copy it somewhere safe before doing anything else, then follow [Getting old ink back](#getting-old-ink-back).
- **A `.ricknotes.old` file appeared beside an Ink file or `revision_log.json`:** the app found the file changed on disk at a save and kept what was there (see "Files changed on disk while open" above). The log has "<file> changed on disk since it was read; kept it as <copy>". For an Ink file, open the Document and pick Keep mine or Keep the other; for a Revision log, compare the two and delete the copy you don't need by hand.
- **"The sync app made a Conflict copy":** pick Keep mine or Keep the other (see "Conflict copies" above); the pen waits for that. The log has "found Conflict copy <name>" on open and "Conflict copy <name>: kept mine" (or "kept the other") after. If a choice fails, the message under the warning says why and nothing has moved. If FolderSync names its copies in a way the warning misses, a copy that ends in `.pdf.ink.json` shows in the tree as Orphaned ink instead; record its real name here and widen `InkFileStore.conflictCopies`.
- **The pen doesn't draw:** on a read-only Document it never does (see above). Otherwise a stroke starts only on a page, not in the grey gap beside or between pages (Logcat at debug level says "pen down outside any page"). Only a stylus draws; the pen test screen shows which tool type the tablet reports.
- **A stroke made right after switching Questions is missing or shows late:** the log has "kept N pen strokes for a page that took X ms to come", or "dropped N pen strokes made before their page came" with the reason.
- **A finger doesn't scroll or erase, or a palm does:** every finger the touch interpreter rejects is logged at debug level with its reason (`adb logcat RickNotes:D '*:S'`): "touch N ignored: the pen is near or just lifted", or "contact X mm is wider than a fingertip (15.0 mm)". If real fingertips are rejected for size, or palms get through, tune `maxFingertipMm` or `penLockoutMs` in `core/.../touch/TouchThresholds.kt` from the sizes logged. A finger landing within half a second of the pen lifting is meant to be ignored.
- **A zoomed page stays blurry:** the sharp part is drawn only once the view has been still for 250 ms; Logcat should then show a "(part)" render for each page on screen. A "Can't draw page" error there means `PdfRenderer` failed on it, and the stretched page stays.
- **A Document reopens at the wrong place:** Logcat logs "reopening <file> at page N, zoom Z" on open. Positions are keyed by the PDF's path: a rename or move in the app carries them, but a PDF renamed or moved outside the app starts at page 1.
- **"Sent by sync" on every Send:** the log has "instant Send of Q<n>:" with the reason. `UnknownHostException` or `ConnectException`: the tablet can't reach the address in Settings → Instant Send. `SSLHandshakeException`: its certificate isn't one Android trusts.
  `SocketTimeoutException`: no answer in 5 seconds. `HTTP <number>`: the receiver answered and refused. The Send marker is written either way.
- **No new Version on open:** none is taken when the Ink file is the same as the newest Version; Logcat at debug level says "no Version of <file> on open: same as the newest".
- **`SDK location not found`:** run `scripts/setup-android-sdk.sh`, or set `ANDROID_HOME`.
- **`Release signing is not configured: set ...` or `Preview signing is not configured: set ...`:** the build needs the named variables; see [Signing key](../README.md#signing-key). In CI, a missing `RICKNOTES_KEYSTORE_BASE64` (on `main`) or any missing `RICKNOTES_PREVIEW_*` secret (on a pull request) fails the signing step with its own message.
- **No Preview link on a PR:** the `ricknotes-preview` job in the PR's `ci` run publishes it; check that run's log. A PR that doesn't touch `projects/ricknotes/` doesn't run it.
- **Obtainium finds no update or the wrong app:** check the app's **Filter release titles by regular expression** is `^ricknotes-v[0-9]+$` and **Include prereleases** is off.
  A merge alone offers nothing: see [Put a version on the tablet](../README.md#put-a-version-on-the-tablet).
- **"App not installed" on an update:** the APK is signed with a different key from the installed app (a debug build, a new key, or a Preview from before 24 Dec 2026); uninstall first.
- **`Plugin [id: ...] was not found in any of the following sources`, though its version didn't change:** a download
  server refused or was down; Gradle hides which. In CI, look for "Maven Central answers": 429 is too many requests,
  5xx a fault there, 000 no answer. The retries ask Google's copy of Maven Central, so a failure after them points
  to the Gradle Plugin Portal or Google's own server: run the job again later.
- **`Cannot find a Java installation ... matching {languageVersion=21}`:** Gradle couldn't download the JDK (offline?). Install a JDK 21 and rerun.
- **`core must stay free of Android`:** something in `core` imports `android`/`androidx` or depends on an Android library. Move that code into an adapter in `app`.
- **ktlint failures:** `./gradlew ktlintFormat` fixes most of them.
