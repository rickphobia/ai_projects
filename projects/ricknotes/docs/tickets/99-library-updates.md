# 99: The eight library updates of PR #360

**What to build:** Dependabot's #360 raises Gradle, the Android plugin, Kotlin (3 entries), Compose, serialization and the ktlint plugin. Its checks fail because the bot refreshes neither the lock files nor the checksums. Do it by hand, and prove that notes are read and written as before.

| What | From | To |
|---|---|---|
| Gradle | 9.8.0 | 9.9.4 |
| Android Gradle Plugin | 9.4.1 | 9.5.3 |
| Kotlin and its two plugins | 2.4.20 | 2.5.0 |
| Compose BOM | 2026.09.00 (1.12.1) | 2026.12.00 (1.13.1, Material 3 1.5.0) |
| kotlinx.serialization | 1.11.0 | 1.13.0 |
| ktlint Gradle plugin | 14.2.0 | 15.0.1 |

**Also here:** `compileSdk` goes from 37.0 to 37.1, which Compose 1.13 demands. It only chooses what the code is compiled against: `targetSdk` and `minSdk` are unchanged.

- The build had ignored the minor version. The script's own `compileSdkMinor` was hidden, inside `android { }`, by the plugin's property of that name, so every build used 37.0. It is now `platformMinor`.

**Not here:** Jetpack Ink stays at 1.0.0 (decision [0014](../decisions/0014-hold-inks-thread-while-it-closes.md)). Newer Activity, Core and Lifecycle releases weren't in #360.

**Breaking changes read, and what applies:**

- **Serialization:** 1.12.0 wrapped exceptions in a new type, and 1.13.0 takes that back. We go straight to 1.13.0.
- **Compose:** lists now prepare up to half a screen of rows ahead. A drag starts at once when its touch was already taken. A text field waits for its window's focus before the keyboard opens. The device tests cover pages, drags and typing. Text fields with `value` and `onValueChange` are deprecated in Foundation, and still work.
- **Kotlin:** the compiler has a new warning about unused return values. It names 24 places in code that was already there and behaves as before; none was changed. No other change on its list touches this code.
- **Gradle, the Android plugin, ktlint:** nothing applies.

**Blocked by:** none

**Status:** done

**Touches:** the build files only

- [x] `lintAll test assembleDebug assembleDebugAndroidTest`, and the release and preview builds, pass from an empty Gradle home
- [x] All device tests pass on the emulated tablet
- [x] The 1,690 files `core`'s tests save are byte for byte the same with the old and the new libraries, random IDs aside
- [x] An update over the old build, in `y1s1/circuit` with ink on a page and two Questions: opening changes no file
- [x] On the updated app: write, Lasso, Undo, Eraser, switch Questions and Tabs, split, pen with the palm down first
- [x] **Export with ink** gives the same page from the old and the new build
- [x] Size and cold start, debug build:

| | Before | After |
|---|---|---|
| APK | 45.6 MB | 49.2 MB |
| Cold start on the emulator, median of 10 | 4.6 s | 4.1 s |
