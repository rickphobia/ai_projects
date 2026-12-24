# RickNotes — Scratch pad for the tutor, and chapters in a Notebook

Owner: @rickphobia · 2026-12-19 · Settled in a grilling on 2026-12-19 that took in three ideas from the video *Agent Harness for Learning Things* (LearnHarness), plus the owner's own chapter layout. Words in **bold** on first use are defined in `GLOSSARY.md`. It finishes ticket 53 (the scratch pad, whose Part 1 is merged) and adds chapters. It is built before milestone 7's remaining parts.

## Problem Statement

- **The tutor only sees my working when I'm wrong.** When I practise in RickNotes, the Claude chat that tutors me (`~/ee`'s revise skill) reads my ink through `ink_view.py`, but only from Documents. A lucky right answer or a wrong way of thinking that happened to land on the right number goes unseen.
  I want my working for each question kept next to it, and sent with one tap, whether I'm done or stuck.
- **The tutor can't tell a guess from a sure answer.** The revise quiz asks how sure I am (a miss at 70% or more is a misconception, a right answer at 50% or less is a guess), but working done on the tablet never carries it.
- **I want the keyboard and mouse to work** on the tablet: the wheel to scroll pages, and number keys to send.
- **My own notes get messy in one long Notebook.** One Notebook per course becomes a single pile of pages. I want each chapter's pages going down in its own column, a ‹ › button to move between chapters, and the export to come out continuous: c1 p1, c1 p2, c2 p1, c2 p2.
- **New Notebook is hidden** behind a long-press on a folder.

## Solution

- **Finish the scratch pad (ticket 53).** A side panel on the Document screen holds the Document's numbered **Questions**: one page each that grows downward as I write. Ticket 53 Part 1 already saves them beside the Document.
- **Two send buttons on a Question: Done and Stuck.** **Done** asks how sure I am (Guess 25% · Unsure 50% · Fairly sure 75% · Sure 100% · skip). **Stuck** asks nothing. Each leaves a **Send marker** recording which button, and the **Confidence** for Done.
  With a receiver set, the Send also goes straight there (**Instant Send**). Otherwise I type "look" (or "Q3") in the chat, and Claude reads the newest sent Question with `ink_view.py`:
  Done is graded, including my reasoning on a right answer, and Stuck gets one hint.
- **Keyboard and mouse.** With the scratch panel open and no text box focused, keys 1–4 send Done at 100, 75, 50 and 25%, and key 5 sends Stuck. The mouse wheel scrolls the Document's pages and the scratch page.
- **Chapters in a Notebook.** A Notebook can be split into **Chapters**: named runs of its pages. The Document screen shows one Chapter at a time, scrolling down through its pages, with ‹ › and the Chapter's name always at the top. **+ Chapter**, in the same row, adds one at the end. Export with ink and everything else still see one continuous list of pages, in order.
- **A + Notebook button** on the home screen and in the Document toolbar makes a Notebook in the current course.
- **The concept graph view waits.** A read-only chapter dependency map belongs in RickNotes only once `~/ee` has built the graph (EEE105 first, `~/ee/usm/study/concept-graph-plan.md`), used it in a revise session, and writes a copy the tablet can read, the way `matches.json` works. Nothing is ticketed for it.

## User Stories

### Scratch pad

1. As a student, I want a scratch panel I open from the Document toolbar and fold to an edge tab, so that my working sits beside the question without covering it.
2. As a student, I want the panel to list the Document's numbered Questions, start a new one, and switch by tap or swipe, so that each question's working is kept apart.
3. As a student, I want a Question's page to grow as my pen nears its bottom, with the same pens, eraser, Lasso and the toolbar's one Undo and Redo as a Document, so that long working never runs out of room.
4. As a student, I want scratch ink kept out of Export with ink, the Revision log and the Red ink list, so that rough working never clutters what I share or revise.
5. As a student, I want a Done button that asks Guess 25% / Unsure 50% / Fairly sure 75% / Sure 100%, or skip, and then sends, so that the tutor grades my working knowing how sure I was.
6. As a student, I want a Stuck button that sends straight away, so that asking for a hint is one tap.
7. As a student, I want each send to save the Question first and record Done or Stuck and the Confidence, so that the tutor always reads the working I sent, and a failed save sends nothing.
8. As a student, I want to type "look" or "Q3" in my Claude chat and have it read the newest sent Question, so that I don't paste anything.
9. As a student, I want keys 1, 2, 3 and 4 to send Done at 100, 75, 50 and 25%, and 5 to send Stuck, while the scratch panel is open, so that I send without reaching for the screen.
10. As a student, I want number keys to do nothing while a text box (a name, a "why" line) has focus, so that typing never sends a Question by accident.
11. As a student, I want the mouse wheel to scroll a Document's pages and the scratch page, so that a mouse works like on a laptop.

### Instant Send

24. As a student, I want Done and Stuck to also go straight to a receiver I run on my computer, so that my study chat sees them at once and I don't type "look".
25. As a student, I want a Send that can't get there to go by the sync, with a note saying so, so that nothing is lost and I'm not left guessing.
26. As a student, I want to type the receiver's address in Settings and be told at once if it can't be used, so that instant Send is off until I choose it.

### Replies

27. As a student, I want the study chat's answer to show under the Question it answers, newest last, so that I read it where I wrote and not in Telegram.
28. As a student, I want a Reply to appear by itself while the panel is open, and one whose Question is gone to stay readable, so that no answer is missed.
29. As a student, I want a Reply that is half-synced, broken or too big to say so or show its text, so that it never stops me writing.

### Asked questions

30. As a student, I want my study chat's question to show at the top of a new page in the scratch pad, so that I write under it without copying it or looking at my phone.
31. As a student, I want a new question to open by itself only when my page is blank or sent, and to wait behind a badge otherwise, so that my page never jumps while I write.
32. As a student, I want Done and Stuck to send the question with my answer, so that the study chat knows what I answered.
33. As a student, I want questions and Replies straight from the receiver while the panel is open, so that I don't wait for the sync.

### The AI panel

34. As a student, I want what my study chat explains and answers on the left while I write on the right, so that I learn in one app without typing in a chat.
35. As a student, I want to switch the right side between my page and the scratch pad, each as I left it, so that I take notes while learning and work out questions while practising.
36. As a student, I want a new lesson or question to turn the right side by itself, but never while I'm writing, so that I don't look for it and don't lose my place.
37. As a student, I want the panel to open at the first thing I haven't read, so that I go on where I stopped.

### Next

38. As a student, I want a Next button under my writing, so that I go on to the next concept, example or question without typing "next" in the chat.
39. As a student, I want Next to ask "Send it" or "Skip it" when my answer isn't sent, and otherwise to go on at once, so that no answer is left behind by accident.
40. As a student, I want a double tap to count once, so that nothing is skipped.
41. As a student, I want a question I skip to leave the badge, so that the badge only shows what is new.

### Ask

42. As a student, I want to write a question of my own and tap Ask, on my page or on a Question, so that I ask without typing in the chat.
43. As a student, I want my question and then its answer in the AI panel, so that I read them together.
44. As a student, I want an Ask never to count as my answer, so that nothing is marked by accident and Next still reminds me to send it.

### Start

45. As a student, I want a Start button on the home screen and in a Document, so that I begin revising a course without opening a chat.
46. As a student, I want to carry on where I stopped or pick a folder or PDF to be taught, so that the session is about what I need.
47. As a student, I want to be told at once when no session could be started, and never to get two, so that I don't wait for nothing.

### Chapters in a Notebook

12. As a student, I want + Chapter on a Notebook to add a new Chapter at the end, starting with one blank page in the Notebook's background and named "Chapter N", so that each chapter gets its own column of pages.
13. As a student, I want the Document screen to show one Chapter at a time, scrolling down through its pages, with ‹ › and the Chapter's name at the top, so that chapters don't mix and I always see which one I'm in. They show with one Chapter too, with + Chapter at the end of the same row.
14. As a student, I want ‹ › to come back to the page I left each Chapter on, so that switching chapters loses my place nowhere.
15. As a student, I want Add page and Insert page after to add the page inside the Chapter I'm in, so that a chapter grows where it belongs.
16. As a student, I want to long-press a Chapter's name to rename it ("Ch 3 Thevenin"), so that I find chapters by topic. It works from two Chapters on.
17. As a student, I want Export with ink to give one PDF with every Chapter's pages in order (c1 p1, c1 p2, c2 p1 …), so that the export reads as one continuous Notebook.
18. As a student, I want a Red ink row or an Entry's "Open in Document" to open the Chapter holding that page, and a page jump to count within the Chapter shown, so that every link still lands on the right page.
19. As a student, I want removing a Chapter's only page refused with a message, so that a Chapter never ends up empty.
20. As a student, I want a Notebook without Chapters to open as "Chapter 1" with its file left as it is, and a lecture PDF to show no Chapters, so that nothing I have changes by itself.
21. As a student, I want adding, renaming and page changes in Chapters to be undo steps, so that a slip is easy to take back.

### New Notebook

22. As a student, I want a + Notebook button on the home screen and in the Document toolbar that asks for a background and makes a Notebook in the course I'm in (its `pnotes` folder when it has one), so that a new Notebook is one tap away.
23. As a student, I want + Notebook with no course to work out from (on home with nothing open) to ask for the folder, so that the Notebook never lands somewhere random.

## Implementation Decisions

### Scratch pad (finishes ticket 53)

- The Lasso on a Question comes after the panel (ticket 60), and offers Move, Delete and the pen colours (ticket 73), but no resizing.
- **One Undo and Redo (ticket 86).** The pair in the toolbar acts on the side used last: the page, or the Question showing. A side is used when the pen comes down on it, or when a finger changes its ink (Finger erase, the Lasso menu, a two- or three-finger tap). The two histories stay separate. With one side showing, it is that side.
- **The drag bar (ticket 86)** between the page and the panel shares out the width: each side keeps a quarter and at least 240 dp, or half where two such sides don't fit. A double-tap makes them equal. One width is kept for every Document. Only a finger moves it, and not while the pen writes beside it. `panes/SideBySide.kt` takes any two sides and a name to keep the width under.
- Ticket 53 Part 1 stays as merged: one Question per file in `<name>.pdf.scratch/`, Versions inside the pad, carried on rename and move, hidden in the tree, never exported.
- **The Send marker gains two fields**: `kind` (`"done"` or `"stuck"`) and, for Done with a pick, `confidence` (25, 50, 75 or 100). Skip leaves `confidence` out. A Stuck marker never has one. The rest is unchanged (`questionId`, `heightPt`, `timestamp`). Readers treat a marker without `kind` (written by Part 1's code) as Done with no Confidence.
- The marker is still written only after the Question saves, and is never replaced.
- **The marker reaches Drive with FolderSync like any file.** This repo has no watcher for it.
- **Instant Send (ticket 71)** posts each Send to a receiver after its marker is written: once, off the pen and save threads, for 5 seconds at most. The request is in `docs/how-it-works.md`, "Instant Send", and why it takes only `https` in decision 0013. What a receiver does with a Send isn't this repo's.
- **Replies (ticket 76)** come back through the pad's `replies/` folder, which only the study chat writes and the app only reads. The names, and what each part of the app does with the folder, are in `docs/how-it-works.md`, "Replies from the study chat". They show below the Question's page, never on it, so the pen can't write on one.
- **Asked questions (ticket 81)** come through the pad's `asked/` folder, which only the study chat writes. The page that answers one is an ordinary Question. What ties them is a file of its own, since an older app refuses a Question file with an unknown field. The marker gains an optional `askedId`.
  The app also asks the receiver for new questions and Replies, and keeps them in private storage until the sync brings them. The rules and names are in `docs/how-it-works.md`, "Questions from the study chat".
- **The AI panel (ticket 90)** lists the pad's `replies/` and the new `lessons/`, which only the study chat writes. Beside it one side shows, never two: the scratch panel being open or folded is the switch, so nothing new decides when ink is saved.
  What an arriving item turns is one rule in `core` (`scratch/SideTurns`): a default, not the owner's pick, so it may change. The panel can be on for any Document. The rules are in `docs/how-it-works.md`, "The AI panel".
- **Next (ticket 88)** leaves a marker of its own, `sent/next-<timestamp>.json`, and is posted like a Send. "Ask me first" about unsent writing is the owner's pick. The rules are in `docs/how-it-works.md`, "Next".
  Two are the lead's choices, not his picks, so they may change: a page passed with Skip it gives way to the next question while nothing on it changes, and a Next within 2 minutes of a Send names it in `after`.
- **Ask (ticket 91)** is a Send of kind `ask` on a Question. On the Document's page it leaves a marker of its own, `sent/ask-<timestamp>.json`, with the page and a box round the new ink. The rules are in `docs/how-it-works.md`, "Ask", and the choices made in the ticket.
- **The `~/ee` side** (not this repo): `ink_view.py` gets a way to render the newest sent Question of a paired course with its kind and Confidence. It is asked for in `~/ee`, and the revise quiz rule there already grades with Confidence.

### Keys and mouse

- Number keys live in the same place as the Ctrl shortcuts (`KeyShortcuts`): a key with no modifier is a scratch key only while the scratch panel shows and no text field has focus. One press sends once, so holding a key repeats nothing.
- The mouse wheel (`ACTION_SCROLL`, vertical axis) scrolls the view under the pointer: a Document's pages or the scratch page. A pinch zooms either (ticket 87 for the scratch page). Ctrl + wheel zooming is out of scope.

### Chapters

- **Only Notebooks have Chapters.** A lecture PDF is already one chapter.
- **A Chapter is a named run of the page list.** The Notebook's Ink file gains an optional `chapters` list, each item `{"name": "...", "firstPage": <page ID>}`, in page order. A Chapter runs from its first page up to the next Chapter's first page. The first Chapter always starts at the Notebook's first page.
  Without the field, the Notebook is one Chapter, shown as "Chapter 1"; the field is written once he adds another.
- **Bad boundaries never cost ink.** With an unknown page, a wrong order or a first Chapter that isn't at the first page, the Notebook opens as one Chapter with a warning and stays editable.
- **The page list itself doesn't change.** Export with ink, the Red ink list, Revision log Entries, Send to and `ink_view.py` keep reading one ordered list, so the export comes out continuous with no export change. Older app builds ignore the field.
- **+ Chapter** inserts an Inserted page after the Notebook's last page, with the Notebook's background, and adds a Chapter starting there named "Chapter N" (the lowest N not taken).
- **Add page and Insert page after** insert inside the current Chapter: Add page goes after the Chapter's last page, not the Notebook's.
- **Removing a Chapter's first page** makes the next page its first. Removing its only page is refused. A Notebook's own first PDF page can't be removed, as today.
- Chapter changes are Document session operations and undo steps, like insert and remove page.
- **The viewer shows one Chapter:** the page list filtered to it. The page indicator counts within the Chapter ("3 / 5"). Each Chapter's scroll position is kept while the Tab is open, and the open Chapter is saved with the Layout. A page jump counts the same way. Opening a page by ID (Red ink row, Entry) switches to its Chapter first.

### + Notebook

- Reuses New Notebook (ticket 37): same background choice, same naming, same `pnotes` rule. "The course I'm in" is the Course folder of the Document in the Focused Pane. On home it is the Course folder of the newest Recent Document. With neither, it asks for the folder.

## Testing Decisions

- Test behaviour at the existing seams, with no new seam: **`ScratchStore`** (prior art: `ScratchStoreTest`) for the marker's `kind` and `confidence` and the old-marker case; **the Ink file codec and Document session** (prior art:
  `DocumentSessionTest`, the Inserted page tests) for Chapters: round trip, a file without the field, + Chapter, Add page inside a Chapter, removing a first page and an only page, undo and redo, and Export producing the same pages in order with and without Chapters; **the Study folder** (prior art: the Notebook naming tests) for + Notebook's folder choice.
- The key map is a plain function from key and state to an action, unit-tested like `KeyShortcuts`.
- The panel, the wheel and the ‹ › view are checked on the emulator with `verify-ricknotes`, and by the owner on the tablet (each ticket's PR lists its check).

## Out of Scope

- The receiver, and how it wakes the Claude chat.
- Confidence on anything but a Done send (Mistakes, Review cards).
- Chapters in a lecture PDF or any Document that isn't a Notebook; moving pages between Chapters; reordering or deleting Chapters; PDF bookmarks per Chapter in the export.
- The concept graph view (waits on `~/ee`, above).
- Ctrl + wheel zoom and other mouse gestures.

## Further Notes

- The tutor side of these ideas is already in `~/ee`: the revise quiz grades with Confidence and reads RickNotes working on right answers too (`~/ee/.claude/skills/revise/references/quiz.md`, 19 Dec 2026). Only `ink_view.py`'s scratch reading is missing there.
- Done when: on the tablet, a Question written in the pad and sent with key 2 shows as "Done, 75%" when the chat runs `ink_view.py`; a Notebook with three Chapters switches with ‹ ›, keeps each Chapter's place, and its Export opens in another reader with every page in order; + Notebook from a lecture makes a Notebook in that course's `pnotes`.
