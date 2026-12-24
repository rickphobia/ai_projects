# Share to RickNotes

Source: ticket `27-share-to-ricknotes.md`; `projects/ricknotes/docs/how-it-works.md` (Share → RickNotes).

## What it does

Sharing a PNG, JPEG, WebP image or PDF to RickNotes from another app (`ACTION_SEND`, `singleTask`) routes a PDF to the `Save the PDF in` folder picker (starting at the last Document's folder) and places an image on the last Document selected with the Lasso, with `Different Document…` to move it elsewhere.

## Drive

1. Put a PNG and a PDF in `/sdcard/Download` and open a Document in RickNotes.
2. Open the Files app (`am start -n com.google.android.documentsui/com.android.documentsui.files.FilesActivity`). Hold the PDF for 0.9 s to select it, tap `Share`, then `RickNotes`.
3. `Save the PDF in` starts at the last Document's folder. Tap `Save here`: the copy is in that folder and opens in a Tab.
4. Share the PNG the same way. It lands selected in the middle of the page in view, with `Different Document…` and `Done`.
5. When your change touches where a picture goes: share with two Tabs open, in a split, after closing the Tab, with no Document open, and to a stopped app.

## Evidence

Screenshots of Android's share menu, the folder picker and the placed Picture, and `ls` of the folder and `.assets/`.

## Cleanup

Delete the two files from `/sdcard/Download`. Remove the test folder and shut down as in `open-a-pdf.md`.
