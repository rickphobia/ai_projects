# 86: One Undo and Redo, and a drag bar between the page and the scratch pad

**What to build:** The scratch panel loses its own Undo and Redo. The pair in the toolbar acts on the side the student used last,
the page or the Question showing, and is grey when that side has nothing to undo. With the panel folded it is the page.
The two histories stay separate, and a two- or three-finger tap still acts on the side it is made on.
A bar between the page and the panel drags to share out the width, and a double-tap makes both equal. The width is remembered, one for every Document.
The page keeps its place and zoom meanwhile, and a Question's picture on Send is the same at every width.
Spec: `docs/specs/tutor-and-chapters.md`, story 3 and "Scratch pad".

**Blocked by:** 81

**Status:** done

**Touches:** app-viewer, app-panes

**Effort:** medium

- [x] Undo picks the side used last, or the only one showing (tested)
- [x] The bar's limits, on a wide and a narrow screen, and the remembered width (tested)
- [x] A zoomed page keeps the same part at its left edge when its width changes (tested)
- [x] On the emulator, in `y1s1/circuit`: write on the page, then the Question, and Undo three times; the other way round; with Eraser and Lasso; after a change of Question; after folding; in a split
- [x] On the emulator: drag to both ends, double-tap, restart the app, turn the screen; the pen on the bar, across it, and beside a palm that rests on it (device test `SideBySideTest`)
- [x] On the emulator: Send at the narrowest and the widest gives the same picture, byte for byte
- [x] On the emulator: an update from an older build changes no ink and starts at half

**Owner steps:** none: covered on the emulator.
