# 10: Face colours

**What to build:** Every die showing a 1 shines red, a 3 shines yellow and a 6 shines blue; a 2, 4 or 5 is plain. The colour follows the number shown, so a secretly changed die shines exactly like a rolled one. This ticket colours the board, and the round log and summary if they exist by then (ticket 08 uses the same mapping otherwise).

**Blocked by:** 02

**Status:** ready

**Touches:** board-screen

**Effort:** low

- [ ] One number-to-colour mapping (1 red, 3 yellow, 6 blue, others plain), tested for all six faces
- [ ] The board's die cards glow by the number shown, readable on the dark theme and still legible as numbers
- [ ] An eliminated die stays greyed, with its number this round still coloured
- [ ] A test shows a die secretly changed to 6 renders exactly like a rolled 6 (and a 6 changed to 2 is plain)
- [ ] If ticket 08 is done, the round log and summary numbers take the same colours
