# 132: Links between lesson headings, question pages and notes pages

**What to build:** Card C838. Let a student jump from each section heading under a Lesson in the AI panel to the question pages answering that section (`Q33`, `Q34`, …), and from any question page answering an asked question back to the notes page written during that lesson via a compact **Notes** button. Nothing is tagged by hand or written to `asked/`, `lessons/`, `links/` or the ink.

**How:** [how it works](../how-it-works.md#the-ai-panel).

**Blocked by:** 81, 90, 127

**Status:** done

**Touches:** core-scratch, app-viewer

**Effort:** medium

- [x] `core/scratch/SectionNumbers.kt` parses titles in `sectionNumbers`. `core/scratch/HeadingLinks.kt` defines `Lesson.headings`, `Asked.topics`, `belongs`, `questionPages` and `notesPage`.
- [x] Both arrival routes read `topicNumbers` for `asked` and `lesson` in `<id>.json` and `/new`; `askedKey` unchanged; JSON alone never makes an item; synced JSON with valid `topic` or `topicNumbers` counts as whole
- [x] In `AiPanel`, all section numbers under each Lesson heading share one wrapping row. The row distinguishes loading from empty and follows `OpenPad.revision` and `asked.seen`.
- [x] `QuestionRow` shows a compact **Notes** button that looks up the notes page off the main thread reusing `AiSource.lessons`, folds the scratch side only when the AI panel is on, and shows a Toast on none or IO failure
- [x] Core and app unit tests added; docs updated (`how-it-works.md`, `README.md`)
- [x] Full lint, unit tests and both debug builds passed. On the emulator with a real notebook (49 question pages, 68 lessons), one heading opened both its question pages. **Notes** opened the page written during that lesson with the AI panel both on and off. A heading without a question showed “No question page yet”. An older lesson was also linked.

**Owner steps:** none.
