# Dropped Pictures and PDF drops

Source: tickets `24-drop-a-screenshot.md`, `25-move-resize-delete-picture.md`, and `26-drop-a-pdf.md`; `projects/ricknotes/docs/how-it-works.md` (Pictures, Dropping a PDF in).

## What it does

Dragging a PNG, JPEG or WebP image (up to 50 MB) from another app in split screen onto an open page copies it into `<pdf>.assets/` and places it as a Picture under the ink, where the Lasso can move, resize or delete it. Dragging a PDF onto a home-tree folder or open page copies it safely into that folder and opens it in a new Tab.

## Drive

Needs the tablet: not checkable on the emulator. Cross-app drag and drop requires a second app in split screen (or ZUXOS's corner screenshot preview), and selecting/moving/resizing a Picture with the Lasso requires the stylus on the tablet.

## Evidence

On the tablet in split screen, drag an image onto a page (move/resize/delete it with the Lasso) and drag a PDF onto a folder or open page; confirm `.assets/` and the copied PDF appear without altering the originals.

## Cleanup

No emulator resources are used. On the tablet, delete throwaway test Pictures and dropped PDFs from the test Study folder copy.
