# 80: Closing another Tab leaves the one in view alone

**What to build:** Closing a Tab before the one in view closed and reopened the one in view, so Undo did nothing afterwards.
The Tabs that stay keep their session, undo history, place and zoom, whichever Tab or Pane closes.
A Picture still being copied when its Document closes no longer pushes newer ink into a Conflict copy.

**Blocked by:** 78 (a shared picture goes to the Tab in view, which also changes `PaneScreen`)

**Status:** ready

**Touches:** app-panes, app-ink, app-viewer, app-main, core-layout, core-session

**Effort:** medium

- [ ] Closing an earlier Tab, a Tab in the other Pane or a whole Pane, or moving a Tab across, leaves the other Tabs' sessions and undo history alone (tested)
- [ ] A Document closed while a Picture is being copied, then opened again and written on, keeps both, with no Conflict copy (tested)
- [ ] A Layout saved by an older version opens as it was (tested)
- [ ] Turning the tablet while the app asks for the Document a shared picture goes on asks again
- [ ] On the emulator, in `y1s1/circuit`: write in the third Tab, close the first, Undo works, with no "closed" and "opened" in the log; the same across a split, after moving a Tab and when a Pane closes
- [ ] On the emulator: the Tab itself closed and reopened still has its ink, and an update from an older build changes no Ink file until it is edited

**Owner steps:** none: covered on the emulator.
