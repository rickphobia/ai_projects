# Pen test screen

Source: ticket `06-pen-test-screen.md`; `projects/ricknotes/docs/how-it-works.md` (Pen buttons); `projects/ricknotes/app/src/main/kotlin/com/rickphobia/ricknotes/diagnostics/PenTestScreen.kt`.

## What it does

Long-pressing the `Settings` title opens a hidden diagnostic screen (`Pen test`) that displays raw stylus touch, hover, pressure, button, and key events newest first and logs them to logcat only (never to the shareable log file).

## Drive

1. Open Settings and hold the `Settings` title for 0.9 s.
2. In the grey area on the left, send a stylus swipe and a cancelled stroke ([Pen and touch](../SKILL.md#pen-and-touch)). The rows and the `pen test:` lines in logcat show `tool=STYLUS` and `ACTION_CANCEL`.

**Only on the tablet:** hover, the side button and real pressure, which this screen is mostly for.

## Evidence

A screenshot of the rows and the `pen test:` lines from logcat. For the tablet part, draw, hover and press the pen's button there and read the rows.

## Cleanup

Tap `Back` to leave the Pen test screen.
