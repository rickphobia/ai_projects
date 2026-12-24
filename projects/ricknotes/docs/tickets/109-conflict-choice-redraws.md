# 109: After Keep mine or Keep the other, the page shows the ink that was kept

**What to build:** After a choice about a Conflict copy, the page draws the ink that was kept, at once and in every Tab. On main, Keep the other often went on showing the old ink until the next Undo or reopening, while new strokes were saved with the other ink. After Keep mine, buttons such as + Chapter stayed away until the next stroke.

**Blocked by:** none

**Status:** ready

**Touches:** app-ink (`DocumentInk.kt`, `InkSessions.kt`, `ConflictChoice.kt`), app-viewer (`ConflictWarning.kt`)

**Effort:** medium

**Cause:** Once the files are moved, the session has no Conflict copy. If the page is drawn again just then, the warning leaves the screen and its scope ends, which stopped the choice before its last step: telling the Tabs to draw the session's ink. The choice now finishes even if the warning goes.

**On main e0318fbc,** on the emulator with made-up copies: Keep the other drew the kept ink 3 times of 10; the files were right 10 of 10. Keep mine never reached its last step, 0 of 10. In the wrong state the eraser and the Lasso took only the old ink off the page, and changed nothing in the file.

- [x] Both choices finish though the warning leaves first, and another Tab draws the kept ink (tested)
- [x] A second choice while one is being made does nothing, from another Tab too (tested)
- [ ] The second tap of a double tap does not answer the next copy's warning, which takes no tap for its first 0.6 s (tested)
- [x] Two Conflict copies one after the other; a copy that can't be read is told and can be chosen about again (tested)
- [ ] On the emulator, 10 of 10 for each choice: one Tab, two Tabs on the Document, the scratch pad side showing
- [ ] On the emulator: two Conflict copies; a damaged copy shows its message; a stroke, the eraser and Undo right after a choice

**Owner steps:** none: covered on the emulator.
