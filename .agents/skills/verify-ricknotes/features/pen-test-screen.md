# Pen test screen

Source: ticket `06-pen-test-screen.md`; `projects/ricknotes/docs/how-it-works.md` (Pen buttons); `projects/ricknotes/app/src/main/kotlin/com/rickphobia/ricknotes/diagnostics/PenTestScreen.kt`.

## What it does

Long-pressing the `Settings` title opens a hidden diagnostic screen (`Pen test`) that displays raw stylus touch, hover, pressure, button, and key events newest first and logs them to logcat only (never to the shareable log file).

## Drive

Needs the tablet: not checkable on the emulator. Observing real stylus tool types, hover state, pressure curves, and hardware side-button events requires the Lenovo Xiaoxin Stylus on the tablet.

## Evidence

On the tablet, open Settings, long-press `Settings`, draw/hover/press pen buttons in the grey area, and check the listed rows or `adb -s "$serial" logcat RickNotes:D '*:S'` (using the tablet's serial from `adb devices`).

## Cleanup

No emulator resources are used. Tap `Back` to leave the Pen test screen.
