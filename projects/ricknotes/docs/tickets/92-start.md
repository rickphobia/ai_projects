# 92: Start, a revise session from the tablet

**What to build:** A **Start** button on the home screen and in the Document toolbar. It opens the course's study Notebook with the AI panel on and the page showing, and tells the study chat to begin.
It asks one thing first: **Carry on**, or a folder or PDF of the course to be taught. **Another course** picks a different one.
Contract and rules: `docs/how-it-works.md`, "Start". Spec: `docs/specs/tutor-and-chapters.md`, stories 45–47.

**It is for a course, not for the PDF showing.** The student lets the study chat read the slides, so the PDF is only something to be taught about.

**No marker.** A Start that came by the sync hours later would open a session nobody waits for. So it is only posted, and when that fails the note says so.

**Which Notebook:** the one last used with the AI panel on in that course, wherever it was renamed or moved to in the app. If there is none, a Notebook called "Study notes" there, which is made if need be, with lined paper.

**Choices made here,** not the owner's picks:

- The course offered is that of the Document showing, or on home of the newest Recent Document, as for + Notebook.
- Without a receiver's address Start only says where to type it. No Notebook is made.
- The Notebook opens before the answer comes, and stays open if the Start fails.
- The PDF or folder picked is always sent as `about`: its name is what tells the receiver which course it is, the first time.

**Also fixed here:** a new Notebook no longer takes the name of a deleted PDF whose ink or scratch pad is still there. That ink would have been written over. With a name that is the same every time, that is far more likely.

**Also here:** a Next within 2 minutes of an Ask names it in `after`, as it does a Done or Stuck, so the study chat answers first and then goes on.

**Blocked by:** 91

**Status:** done

**Touches:** core-scratch, core-studyfolder, app-start, app-viewer, app-home, app-main

**Effort:** high

- [x] The request carries what the contract names and nothing else, and no marker is written (tested)
- [x] The same `timestamp` after a lost answer, also after a restart; a new one after any answer or 10 minutes (tested)
- [x] Which Notebook is picked and when one is made: renamed, moved, deleted, a lecturer's own "Study notes" (tested)
- [x] Its name is only ever "Study notes.pdf" or "Study notes (N).pdf": the receiver passes over exactly these when it tells courses apart (tested)
- [x] A double tap is one Start (tested)
- [x] On the emulator, in `y1s1/circuit`, with a stand-in receiver: from home and from a Document, the first Start of a course and the second, Carry on, a PDF, a folder and another course
- [x] On the emulator: a receiver that refuses, one that hangs and then answers, none reachable, and no address set; the app closed while it waits
- [x] On the emulator: from Doing questions with fresh ink (the ink is kept), with two Panes, on a turned screen, and with no Course folder at all
- [x] On the emulator: the Notebook renamed in the app, and deleted outside it with its ink left (unchanged)
- [x] On the emulator: a Lesson that comes right after a Start shows in the AI panel, and an Ask followed by Next
- [x] On the emulator: an update from an older build finds the Notebook that had the AI panel on, with its ink unchanged

**Owner steps:** none: covered on the emulator. The first Start that reaches the real receiver is his.
