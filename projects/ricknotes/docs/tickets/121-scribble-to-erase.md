# 121: Scribble over ink to erase it, like Nebo

**What to build:** what the owner asked for on 26 Dec 2026: "can we make it like nebo, like when i doodle the word the word get erased?"

- **Scribble quickly back and forth over ink with a pen,** on a page or a scratch Question: that ink and the scribble go.
- **One Undo brings the ink back,** without the scribble.
- **Drawings stay.** Only several quick swings on top of ink count (the rules: [How it works](../how-it-works.md), "Scribble to erase").
- **Settings → Scribble to erase** turns it off. It is on at first.

**Choices made here:**

- **Six swings at least,** as an "m" has five. Each is at least 3 mm on the screen, so it works the same at any zoom.
- **Whole strokes go,** as with the Eraser, and only those at least half covered.
- **What a drawing is drawn on stays:** a long straight line alone (an axis, a wire) or the outline of what is shaded isn't scribbled out. The Eraser takes those.
- **The Redo pad has none,** as it has no Undo.

**Blocked by:** 120

**Status:** done

**Touches:** core-session, core-settings, app-ink, app-viewer, app-settings, `RickNotesApp.kt`

**Effort:** medium

- [x] A quick scribble takes the word in any direction, and only the ink it covers (tested)
- [x] Slow shading, small swings, circles, waves, resistors and coils on their line, shading up to an outline, handwriting, the highlighter and a zigzag beside ink stay (tested)
- [x] On a Document and a Question one Undo brings the ink back, and turned off it is ink (tested on the emulator)

**Owner steps:** only what an emulator can't show.

- Scribble over a word with the real pen, then tap Undo.
- Shade a drawing and write as always: nothing should vanish.
