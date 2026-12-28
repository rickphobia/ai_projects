# Desk

Tasks and Desk are two Android home-screen widgets for the owner of a control desk. Only the public door needs to be reachable from the widgets.

## Status

**In progress.** Tickets 01 and 02 are built. Ticket 03 (Needs you, UnifiedPush notifications, who works on a card,
and `Calm it down`) has round 2 fixes written in code. Still open: regenerating locks and checksums for
`org.unifiedpush.android:connector:3.2.0`, running Gradle/lint/tests on a build machine, trying each change against a
real door on the emulator, and trying each button and notification once on the owner's phone.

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

The wrapper, Gradle JVM file and `gradle/libs.versions.toml` pin the build. Gradle checks the committed dependency locks and SHA-256 verification metadata during normal builds. Only regenerate them when changing dependencies. Review the lock changes and verify new checksums before committing.

```bash
./gradlew --write-locks --write-verification-metadata sha256 :app:dependencies :core:dependencies lintAll test assembleDebug
```

## Run

```bash
./gradlew installDebug
```

Open Desk. On the private network open the desk's Door page, switch it on and make a phone code. Enter it within ten minutes. Add either widget from settings or the launcher. Turn the private network off and refresh each widget.

Tap anything on a widget: its box opens beside the tapped place. A tap outside it or Back closes it. Settings opens only to pair, when this phone is refused, and from a long press on the app's icon; a tap on the icon opens the desk's page once paired. The page needs the private network.

To check by hand:

- Both tabs, an offline refresh and recovery, and the message when the very first load fails.
- 300, 369 and 412 dp widths at font scales 1.0 and 1.3, including ten Desk lines at 302 dp height.
- A box from the top row, from the last row of the list, and with the keyboard open (New idea).
- A change with the network off: the widget goes back and the box says that the result isn't known.
- Off, Use it all and a saved refill: the first tap only changes the label, for 5 seconds.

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
| DESK_WIDGET_PAGE_URL | For "Open the desk's page" | HTTPS queue page |
| DESK_WIDGET_BUILD_NUMBER | No | Increasing version code and name, default 1 |
| DESK_WIDGET_KEYSTORE_FILE | For a release | The owner's keystore, outside this checkout |
| DESK_WIDGET_KEYSTORE_PASSWORD_FILE | For `scripts/release.sh` | A file whose first line is the keystore's password |
| DESK_WIDGET_KEY_ALIAS | No | Which key, in a keystore with more than one |
| ANDROID_HOME | No | SDK path, defaults to ~/Android/Sdk |
| ANDROID_SDK_ROOT | No | Fallback for the core Android API check |
| RETRY_WAITS | No | Download retry delays in seconds |
| MAVEN_CENTRAL_COPY | No | Mirror set by the download retry script |

An empty address counts as unset. Both packaged default hosts use the reserved .invalid domain. Only debug builds permit HTTP to the emulator host 10.0.2.2. Use the canonical base path because redirects are refused and the path is signed.

### Signing key

The owner's key stays at home, so a release has two steps.

1. Build it on any machine with a throwaway key: `./gradlew assembleRelease`, with DESK_WIDGET_KEYSTORE_FILE, DESK_WIDGET_KEYSTORE_PASSWORD, DESK_WIDGET_KEY_ALIAS and DESK_WIDGET_KEY_PASSWORD naming that throwaway key, and DESK_WIDGET_BUILD_NUMBER higher than the last release's.
2. Sign it again on the owner's machine:

```bash
export DESK_WIDGET_KEYSTORE_FILE=/path/to/owner.keystore
export DESK_WIDGET_KEYSTORE_PASSWORD_FILE=/path/to/password-file
scripts/release.sh 7 app-release.apk desk-7.apk
```

The script refuses another app, another build number and a debug build. It signs with `apksigner`, which reads the password from the file, and checks the result with `apksigner verify`. The password is never on a command line or in the output. A keystore whose key has a password of its own isn't supported.

Each phone creates a separate non-exportable request key on pairing.

## How it works

WorkManager schedules one network-constrained 15-minute job while either widgets are placed or notifications are
switched on; it refreshes placed widgets, loads `needs`, sends any unsent wake address, and syncs notifications.
Manual loads run as unique jobs per feed (tasks loads also fetch `needs`), and a box that opens on data older than a
minute (or any `Needs you` box) asks for it again. A UnifiedPush wake ignores its payload and runs one expedited
unique worker (`APPEND_OR_REPLACE`) to fetch `needs` and `tasks`. Unsent wake addresses (including `""` when
switching off) are retried on every refresh, on pairing, and when Settings opens until the door accepts them. Refresh
on Desk requests a fresh reading and polls while it is pending; an accepted `Needs you` answer still saying `sending`
polls `needs` after 5, 10, 20 and 20 seconds and syncs notifications.

Failed loads preserve the last answer and turn the age orange. A 404 for `needs` from an older door leaves the group hidden without turning Tasks orange. The task collection is bounded to 100 rows including headings to limit launcher transactions.

**A change** is written to `guess.json`, apart from the desk's last answer in `state.json`. Widgets and boxes draw
the answer with that guess on top. An answer tapped in a `Needs you` box waits 5 seconds with an `Undo` button showing
the owner's answer (cut at 40 chars with `…`) before leaving; stopping the app during those seconds cancels it and
sends nothing. Notification quick-answer buttons send immediately and show `Sending…`; if blocked, refused, unclear,
or stopped, the notification returns with the reason (or cancels with a toast if the row is gone). A worker marks the
change as sent, sends it once, and ends it in one of three ways:

| What came back | What happens |
|---|---|
| The desk's answer | It replaces the stored one |
| A refusal (400, 403, 404, 409, 429) or 503 | The guess goes, and the box says why |
| 500, no answer, an answer that isn't the door's, or the app was stopped | The guess goes and the desk is read again. The change is never sent again by itself |

One change is on its way at a time. A saved refill carries a random `press`, which stays the same until the desk gives a clear answer, so a second try can't use a second refill.

**A box** is `BoxActivity`, transparent and over the home screen. `core` says what is in it and what each tap sends; the app only draws that. Its place comes from the tapped view's bounds, which the launcher can only add to a mutable `PendingIntent`.

## Folder layout

- `core/src` contains the wire models, signature protocol, changes with their guesses and outcomes, the boxes, presenters, sizing, cache state and JVM tests.
- `app/src` contains the Android adapters, settings, the box, workers and RemoteViews.
- `scripts` contains SDK setup, download retry tooling and release signing.

## Debugging

Use `adb logcat -s DeskWidget` for call outcomes and elapsed milliseconds. Titles, questions, typed words, answers
and push endpoints are never logged. For a clock error enable automatic date and time. If refused, check the door and
paired phones. Forgetting deletes local data, unregisters wake-ups, and removes the key. Remove the old phone on the
desk before pairing again.

## Decisions

See [the decision records](docs/decisions/) for RemoteViews, local release signing and UnifiedPush.
