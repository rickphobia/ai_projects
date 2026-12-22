# 78: A shared picture goes to the Tab in view

**What to build:** Sharing a picture to RickNotes while a Document is open could send it to the Tab that was selected when the Document screen opened, so it seemed to disappear.
It goes to the Document in view instead, in the Pane last touched, and never disappears without a message.
Sharing with no Document open is unchanged.

**Blocked by:** 72 (the page sidebar, which also changes `PaneScreen`)

**Status:** ready

**Touches:** app-panes, app-viewer, app-main, core-layout

**Effort:** low

- [ ] With a second Tab opened, after switching Tabs, in a split and after closing the first Tab, a shared picture lands in the Document in view (tested)
- [ ] It is placed once: not again after its Tab is closed and reopened, or in the other Pane (tested)
- [ ] Sharing the same picture twice places it twice
- [ ] Tabs closed before the picture is placed: a message says it wasn't added
- [ ] On the emulator, in `y1s1/circuit`: each case above, plus a turned screen and a killed app

**Owner steps:** none: covered on the emulator.
