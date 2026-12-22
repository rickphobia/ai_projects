# 72: A page sidebar that opens and folds away

**What to build:** Nebo has a sidebar of page thumbnails at the left, and tapping one goes to that page. RickNotes has only the page counter's jump.
Add a **Page sidebar** button to the Document toolbar. It opens a narrow panel at the left of that Pane with the pages as thumbnails, ink and Inserted pages included, and the page on screen marked. Tapping one jumps there the way the page counter does.
When the PDF has its own Outline, a second tab lists its headings, which fold.
The button, or a swipe to the left on the panel, folds it away. Both tabs are the plan's default, not a pick the owner made.
The sidebar belongs to one Tab and isn't saved: it stays through turning the tablet and goes when the Tab closes, like the zoom lock.
Finding, renaming, reordering and removing pages from the sidebar are not part of this.

**Blocked by:** 65 and 70 (page jump and the zoom lock)

**Status:** ready

**Touches:** app-viewer, app-panes, app-toolbar, core-outline

**Effort:** medium

- [ ] A two-level Outline is read, folds and unfolds; a heading and a thumbnail each lead to the right page with Inserted pages counted (tested)
- [ ] A broken Outline gives no Outline tab and a log line, and one dead link doesn't lose the other headings (tested)
- [ ] On a 100-page PDF only the thumbnails in view are drawn, and a page on screen is drawn before any thumbnail waiting (tested)
- [ ] On the emulator, in `y1s1/circuit`: open the sidebar, tap a page, fold it by the button and by a swipe, in landscape, portrait and a split with it open in one Pane
- [ ] On the emulator: a stroke shows in its thumbnail; an Inserted page comes and goes; a Notebook with two Chapters shows the pages of the Chapter in view
- [ ] On the emulator: a PDF with an Outline and one without; 100 thumbnails scrolled fast; pen, scrolling, zoom and the zoom lock still work beside the sidebar; turning the screen, and closing and reopening

**Owner steps:** none: covered on the emulator.
