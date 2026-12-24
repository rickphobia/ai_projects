# 114: Done, Stuck, Ask and Next above Android's gesture strip

**The fault:** the row under the writing was at the very bottom of the screen, where Android waits for the swipe that leaves the app. Of 20 quick taps there the test tablet passed on 14 to 17. 32 dp higher it passed on 19 or 20. Ticket 110 found the same for **Stop** and **Rest**.

**Fix:** the row is lifted by the strip's height, as Stop and Rest are. The writing above it gets that much shorter.

**Blocked by:** 110

**Status:** done

**Touches:** app-viewer (`WritingRow.kt`)

**Effort:** low

- [x] The buttons end above the strip (device test `WritingRowTest`)
- [x] On the emulator: at least 19 of 20 quick taps arrive at **Stuck**, **Ask** and **Next**, 0.1 s, 0.25 s and 0.5 s apart, and as many at **Done**'s place without its menu
- [x] On the emulator: the row beside the AI panel, and under a page there, sits level with Stop and Rest

**Owner steps:** none: covered on the emulator.
