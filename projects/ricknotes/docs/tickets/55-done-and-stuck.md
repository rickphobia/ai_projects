# 55: Done and Stuck, with Confidence

**What to build:** A Question has two send buttons. **Done** shows Guess 25% / Unsure 50% / Fairly sure 75% / Sure 100% / Skip, then sends; **Stuck** sends at once. A send saves the Question first, then writes its Send marker with `kind` (`done` or `stuck`) and, for Done with a pick, `confidence`. A failed save writes no marker and says so.
A marker without `kind` (Part 1's) reads as Done with no Confidence. A short "Sent · Q3 Done 75%" note confirms it. Spec: `docs/specs/tutor-and-chapters.md`, stories 5–8.

**Blocked by:** 54

**Status:** ready

**Touches:** core-scratch, app-viewer

**Effort:** low

- [ ] `ScratchStore` writes `kind` and `confidence` (25, 50, 75, 100) for Done, `kind` only for Stuck and for a skipped Confidence (tested)
- [ ] A marker written by Part 1's code still reads as Done with no Confidence (tested)
- [ ] A failed save writes no marker and shows a message (tested at the core seam)
- [ ] The two buttons and the Confidence choice work in the panel; the confirmation note shows what was sent
- [ ] On the emulator: Done at 75% and Stuck each leave one marker with the right fields (read back with `adb`)

**Owner steps:** the on-tablet check (in the PR body): send one Question Done at 75% and one Stuck; in a Claude chat, check that both markers reached Drive.
