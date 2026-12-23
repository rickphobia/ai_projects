# 101: An Ink file that can't be read once is read again

**What to build:** When Android stops the app in the middle of a save's rename, the next open could say the Ink file can't be read, and the Document opened read-only without its ink. The file was whole and the open after that showed it.
Measured on the emulator, 10 stops inside the rename: 3 gave `I/O error` on the first read, still 6 seconds after the stop. The second read got the whole file 3 of 3 times. The error came from closing the file, after its bytes were read, so it looks like Android reports an old error once (inferred, not proven).
A file that gives an I/O error is now read again at once, then after 50 ms and 200 ms, before the app says it can't be read. This covers the Ink file, the Revision log, Conflict copies and the scratch pad's Questions. A missing or damaged file isn't read again.

**Blocked by:** 97

**Status:** ready

**Touches:** core-session, core-scratch, core-revisionlog, app-ink (`InkSessions.kt` only), app-revisionlog (`RevisionLogSessions.kt` only)

**Effort:** medium

- [ ] An Ink file that fails twice and then reads opens with its ink and no warning; the first error is in the log (tested)
- [ ] One that always fails still opens read-only, is never written, and its cause is in the log (tested)
- [ ] A missing or damaged file, and one that reads at once, are read at most once (tested)
- [ ] A Question is read again too; one that never can be read is never saved over (tested)
- [ ] On the emulator, in `y1s1/circuit`: 10 stops inside the save's rename, up to 20 until the re-read was used 3 times, and no warning

**Owner steps:** none: covered on the emulator.
