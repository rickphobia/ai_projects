# 56: Number keys send, the mouse wheel scrolls

**What to build:** While the scratch panel shows and no text box has focus, keys 1, 2, 3 and 4 send the current Question Done at 100, 75, 50 and 25%, and 5 sends it Stuck; a held key sends once. The mouse wheel scrolls the view under the pointer: a Document's pages or the scratch page. Spec: `docs/specs/tutor-and-chapters.md`, stories 9–11.

**Blocked by:** 55

**Status:** ready

**Touches:** app-viewer

**Effort:** low

- [ ] The key map (key, panel open, text focus → action) is unit-tested like `KeyShortcuts`: 1–4 Done 100/75/50/25, 5 Stuck, nothing with the panel closed or a text box focused, one send per press
- [ ] The mouse wheel scrolls the Document and the scratch page
- [ ] On the emulator: key 2 leaves a Done 75% marker; typing a digit in a rename box sends nothing; `adb` scroll events move the pages

**Owner steps:** the on-tablet check with the keyboard and mouse (in the PR body).
