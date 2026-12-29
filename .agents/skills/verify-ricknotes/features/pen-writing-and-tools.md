# Pen writing, toolbar tools, undo/redo and Lasso

Source: tickets `08-first-ink.md`, `11-pens-and-highlighter.md`, `12-eraser-undo-redo.md`, `13-lasso.md`, `15-polished-document-screen.md`, and `16-floating-lasso-menu.md`; `projects/ricknotes/docs/how-it-works.md` (`InkLayer`, `DocumentTouch`, `PenToolbar`, `LassoMenu`).

## What it does

The stylus draws low-latency pressure-sensitive strokes with Jetpack Ink in black, blue, red or green pen or highlighter (tapping the active pen cycles Favourite pens), erases whole strokes with the Eraser, selects/moves/deletes strokes with the Lasso and floating Lasso menu, and undoes/redoes steps per Tab.

## Drive

Pen input and its traps: [Pen and touch](../SKILL.md#pen-and-touch).

1. Open a PDF as in `open-a-pdf.md`. Draw with each pen and the `Highlighter`, and wait 3 s. Count the strokes in `<pdf>.ink.json`.
2. `Eraser`: one pen swipe across a stroke removes it. `Undo` and `Redo` bring it back and take it away.
3. `Lasso`: draw a loop round a stroke with `motionevent`. Drag the selection, resize it by its bottom-right corner
   (on a page and on a Question), recolour and delete it, and undo each. Drag a selection (including a Picture inside
   the loop) across to the next page and hold near the top or bottom edge to confirm edge scrolling while still and
   stopping at lift. On a Notebook with two Chapters, tap `Move` in the Lasso menu, turn to the other Chapter
   (confirm the menu stays visible at top centre with the chip and hint), and tap with the pen to place the selection
   there; undo once. After the pen lockout, tap a finger outside the selection to let go.
4. Cut a stroke from one side and paste it on another, cut that pasted stroke again and paste it elsewhere on the
   second side (or on a third side), then tap `Undo` on the first side; confirm the stroke is back on the first side
   only and no copy stays behind.
5. In a split, move a stroke on the left, cut it and paste it on the right, then tap `Undo` twice on the left: confirm
   `Redo` on the right lights up after the first tap and goes grey after the second. Tap `Redo` on the left and confirm
   `Redo` on the right lights up again.
6. Repeat what your change touches at 0.5x and 3x, in both Panes of a split, on a scratch Question and in a Notebook.

**Cancelled gestures** (Android can take a touch away). After each, make the same gesture normally: only that one counts.

| Cancelled | Must happen | How |
|---|---|---|
| Pen or Highlighter stroke, alone | Ink file unchanged | `motionevent` … `CANCEL` |
| Eraser pass | Nothing erased | the same |
| Lasso loop | Nothing selected | the same |
| Finger scroll | The next scroll works | the same, with `touchscreen` |
| Pen beside a resting palm, or just after the palm lifts | Stroke dropped | `CancelledPenTest`, `PalmFirstPenTest` |
| The palm only, before or after the pen lands | Stroke whole | the same tests |

Try them on a Document page, a scratch Question and the Redo pad in Review. CI only compiles those device tests: run them yourself, each in its own process.

**Only on the tablet:** how the ink feels, real pressure, hover and the pen's side button.

## Evidence

Screenshots of the ink, the selection and its menu, and the stroke counts from the Ink file before and after each step.

## Cleanup

Remove the test folder and shut down as in `open-a-pdf.md`.
