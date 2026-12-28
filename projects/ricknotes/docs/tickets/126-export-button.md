# 126: Give Export with ink its own button in the toolbar

**What to build:** The owner, 28 Dec 2026, was asked: "Export with ink is hidden inside the Send to menu. Give it its own Export button in the toolbar?" He picked: "Yes, own button: one tap, easy to find".

**How:** [how it works](../how-it-works.md#how-it-works) ("Export with ink").

**Choices made here,** not the owner's picks:

- **It sits after undo and redo and before the zoom lock,** so on a narrow screen pens, undo and redo keep their place and these two scroll off the end.
- **The "Export with ink" row leaves the Send to menu,** so there aren't two controls running the same Share sheet.
- **"Save a copy…" stays in the Send to menu,** for the Document Send to was opened from.

**Blocked by:** 49, 52

**Status:** in progress

**Touches:** app-sendto, app-viewer

**Effort:** small

- [ ] One tap on "Export with ink" in the toolbar shares the Export directly, with no menu in between, and leaves the original PDF unchanged
- [ ] The button is grey until the Document's ink has loaded
- [ ] The button sits after `InkControls` (undo and redo) and before `ZoomLockButton`
- [ ] The Send to menu has "Save a copy…" and no "Export with ink" row
- [ ] On the emulator

**Owner steps:** try it once on the tablet: tap **Export with ink** in the toolbar on a Document with ink, and check **Send to** still has **Save a copy…**.
