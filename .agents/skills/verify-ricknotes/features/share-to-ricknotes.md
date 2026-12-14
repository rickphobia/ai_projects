# Share to RickNotes

Source: ticket `27-share-to-ricknotes.md`; `projects/ricknotes/docs/how-it-works.md` (Share → RickNotes).

## What it does

Sharing a PNG, JPEG, WebP image or PDF to RickNotes from another app (`ACTION_SEND`, `singleTask`) routes a PDF to the `Save the PDF in` folder picker (starting at the last Document's folder) and places an image on the last Document selected with the Lasso, with `Different Document…` to move it elsewhere.

## Drive

Needs the tablet: not checkable on the emulator. Sharing a `content://` URI requires a second sending app on the tablet, and adjusting a placed image with the Lasso requires the stylus.

## Evidence

On the tablet, share a PDF and an image from Files or Photos via Share → RickNotes; confirm the PDF saves and opens in a Tab, and the image lands on the last Document with `Different Document…` and `Done` controls.

## Cleanup

No emulator resources are used. On the tablet, remove the shared test PDF and Picture from the test Study folder copy.
