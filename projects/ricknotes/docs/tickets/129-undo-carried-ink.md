# 129: Undo ink carried on by later cuts

**What to build:** Cut ink from side A, paste it on B, cut that ink again and paste it elsewhere on B (or on a
third side C), then Undo on A. Before, `takeBack` removed only the IDs the first paste put on B, so the ink came back
on A while staying on B (or C) under its new IDs. Undo must always leave exactly one copy. Also finish Lasso
leftovers from ticket 128: scale `grabOffset` when shrinking onto another page, and add device tests for Move across
Chapters and single-page drawing of carried strokes and Pictures.

**How:** [how it works](../how-it-works.md).

**Choices made here,** not the owner's picks:

- **Undo on A also takes back the later cuts of that ink:** walking the steps after the paste follows `Change.Moved`
  (adding its pasted IDs) and `Change.Half` erasures recursively, taking back the newest carrier first so redo stacks
  end in order. Own ink cut along with it in the same step goes back too: it was one step.
- **Later steps forget ink that left:** `Change.without(ids)` strips leaving IDs out of mixed edits, erasures,
  relocations, Picture steps and `PageRemoved`/`ChaptersChanged` (keeping the page itself), and drops empty steps,
  so undoing a mixed step never puts the ink back twice.
- **Redo is one step at a time and waits for its ink:** Redo of a cut-away half requires all of its IDs to be on that
  side now, with no step above it on the redo stack naming any of them; `hasRedo` greys the button until ready.
- **A closed third side stops it with the usual message:** every side and page involved is checked before anything
  changes; if one is closed or missing its page, Undo returns false and changes nothing.

**Blocked by:** 89, 128

**Status:** in progress

**Touches:** core-session, app-ink, app-viewer

**Effort:** high

- [ ] Undo on A after A→B→B and A→B→C leaves one copy, redoes step by step, and undoes back cleanly
- [ ] Own ink cut along with carried ink, mixed erasures, and removed Inserted pages leave one copy on Undo
- [ ] A closed third side stops Undo on A with no change on any side
- [ ] Redo waits for its ink and stays grey until earlier steps on the source side are made again
- [ ] `RandomCutsTest`, `CarriedCutTest` and `CarriedCutOnDiskTest` pass
- [ ] `LassoTool.moveTo` scales `grabOffset` by `InkLanding.fitScale` so the grabbed spot stays under the pen
- [ ] Device tests `LassoGrabOffsetTest`, `ChapterMoveOnDeviceTest` and `CarriedPageDrawTest` pass on the emulator
- [ ] On the emulator: cut ink from A, paste on B, cut again and paste, Undo on A, and confirm only one copy remains

**Owner steps:** none: covered on the emulator.
