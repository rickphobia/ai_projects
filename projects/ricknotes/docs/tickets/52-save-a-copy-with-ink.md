# 52 – Save a copy with ink

**Status:** done

- [x] Send to → Save a copy… offers the same PDF as Export with ink in Android’s save dialog. Cancelling writes nothing.
- [x] Cover two original PDF pages, three Inserted pages, strokes and a Picture. Check the saved bytes, page count, order and rendered pixels.
- [x] In the app, open a Document with ink, Inserted pages and a Picture. Choose Send to → Save a copy…, accept the suggested name in Downloads and open the copy in another PDF reader. Check the page order, strokes and Picture against RickNotes. Confirm the original is unchanged.
  Checked on the emulator on 2026-12-22 (PR #412): the copy, opened in Poppler and MuPDF, had its 4 pages in order with every stroke and the Picture in place, and the original's checksum was the same.

Run the rendering test on an Android device with `./gradlew connectedDebugAndroidTest`. It uses the same native stroke meshes as the screen.
