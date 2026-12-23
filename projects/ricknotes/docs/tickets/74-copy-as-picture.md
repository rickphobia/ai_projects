# 74: Copy a Lasso area as a picture, paste it, or start a new page with it

**What to build:** Take part of a page elsewhere, or work on it on a fresh page.
**Copy as picture** in the Lasso menu puts the loop's area, with its ink and Pictures, on Android's clipboard as a PNG.
**Paste** in the page menu, and where a finger is held on a page, places the clipboard's picture there as a Picture, selected so the pen can move and resize it. Pictures copied in other apps work too.
**Copy to new page** adds a blank page after this one with the area at its top and scrolls to it, also when zoomed in, as one undo step. It leaves the clipboard alone.
Android shows a notice when an app reads the clipboard, so it is read only when Paste is tapped. Whether to offer Paste comes from the clip's description.
A failed copy or paste changes nothing and says so. Holding a finger never gets in the way of the pen, the Lasso or scrolling.
Spec: `docs/spec.md`, milestone 8.

**Blocked by:** 71, 73 and 85 (the touch layer)

**Status:** done

**Touches:** core-session, core-ink, core-touch, app-snip, app-viewer, app-ink

**Effort:** high

- [x] Copy as picture makes a PNG of the loop's box, with ink and Pictures (device test)
- [x] Paste places one Picture at the pressed spot from a stand-in clip, and saves it straight away (device test)
- [x] Copy to new page adds one page with one Picture, and a single Undo removes both (tested)
- [x] A clip that isn't a picture, an unreadable one and a failed copy change nothing (device test)
- [x] Only one finger kept still is held: not a palm, a scroll, an erase, two fingers, or any finger while the pen is near (tested)
- [x] On the emulator, in `y1s1/circuit`: copy, paste and new page at 0.5x, 1x and 3x, in a split, in a Notebook Chapter and on an Inserted page, with undo and redo
- [x] On the emulator: a copied area pastes into another app, and a picture copied in another app pastes into RickNotes
- [x] On the emulator: a finger or palm resting while the pen writes never opens Paste, and the strokes stay whole, also one written right before a held finger or Paste
- [x] On the emulator: the app killed right after a paste, and close and reopen, keep the Picture
- [x] On the emulator: Export with ink and Save a copy show it
- [x] On the emulator: an update from an older build leaves the notes in it as they were

**Owner steps:** none: covered on the emulator.
