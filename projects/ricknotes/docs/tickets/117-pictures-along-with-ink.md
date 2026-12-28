# 117: A Picture in the loop goes along with a Copy or Cut

**What to build:** Ticket 89 copies and cuts only the ink in a loop and says "not the picture". Working written round a pasted question then loses the question. **Copy** and **Cut** take the Pictures the loop goes round too, and **Paste** puts both down as they lay.

**Undo:** one **Undo** takes both back, also after a Cut, and in another Document.

**A Cut never loses a Picture,** as it never loses ink: the side that gets it is saved first, image and all.

How it works: `docs/how-it-works.md`, "Copy, cut and paste ink".

**Choices made here,** not the owner's picks:

- **A loop goes round a Picture when at least three quarters of it is inside.** A loop drawn by hand cuts a Picture's corners. Ink written on a big Picture can still be taken by itself with a small loop.
- **The message says when a Picture is taken,** and a cut one is faint until the paste.
- **Ink pasted with a Picture isn't selected.** A drag moves only ink, and would pull it off the Picture. Undo and paste again to put it elsewhere.
- **On a Question only the ink is pasted.** A message says so, and a cut Picture stays on its page.
- **An image that can't be copied to the other Document stops the paste,** with a message, instead of leaving the Picture out.

**Known limits:** moving, resizing and deleting a loop's selection is still for its ink only. A Picture tapped by itself has no Copy or Cut. (Update, ticket 128: moving a loop's selection now takes its Pictures along; resizing, recolouring and deleting stay for its ink only.)

**Blocked by:** 89

**Status:** done

**Touches:** core-session, core-scratch, app-ink, app-viewer

- [x] A loop with ink and a Picture pastes both on another page, and one Undo takes both back
- [x] A Cut with a Picture goes to another Document with its image, and one Undo on either side brings it back
- [x] A stop at any moment of a Cut, its Undo or its Redo leaves the Picture in a file whose image is there
- [x] On a Question only the ink is pasted, and the Picture stays
- [x] A missing image pastes nothing and changes nothing
- [x] On the test tablet: a loop with ink and a Picture, Cut, Paste in another Document, Undo
