# Palm rejection and finger gestures

Source: tickets `14-palm-safety-and-gestures.md` and `28-two-finger-swipe-zooms.md`; `projects/ricknotes/docs/how-it-works.md` (`HandRejection`, `TouchThresholds`); `projects/ricknotes/docs/debugging.md`.

## What it does

Resting a palm never draws or erases: finger touches are ignored while the stylus hovers and for 0.5 s after it lifts, or when contact width exceeds 15 mm. One finger scrolls (or erases whole strokes when `Finger erase` is on), two fingers scroll and pinch-zoom, and optional two- and three-finger taps undo and redo.

## Drive

Every touch here goes through [`touches.sh`](../SKILL.md#pen-and-touch). Open a PDF as in `open-a-pdf.md` first.

1. **Palm beside the pen:** `touches.sh 500 palm:1500,1300 pen:800,600-1200,700`, then with the pen first and the palm sliding. Each adds one whole stroke, and logcat says `touch N ignored: …`.
2. **Palm alone:** `touches.sh 400 palm:1500,1300-1500,700` neither scrolls nor marks.
3. **Finger switches:** in Settings, scroll down and turn on `Finger erase`, `Two-finger tap to undo` and `Three-finger tap to redo`. `Back` has scrolled away by then: use `input keyevent BACK`.
4. Draw a stroke. `touches.sh 60 800,700 1000,700` undoes it, and a third touch (`1200,700`) redoes it. With `Finger erase` on, `touches.sh 400 1100,1100-1100,1300` across it erases it.
5. **A palm on the other Pane, the toolbar or the tree,** and a palm that lifts or is cancelled mid-stroke: `PalmElsewherePenTest`, `PalmFirstPenTest`, `FingerElsewherePenTest` and `CancelledPenTest`.

**Only on the tablet:** a real hand. The emulator can't show whether the tablet sends pen and palm as one gesture.

## Evidence

Stroke counts from the Ink file after each step, and the `touch N ignored: …` lines.

## Cleanup

Turn the finger switches off again. Remove the test folder and shut down as in `open-a-pdf.md`.
