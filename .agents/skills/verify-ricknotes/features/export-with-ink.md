# Export with ink

Source: tickets `49-export-with-ink.md` and `50-inserted-pages-and-pictures-in-the-export.md`; `projects/ricknotes/docs/how-it-works.md` (Export with ink); `projects/ricknotes/docs/decisions/0008-export-with-pdfbox-android.md`.

## What it does

`Send to` → `Export with ink` renders a new PDF via PdfBox-Android keeping the original PDF's pages (with selectable text), drawing pen and translucent highlighter strokes, Pictures under the strokes, and Inserted pages with their backgrounds behind a progress dialog with `Cancel`, then opens the Share sheet without altering the original PDF.

## Drive

Needs the tablet: not checkable on the emulator end to end. Creating representative pen/highlighter ink and confirming the shared PDF renders strokes, Inserted pages, Pictures, and selectable slide text cleanly requires the stylus and a second PDF reader app on the tablet.

## Evidence

On the tablet, run `Send to` → `Export with ink` on a Document containing pen strokes, highlighter, an Inserted page, and a Picture; open the exported PDF in another reader, confirm text stays selectable and the original PDF is untouched, and check `RickNotes` logcat/Share log for the Export summary line.

## Cleanup

No emulator resources are used. On the tablet, delete any saved copy of the exported PDF from the reader/Downloads folder.
