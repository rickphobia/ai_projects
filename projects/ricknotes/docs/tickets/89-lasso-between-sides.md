# 89: Copy and Cut ink with the Lasso, and Paste it on the other side

**What to build:** The owner, 22 Dec 2026: "maybe like I can lasso anything in the Scratchpad and like maybe like move it or like copy it or like cut it into my main notebook as well".
The Lasso menu gets **Copy** and **Cut**, on a page and on a Question. **Paste** is in the page menu and where a finger is held, on either side. It puts the ink there, selected, so the pen can move it at once.
It stays real ink, with its pen, colour, pressure and size. It goes from page to Question, back, between pages and between Documents.

**A Cut never loses ink.** Cut strokes stay where they are, faint, until they are pasted. The side that gets them is saved first, and only then does the other file let go of them. If the app stops in between, the ink is there twice.

**Undo:** pasting a Cut is one step. One **Undo** takes the ink off the new side and brings it back on the old one. If either is closed or gone, a message says so and nothing changes.

How it works: `docs/how-it-works.md`, "Copy, cut and paste ink".

**Choices made here,** not the owner's picks:

- **One Paste entry.** It puts down whatever was copied last, ink or picture. On a Question it is always the ink, as a Question can't hold a picture.
- **A pasted Cut becomes a Copy,** so the same ink can be pasted again.
- **A Cut whose Document was closed is pasted as a copy.** A message says the ink is still there too.
- **Undo gives up a waiting Cut** only if the Cut was the last thing done on that side.
- **Pictures in the loop aren't taken.** A message says so. **Copy as picture** still takes them.
- **Pasted ink keeps the time it was written,** and pasted red ink isn't offered in the Red ink list.
- **Only ink too big for the page gets smaller.**

**Known limit:** copied ink is gone after the app restarts. A waiting Cut is then plain ink again.

**Blocked by:** 74, 86, 87

**Status:** done

**Touches:** core-session, core-scratch, app-ink, app-viewer

**Effort:** high

- [x] Copy, Cut, Undo and Redo between every pair of sides (tested)
- [x] The files after every save step of a Cut, for every pair of sides: the ink is in at least one (tested: `CutOnDiskTest`)
- [x] Pasted ink is the same stroke data apart from its place and ID (device test `InkPasteTest`)
- [x] The pen, palm, Eraser, Lasso and held-finger device tests still pass
- [x] On the emulator, in `y1s1/circuit`: Question to page and page to Question, with Undo and Redo, checked in the saved files
- [x] On the emulator: at half size, at the page's width and zoomed in, with a narrow and a wide panel, and at the panel's edge
- [x] On the emulator: between two Documents in a split, onto an Inserted page, and between two Chapters
- [x] On the emulator: Undo after the other Document was closed, and Paste after the Cut's Document was closed
- [x] On the emulator: the app killed with a Cut waiting keeps the ink
- [x] On the emulator: a swipe after holding a finger closes Paste and scrolls
- [x] On the emulator: Save a copy shows the pasted ink
- [x] On the emulator: an update from an older build leaves the notes as they were, and they can be cut and pasted

**Owner steps:** none: covered on the emulator.
