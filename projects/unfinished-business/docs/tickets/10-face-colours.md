# 10: Face colours

**What to build:** Every die showing a 1 shines red, a 3 shines yellow and a 6 shines blue; a 2, 4 or 5 is plain. The colour follows the number shown, so a secretly changed die shines exactly like a rolled one. It covers every screen that shows a number: the board, the round log and the summary.

**Blocked by:** 08 (the round log and summary must exist)

**Status:** ready

**Touches:** board-screen, log-screen, summary-screen

**Effort:** low

- [ ] One number-to-colour mapping (1 red, 3 yellow, 6 blue, others plain), tested for all six faces
- [ ] The board's die cards glow by the number shown, readable on the dark theme and still legible as numbers
- [ ] An eliminated die stays greyed, with its number this round still coloured
- [ ] A test shows a die secretly changed to 6 renders exactly like a rolled 6 (and a 6 changed to 2 is plain)
- [ ] The round log and summary numbers take the same colours; in the summary, a rolled number and the number it was changed to each take their own
