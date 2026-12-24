# Export with ink

Source: tickets `49-export-with-ink.md` and `50-inserted-pages-and-pictures-in-the-export.md`; `projects/ricknotes/docs/how-it-works.md` (Export with ink); `projects/ricknotes/docs/decisions/0008-export-with-pdfbox-android.md`.

## What it does

`Send to` → `Export with ink` renders a new PDF via PdfBox-Android keeping the original PDF's pages (with selectable text), drawing pen and translucent highlighter strokes, Pictures under the strokes, and Inserted pages with their backgrounds behind a progress dialog with `Cancel`, then opens the Share sheet without altering the original PDF.

## Drive

1. Open a PDF as in `open-a-pdf.md`. Add a pen and a highlighter stroke, an Inserted page (`inserted-pages.md`) and a Picture (`share-to-ricknotes.md` is the quickest way).
2. Tap `Send to`, then `Export with ink`. The share sheet opens; `Print` shows the pages in Android's own preview.
3. Tap `Send to`, then `Save a copy…`, and save it in Downloads. Pull it with `adb` and render its pages on the computer: strokes, Picture and Inserted page are in place and in order.
4. The original PDF's checksum hasn't changed. Logcat has the Export's page, stroke and Picture counts.

**Not tried on the emulator yet,** so try it when your change touches it: that slide text in the Export can still be selected (`pdftotext` on the pulled file would show it).

## Evidence

The rendered pages, the original's checksum before and after, and the Export line in logcat.

## Cleanup

Delete the saved copy from Downloads. Remove the test folder and shut down as in `open-a-pdf.md`.
