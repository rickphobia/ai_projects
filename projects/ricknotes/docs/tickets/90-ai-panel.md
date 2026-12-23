# 90: The AI panel on the left, and the switch between Learning and Doing questions

**What to build:** An **AI** button in the Document toolbar turns the AI panel on and off, remembered per Pane and Document like the scratch panel. Off, the screen is as before.
On, what the study chat wrote is on the left and one writing side on the right: the Document's page (**Learning**) or its scratch pad (**Doing questions**), chosen by a switch on top. Never three columns.
The panel is one read-only list, oldest first, opened at the first unread item: **Lessons**, which are new, and Replies. Tapping a Reply shows its Question on the right.
A Lesson that arrives turns the right side to the page and a question to the scratch pad, but only if the student hasn't written since the last Done or Stuck. Otherwise that side of the switch gets a dot.
Contract and rules: `docs/how-it-works.md`, "Replies from the study chat" and "The AI panel". Spec: `docs/specs/tutor-and-chapters.md`, stories 34–37.

**Order:** by time. A Lesson's name is its time. A Reply's name (`<question-id>-<n>`) has none, so it takes the time its files had when the app first saw it, and keeps it: the sync can bring the same file again with a later one. It never goes before an earlier Reply to the same Question.

**Blocked by:** 81, 86, and 85 for landing (a stroke followed at once by the switch)

**Status:** done

**Touches:** core-scratch, app-viewer, app-panes, app-main

**Effort:** high

- [x] Lessons and Replies in one order, which stays when the sync brings a file again (tested)
- [x] The first unread item, also after a restart; Replies from before the panel was ever on count as read (tested)
- [x] What turns the writing side and what is only a dot, with the pen near and in the middle of an answer (tested)
- [x] The panel and the side showing come back as they were left; what an older app saved is read (tested)
- [x] A Lesson by the receiver, by the sync or by both is one; a half-synced picture waits (tested)
- [x] On the emulator, in `y1s1/circuit`, on a Notebook and on a PDF, with a stand-in receiver: Lessons, questions and Replies mixed, on each side, in the middle of writing, and with the panel off
- [x] On the emulator: by the sync only; hundreds of items; a restart; a split; a turned screen
- [x] On the emulator: page, zoom and Question kept across the switch; Undo on the side showing; number keys only while the pad shows
- [x] On the emulator: strokes followed by a switch within 0.3 s are all kept, both ways: 160 of 160
- [x] On the emulator: an update from an older build with Replies already there

**Owner steps:** none: covered on the emulator.
