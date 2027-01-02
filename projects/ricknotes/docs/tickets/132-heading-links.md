# 132: Links between lesson headings, question pages and notes pages

**What to build:** Card C838. Let a student jump from each section heading under a Lesson in the AI panel to the question pages answering that section (`Q33`, `Q34`, …), and from any question page answering an asked question back to the notes page written during that lesson via a compact **Notes** button. Nothing is tagged by hand or written to `asked/`, `lessons/`, `links/` or the ink.

**How:** [how it works](../how-it-works.md#the-ai-panel).

**Blocked by:** 81, 90, 127

**Status:** built (pending lint, unit tests, assemble and emulator check on another machine)

**Touches:** core-scratch, app-viewer

**Effort:** medium

- [x] `core/scratch/HeadingLinks.kt`: `sectionNumbers`, `Lesson.headings`, `Asked.topics`, `belongs`, `questionPages`, `notesPage`
- [x] Both arrival routes read `topicNumbers` for `asked` and `lesson` in `<id>.json` and `/new`; `askedKey` unchanged; JSON alone never makes an item; synced JSON with valid `topic` or `topicNumbers` counts as whole
- [x] `AiPanel` shows a wrapping row per section number under each Lesson heading, distinguishing loading from empty, following `OpenPad.revision` and `asked.seen`
- [x] `QuestionRow` shows a compact **Notes** button that looks up the notes page off the main thread reusing `AiSource.lessons`, folds the scratch side only when the AI panel is on, and shows a Toast on none or IO failure
- [x] Core and app unit tests added; docs updated (`how-it-works.md`, `README.md`)
- [ ] Run Gradle lint, unit tests, assemble, and emulator proof with real Study notes on the build/device machine

**Owner steps:** none.
