# 75: A dot shows where the pen will land

> Since ticket 120 only the Eraser's ring is left: on the real tablet the dot trailed the pen and got in the way.

**What to build:** While the pen hovers over a page or a Question, a dot shows where it will write, in the pen's
colour and width at that zoom. With the Eraser it is a ring as wide as the Eraser reaches.
**Settings → Dot under the pen** turns it off. It starts on.
The hidden pen test screen's rows also show the pen's tilt in degrees from upright, beside the buttons held while it
hovers.

**How:** `ink/HoverDot` is a small view of its own over the page. Following the pen only moves it, so neither the page
nor the dot is drawn again. It asks for the page under the pen the way a stroke does when it starts, so it shows only
where a stroke would begin. `PenLandings` tells it where the pen is, as Compose may send the page's own view nothing
after a fast crossing from another page (ticket 104).

**Choices made here:**

- **The smallest dot is 3 dp.** A pen is 1.5 pt wide, which on a page beside another is hard to see. The Eraser's ring
  is always its true reach.
- **A thin ring goes round every dot,** outside its width: grey round the Highlighter's yellow, white round the pens,
  so a dot shows on white paper and on a dark slide.
- **It goes when** the pen lands or leaves, the tool changes, the setting is turned off, the page changes size
  (turning the tablet, opening a panel), or the window loses its focus (a dialog, leaving the app). It comes back when
  the pen moves.
- **Under a still pen,** when the page scrolls or zooms, it stays at the pen's place on the screen with the new zoom's
  size. It goes if no page is there any more.
- **No dot** for the Lasso, on a read-only Document, or on the Redo pad.

**Not in this ticket:** holding the side button to erase waits for the owner's try on the pen test screen. Strokes
shaped by tilt are out: they would change the Ink file.

**Blocked by:** 87, 104

**Status:** done

**Touches:** app-ink (`HoverDot.kt`, `InkLayer.kt`, `PenLandings.kt`), app-viewer (`QuestionPage.kt`), app-settings,
app-diagnostics, core-settings

**Effort:** medium

- [x] A pen test row shows tilt (tested)
- [x] The dot shows at the hovered point at every zoom, and goes on exit, on pen down and on a tool change (device
  tests)
- [x] With the setting off nothing shows (device tests)
- [x] Following the pen draws the page no more often (device test)
- [x] A Send's picture is the same with the dot showing (device test)

**Owner steps:** only what an emulator can't show.

- Write for a while with the dot on: does it sit under the real pen's tip, and does it help or distract?
- Open the pen test screen (Settings, long-press the "Settings" title). Tilt the pen, then press its side button while
  hovering: does `tilt` change, and does `buttons` show anything but `none`?
