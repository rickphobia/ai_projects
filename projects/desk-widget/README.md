# Desk

Tasks and Desk are two Android home-screen widgets for the owner of a control desk. Only the public door needs to be reachable from the widgets.

## Status

**In progress.** Ticket 01 covers pairing, both read-only views, tabs, clearing filters and refresh. Controls for future boxes open settings. Real-door acceptance and launcher sizing still need checking.

## Requirements

Linux, Bash, JDK 21, curl, unzip, ShellCheck and an Android 12 (API 31) or newer phone or emulator. Pairing needs access to the private desk page once.

## Setup

Run these commands from this folder.

```bash
cp .env.example .env
# Set your own addresses in .env before building.
set -a
source .env
set +a
scripts/setup-android-sdk.sh
```

### Pinned versions

The wrapper, Gradle JVM file and `gradle/libs.versions.toml` pin the build. The dependency locks and verification metadata are still copies from the project this setup came from, and WorkManager is not in them, so the build fails until they are refreshed once with internet access. Run the command below, review the diff and check the new checksums.

The new direct dependency is `androidx.work:work-runtime:2.10.1`. The app also uses the JSON library already pinned for core.

```bash
./gradlew --write-locks --write-verification-metadata sha256 :app:dependencies lintAll test assembleDebug
```

## Run

```bash
./gradlew installDebug
```

Open Desk. On the private network open the desk's Door page, switch it on and make a phone code. Enter it within ten minutes. Add either widget from settings or the launcher. Turn the private network off and refresh each widget. Check both tabs, an offline refresh, and recovery. Check 300, 369 and 412 dp widths at font scales 1.0 and 1.3, including ten Desk lines at 302 dp height.

## Test

```bash
./gradlew lintAll test assembleDebug
shellcheck scripts/*.sh scripts/tests/*.sh
for test in scripts/tests/*.test.sh; do "$test"; done
```

## Configuration

| Variable | Required | Purpose |
|---|---|---|
| DESK_WIDGET_DOOR_URL | For live calls | HTTPS base ending in /door/ before v1/ |
| DESK_WIDGET_PAGE_URL | For live page links later | HTTPS queue page |
| DESK_WIDGET_BUILD_NUMBER | No | Increasing version code and name, default 1 |
| ANDROID_HOME | No | SDK path, defaults to ~/Android/Sdk |
| ANDROID_SDK_ROOT | No | Fallback for the core Android API check |
| RETRY_WAITS | No | Download retry delays in seconds |
| MAVEN_CENTRAL_COPY | No | Mirror set by the download retry script |

Both packaged default hosts use the reserved .invalid domain. Only debug builds permit HTTP to the emulator host 10.0.2.2. Use the canonical base path because redirects are refused and the path is signed.

### Signing key

For `./gradlew assembleRelease`, export DESK_WIDGET_KEYSTORE_FILE, DESK_WIDGET_KEYSTORE_PASSWORD, DESK_WIDGET_KEY_ALIAS and DESK_WIDGET_KEY_PASSWORD locally. The APK signing key stays at home. Each phone creates a separate non-exportable request key on pairing.

## How it works

WorkManager schedules one network-constrained 15-minute job while widgets are placed. Manual loads run as unique jobs per feed. Desk requests a fresh reading and polls while it is pending. Failed loads preserve the last answer and turn the age orange. The task collection is bounded to 100 rows including headings to limit launcher transactions.

## Folder layout

- `core/src` contains the wire models, signature protocol, presenters, sizing, cache state and JVM tests.
- `app/src` contains the Android adapters, settings, workers and RemoteViews.
- `scripts` contains SDK setup and download retry tooling.

## Debugging

Use `adb logcat -s DeskWidget` for call outcomes and elapsed milliseconds. For a clock error enable automatic date and time. If refused, check the door and paired phones. Forgetting deletes local data and the key. Remove the old phone on the desk before pairing again.

## Decisions

See [the decision records](docs/decisions/) for RemoteViews and local release signing.
