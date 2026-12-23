# 82: Fast Lasso loops keep their corners

**What to build:** Draw a Lasso loop fast on a page: its corners were cut, so strokes near them were left out, and now and then it caught nothing.
Android hands over several of a fast pen's points in one event, and the Lasso took only the newest. It now takes every one, in order, up to where the pen lifts, and asks for them unbatched as a stroke does.
Dragging a selection still follows only the newest point. Which strokes a loop selects (more than half their points inside) is unchanged.
Also here: a very short pen tap beside a resting fingertip no longer counts as that finger being held, which could offer Paste.

**Blocked by:** 74, 85

**Status:** in progress

**Touches:** app-ink, core-touch (one line)

**Effort:** medium

- [ ] A loop whose corners all come in one event selects the stroke inside, at three sizes; so does one whose last corner is where the pen lifts; a drag ends at the newest point (device test `LassoCornersTest`; it fails on the code before this ticket)
- [ ] A finger resting beside a pen's short tap isn't held once the pen has gone (unit test `HeldFingerTest`; it fails on the code before this ticket)
- [ ] The Lasso, palm and cancelled-pen device tests still pass
- [ ] On the emulator, 20 fast square loops round the same strokes all select all of them, at two zooms and in a split

**Owner steps:** none: covered on the emulator.
