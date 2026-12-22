# Palm rejection and finger gestures

Source: tickets `14-palm-safety-and-gestures.md` and `28-two-finger-swipe-zooms.md`; `projects/ricknotes/docs/how-it-works.md` (`HandRejection`, `TouchThresholds`); `projects/ricknotes/docs/debugging.md`.

## What it does

Resting a palm never draws or erases: finger touches are ignored while the stylus hovers and for 0.5 s after it lifts, or when contact width exceeds 15 mm. One finger scrolls (or erases whole strokes when `Finger erase` is on), two fingers scroll and pinch-zoom, and optional two- and three-finger taps undo and redo.

## Drive

Needs the tablet: not checkable on the emulator. Stylus hover proximity, contact width (`getTouchMajor`), palm rejection while writing, and simultaneous multi-finger taps require real stylus and capacitive touch hardware on the tablet.

## Evidence

On the tablet, test writing with a resting hand, toggling `Finger erase`, and two-/three-finger taps; check `RickNotes` debug logcat (`touch N ignored: ...`) if tuning `TouchThresholds`.

## Cleanup

No emulator resources are used. Reset `Finger erase` and tap gesture switches to your preferred settings on the tablet.
