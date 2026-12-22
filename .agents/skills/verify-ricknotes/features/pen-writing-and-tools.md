# Pen writing, toolbar tools, undo/redo and Lasso

Source: tickets `08-first-ink.md`, `11-pens-and-highlighter.md`, `12-eraser-undo-redo.md`, `13-lasso.md`, `15-polished-document-screen.md`, and `16-floating-lasso-menu.md`; `projects/ricknotes/docs/how-it-works.md` (`InkLayer`, `DocumentTouch`, `PenToolbar`, `LassoMenu`).

## What it does

The stylus draws low-latency pressure-sensitive strokes with Jetpack Ink in black, blue, red or green pen or highlighter (tapping the active pen cycles Favourite pens), erases whole strokes with the Eraser, selects/moves/deletes strokes with the Lasso and floating Lasso menu, and undoes/redoes steps per Tab.

## Drive

Needs the tablet: not checkable on the emulator. `TouchInterpreter` accepts only `TOOL_TYPE_STYLUS` for drawing, pen erasing, and Lasso selection; `adb -s "$serial" shell input` sends finger events, and low-latency front-buffer ink feel and stylus pressure require the real pen on the tablet.

## Evidence

On the tablet (Preview or release build), verify each pen colour, highlighter transparency, stroke eraser, Lasso move/delete, and Undo/Redo on a test copy of the Study folder; record the result in the PR or ticket.

## Cleanup

No emulator resources are used. On the tablet, discard any throwaway strokes on the test Study folder copy.
