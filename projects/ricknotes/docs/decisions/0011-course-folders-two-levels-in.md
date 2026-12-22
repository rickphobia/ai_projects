# Course folders are two levels in: semester, then course

The Study folder is the tablet's `usm` folder, which holds one short semester folder with a folder per course in it
(`usm/y1s1/circuit`, decision 0010 and the README's "Sync app"), not Drive's `Year 1/Sem 1/<course>`. So a folder two
levels in is a Course folder by default (it was three), and the home screen opens on the semester folder at the top
level (it opened a year and a semester) (owner, 24 Nov 2026: "fix the default directory position for course"). Marks
saved before stay valid: a marked folder is a course at any depth.

**Existing Revision logs keep their Documents.** Two rules see to it (22 Dec 2026):

- The default doesn't apply directly inside a folder marked by hand. With `Calc` marked, `Calc/week1` stays part of Calc, though it is two levels in; it can still be marked itself.
- The first start after the update marks each folder three levels in that holds a Revision log and wasn't unmarked by
  hand (`revisionlog/ThreeLevelCourses`). Without that, its Documents' new Entries would go to another log, Red marks
  already logged would be offered again, and the log would open only from Review. It happens once, so unmarking such a
  folder lasts.

**Trade-offs:** a Study folder laid out `Year/Sem/course` now needs each course without a Revision log marked by hand.
A folder inside a course that got its own log under the old rule (`y1s1/circuit/tutorials`) stays a course of its own
until it's unmarked; its Entries then stay in its log and still come up in Review. Marking a semester folder makes the
whole semester one course. A folder at two levels that isn't a course, such as a seniors' `circuit pyq` pair, needs
unmarking once.
