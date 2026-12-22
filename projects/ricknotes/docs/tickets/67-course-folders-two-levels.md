# 67: Course folders are two levels in

**What to build:** On the tablet the Study folder holds semester folders with a folder per course in each (`y1s1/circuit`), so a folder two levels in is a **Course folder** without any setup (it was three), and the home screen opens on the semester.
What came later and asks for the Course folder follows: + Notebook (tickets 59 and 62), its `pnotes` rule, Add mistake and the Red ink list.
Course folders marked by hand, and Revision logs that already exist, keep their Documents and Entries.
Replaces PR #335. Decision: `docs/decisions/0011-course-folders-two-levels-in.md`.

**Blocked by:** 62 (+ Notebook fixes)

**Status:** ready

**Touches:** core-studyfolder, core-settings, core-revisionlog, app-home, app-settings

**Effort:** medium

- [ ] A folder two levels in is a Course folder without a mark, for Documents at any depth inside it; the semester above it isn't (tested in the Study folder)
- [ ] The home screen opens on the semester of the newest Recent Document, or else the last semester (tested in the tree layout)
- [ ] + Notebook from a Document anywhere in the course goes to that course, in its `pnotes` when it has one; in a split, to the Focused Pane's course (tested)
- [ ] A Course folder marked by hand before the update stays one at any depth, and its subfolders don't become courses of their own (tested)
- [ ] A folder three levels in that already holds a Revision log is still a Course folder after the update, once: unmarking it lasts (tested in the Course folder setting)
- [ ] Marking a folder that was unmarked under the old rule never makes the stored lists unusable (tested)
- [ ] On the emulator, new install: `y1s1/circuit` shows as a course with no long-press, home opens on `y1s1`, + Notebook from a Document there lands in that course, and Add mistake goes to that course's `_revision_log`
- [ ] On the emulator, update from the old version: a course marked by hand and an old three-level course each keep their Revision log, and a new Mistake is added to the same log

**Owner steps:** on the tablet after the update: home opens on `y1s1` with your courses labelled Course; open a Document in one, Add mistake, and see it in that course's Revision log beside the old Entries. If a folder inside a course (such as `tutorials`) is also labelled Course, it already had its own log: long-press it and Unmark to send new Mistakes to the whole course's log.
