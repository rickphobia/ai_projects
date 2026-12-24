# 112: A rename finishes even if the home screen is left while it runs

**What to build:** A rename or move that was still running when the student left the home screen went through on the disk, but Tabs, Recent, reading places, Course folder marks and the Revision log kept the old name: the Document looked gone. They now follow the new name wherever he is by then.

**Blocked by:** 105

**Status:** done

**Touches:** app-home (`TreeEditState.kt`)

**Effort:** low

Found by reading the code in ticket 109. The time to hit it is short: a rename takes as long as Android needs to look at every file in the folder.

- [x] A rename whose screen is left halfway is still followed by the rest of the app (tested)
- [x] A new Notebook whose naming is cut off like that is followed too, isn't asked about again, and doesn't open over the screen the student went to (tested)
- [x] On the emulator, in a folder with 40,000 files: Rename, then Settings at once. Release 1400 keeps the old name in the Tab and in Recent; with this change both have the new one, and the Document opens from Recent

**Not changed:** a rename that fails after the home screen is left says so only in the app's log; the files keep their old name.

**Owner steps:** none: covered on the emulator.
