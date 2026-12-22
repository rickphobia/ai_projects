# 73: The Lasso changes colour and size, and a grey pen

**What to build:** The Lasso only moves and deletes strokes. Let it recolour and resize them too, and add a grey pen.
A row of pen colours in the floating Lasso menu gives every selected stroke that colour. Dragging the bottom-right corner of the selection's box scales the strokes, points and width, from the opposite corner. Each is one undo step.
Grey is a fifth pen colour, at the end of the default Favourite pens. A list the owner has already edited stays as it is, with grey offered to add. The Ink file keeps its format.
Recolouring never adds a Red mark: strokes made red go in the Ink file's list of hidden strokes until the recolour is undone. A stroke recoloured away from red stops counting as one, and Entries already in the Revision log stay as they are.
A highlighter stroke keeps its transparency in any colour.
**Pictures:** a loop never selects a Picture, so a selection holds strokes or one tapped Picture, never both. A Picture still moves, resizes by its own corner and has no colours. Recolouring or resizing strokes over a Picture leaves it alone.
**Questions:** the Lasso menu on a scratch Question has the colours too. Resizing is left out there on purpose: its drawing and touch code is being changed by ticket 77, so the corner would be a ticket after that one.
Spec: `docs/spec.md`, stories 21, 24 and 40.

**Blocked by:** 66 and 69

**Status:** ready

**Touches:** core-session, core-ink, app-ink, app-toolbar, app-viewer (the Question's Lasso menu)

**Effort:** medium

- [ ] Recolour and resize of three strokes: undo and redo each, save and reopen with the same result (tested)
- [ ] A recoloured red stroke leaves the Red marks, and strokes made red never become one, also after redo and reopening (tested)
- [ ] An Ink file from before this ticket opens and isn't written until edited (tested), and the app from before this ticket opens a file with grey ink and shows it (emulator)
- [ ] A resize stops at the page's edges and at a smallest and largest size (tested)
- [ ] On the emulator, in `y1s1/circuit`: recolour and resize Pen and Highlighter strokes at 1x, 0.5x and 3x, in a split, in a Notebook Chapter and near a page's edge, with undo and redo
- [ ] On the emulator: close and reopen, and kill the app just after a resize; the ink is whole each time
- [ ] On the emulator: Export with ink and Save a copy show the new colour and size
- [ ] On the emulator: update from the version before with notes already written; they are unchanged and can be recoloured and resized
- [ ] On the emulator: the grey pen writes, is in Favourite pens, and a Question's strokes can be recoloured

**Owner steps:** none: covered on the emulator.
