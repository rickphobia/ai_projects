# RickNotes

An Android tablet app for studying lecture and tutorial PDFs with a pen, with a Revision log for red-ink Mistakes and Key points.

## Files

**Study folder**:
The one folder of courses, chapters and PDFs that the app shows. The app is a window onto it and keeps no library of its own. On the tablet it is a `usm` folder that mirrors chosen Course folders of Drive `usm/` at the same paths, one sync pair each.
_Avoid_: vault, library, workspace

**Course folder**:
The folder for one course, such as `y1s1/circuit`. Folders two levels inside the Study folder (semester, then course) are Course folders, and any folder can be marked or unmarked as one by hand. The folders inside one marked by hand belong to it. Each Course folder has its own Revision log.
_Avoid_: subject, module

**Document**:
A PDF in the Study folder, opened for reading and writing on. The PDF itself is never changed.
_Avoid_: note, file (when the PDF is meant)

**Notebook**:
A Document the app created itself: a new PDF of blank A4 portrait pages with a blank, lined, grid or dotted background. Once created it is a Document like any other.
_Avoid_: canvas, board, blank PDF

**Chapter**:
A named run of a Notebook's pages, shown on its own: the Document screen shows one Chapter at a time, and ‹ › moves between them. The pages stay one list in order, so an Export runs through every Chapter. Only Notebooks have Chapters.
_Avoid_: section, column, tab

**Ink file**:
The file beside a Document that holds everything drawn or pasted on it: strokes and Pictures.
_Avoid_: annotations, overlay, notes file

**Recent Documents**:
The last 8 Documents opened, newest first, shown as a row at the top of the home screen.
_Avoid_: history, recents list

**Document session**:
The app's hold on one Document's ink while it is open: it loads the Ink file, keeps the strokes, and saves them back. One per Document, even when it is open in two Tabs.
_Avoid_: editor, controller

**Version**:
One earlier copy of an Ink file, kept on the tablet as a last resort. One is taken when a Document is opened, unless nothing changed since the last one, and at most every 15 minutes of writing after that. The app has no screen for them; getting old ink back goes through Drive's own version history first.
_Avoid_: backup, snapshot

**Conflict copy**:
A second copy of a file kept when both sides changed it: made by the sync app, or by RickNotes when a save finds the file changed on disk since it was read. RickNotes warns about it and never merges it.
_Avoid_: duplicate

**Inserted page**:
A blank A4 page added between a Document's pages, with a blank, lined, grid or dotted background. It lives only in the Ink file; the PDF is never changed. Only inserted pages can be removed.
_Avoid_: extra page, blank page

**Office file**:
A pptx or docx in the Study folder. The app can't open it; the course-files daily job puts a PDF of it beside it in the paired courses.

**Orphaned ink**:
An Ink file whose PDF is missing, usually because the PDF was renamed or moved outside the app.

**Export**:
A new PDF of a whole Document with its ink drawn in: its pages, Inserted pages, Pictures and strokes, under the Document's own name. It is made to be shared, through the Share sheet or Send to, and never kept in the Study folder.
_Avoid_: flatten, print, copy with ink

## Writing on a page

**Stroke**:
One continuous pen or highlighter line, from pen down to pen up.
_Avoid_: line, path, mark

**Red ink**:
Strokes drawn with the red pen. Red ink means "I got this wrong".
_Avoid_: correction, annotation

**Red mark**:
Red strokes on one page written close together in time and on the page, counted as one mistake. Offered in the Red ink list once its last stroke is over a minute old, until it is added as a Mistake or hidden as Not a mistake. Strokes made red with the Lasso never become one.
_Avoid_: red group, error, correction

**Finger erase**:
An optional setting, off by default, where one finger on the page erases whole strokes instead of scrolling. Two fingers always scroll and zoom.
_Avoid_: touch eraser, palm mode

**Resting hand**:
A palm or the side of a hand on the screen while writing. The app ignores it: it never scrolls, marks or erases. A finger counts as one if it lands while the pen hovers or touches or just after, or if its contact is wider than a fingertip.
_Avoid_: palm mode, touch rejection

**Eraser ring**:
The ring that shows how far the Eraser reaches while it hovers over a page. It is never ink. The setting calls it "Ring round the Eraser".
_Avoid_: cursor, pointer

**Scribble**:
A quick pen stroke back and forth over ink that erases that ink. It is never kept as a Stroke itself. The setting calls it "Scribble to erase".
_Avoid_: scratch-out, scratch (that is the scratch pad), doodle

**Favourite pens**:
The short list of pen colours that tapping the current pen in the toolbar cycles through.

**Lasso**:
The tool that draws a loop around part of a page. The loop selects your own strokes (and any Pictures it goes round, which move, copy and cut along with them) to move (on the page, across pages or across Chapters with Move), recolour, resize, copy, cut or delete them, and can also be cut out as a Snip to add to a Revision log.
_Avoid_: select tool

**Cut**:
Strokes taken with the Lasso to be pasted somewhere else. They stay where they are, faint, until they are pasted, so a Cut never loses ink.

**Picture**:
An image placed on a page, such as a dropped screenshot, drawn over the page and under the ink. Its image is kept in the Document's `.assets` folder and it is recorded in the Ink file; the PDF is never changed.
_Avoid_: image, attachment, sticker

**Snip**:
A picture cut out of part of a rendered page, including the slide and any ink on it, from a Lasso loop or the Snip tool. A snip can be pasted, added to a Revision log, or shared to another app.
_Avoid_: clip, crop, screenshot, region, lasso

**Preset**:
A named prompt, such as "Answer only" or "Chapter overview", sent along with one Document, the two Documents in the Panes, or a Snip to the Gemini or Claude app.
_Avoid_: template, mode

## Scratch pad

**Scratch pad**:
A Document's own set of Questions, in a side panel of the Document screen, for rough working. It is kept beside the Document in `<name>.pdf.scratch/` and stays out of Export with ink, the Revision log and the Red ink list.
_Avoid_: scratchpad, working pane, draft

**Question**:
One numbered page of a Scratch pad, for the working of one question. It has a fixed width, whatever the zoom or the panel's width, and grows downward when a stroke ends near its bottom. It is saved from its first stroke on.
_Avoid_: scratch page, problem

**Send marker**:
A small file a Question leaves in its pad's `sent/` folder when Done or Stuck is pressed, written only after the Question saves. It records which button was pressed and, for Done, the Confidence. A Claude chat reads the newest one with `~/ee`'s `ink_view.py`.
_Avoid_: signal, ping, notification

**Reply**:
The study chat's answer to a Question: a picture, its text or both, in the pad's `replies/` folder. Only the study chat writes them, and RickNotes only shows them, under the Question or in the AI panel. One whose Question is gone is a loose Reply.
_Avoid_: answer, message, comment

**Asked question**:
A question the study chat asked, in the pad's `asked/` folder: a picture, its text or both. It shows read-only at the top of the Question that answers it. Only the study chat writes them.
_Avoid_: prompt, exercise, incoming question

**Lesson**:
An explanation from the study chat, in the pad's `lessons/` folder: a picture, its text or both, sometimes a **moving drawing** (a machine the student moves with a finger), and optionally a topic shown beside its heading. It shows in the AI panel, with nothing to answer. Only the study chat writes them.
_Avoid_: explanation, message, tutorial

**AI panel**:
The left side of the Document screen, when it is on: the Document's Lessons, Replies and Asks in one list, oldest first. Beside it only one side can be written on: **Learning** is the Document's page and **Doing questions** its Scratch pad.
_Avoid_: chat, AI tab, tutor panel

**Instant Send**:
A Send that also goes straight to a receiver, once its Send marker is written. It is off until a receiver's address is set.
_Avoid_: push, upload

**Receiver**:
A program the owner runs on their own computer that takes instant Sends and hands out new asked questions, Replies and Lessons. RickNotes only knows its address.
_Avoid_: server, backend

**Done / Stuck**:
The two send buttons on a Question. Done means "check my working", and asks for a Confidence first. Stuck means "give me a hint".

**Next**:
The button that tells the waiting study chat to go on to the next concept, example or question. It leaves a marker of its own in the pad's `sent/` folder.
_Avoid_: continue, skip, advance

**Stop**:
The button that tells the study chat to mark what is there, wrap up and end the session. It sends the writing of the open Question as unfinished first, and can be undone for 5 seconds.
_Avoid_: end, quit, finish

**Rest**:
A break of 5, 15 or 25 minutes, and the button that begins it. It ends with **I'm back**, which sends a **Back**, or with any other tap to the study chat.
_Avoid_: pause, timer, snooze

**Ask**:
The button under a Question or, with the AI panel on, under a page that turns circling on so the student can draw a
loop around what they don't get, on the page, on a Question or on an item in the AI panel (a Lesson, a Reply or an
earlier **You asked**). When the pen lifts it waits 3 seconds with **Undo**, then sends the circled part. The study
chat answers it and never marks it: an Ask is no answer. The AI panel lists it as **You asked**.
_Avoid_: query, help, asked question (that one is the study chat's)

**Waiting line**:
The line by the buttons that says what became of the last Done, Stuck, Next, Ask, Start, Stop or Back, until its answer comes.
_Avoid_: toast, status bar, spinner

**Start**:
The button that opens a revise session with the study chat for a Course folder: to carry on, with something **Suggested** or from the **Queue**, with the student's own words, or to be taught one folder or PDF.
It opens the **study Notebook**, the one the course's sessions go in: the Notebook the student is in, or else the one last used in the course with the AI panel on, or else "Study notes". A Start leaves no marker.
_Avoid_: begin, launch, new session

**Suggested**:
What the receiver offers to start with, at most four: what is due, mistakes to redo, the next chapter.
_Avoid_: recommended, presets

**Queue**:
The student's own list of what to start later. The receiver keeps it, and an entry leaves it when its session has opened.
_Avoid_: to-do list, backlog

**Confidence**:
How sure the owner is of a Done answer: Guess 25%, Unsure 50%, Fairly sure 75% or Sure 100%, or left out. The tutor treats a miss at 75% or more as a misconception and a right answer at 50% or less as a guess.
_Avoid_: certainty, rating

## Revision log

**Revision log**:
One course's list of things to revise: Mistakes to redo and Key points to remember. It lives in its Course folder.
_Avoid_: error log, correction book, mistake book, error_logs.pdf

**Log PDF**:
A Revision log exported for print or sharing: `<course> revision log.pdf` in its Course folder, with the Entries the Revision log screen's filter shows. Each export replaces the last one.
_Avoid_: report, printout, export file

**Entry**:
One item in a Revision log: a Snip of where it came from, labelled with Document, page and date, with an optional category and "why" line. Every Entry is either a Mistake or a Key point.
_Avoid_: error, record, card

**Mistake**:
An Entry for something you got wrong or didn't understand. It comes back in Review, where you write a Redo.
_Avoid_: Wrong entry, Confused entry

**Key point**:
An Entry for something important the lecturer said. It comes back in Review like a Mistake, with no Redo.
_Avoid_: highlight, note

**Redo**:
One attempt at a Mistake again, written by hand on a blank area under its front in Review. Optional.
_Avoid_: retry, review

**Review**:
Going through every Entry due today, from every Revision log, one card at a time: its front (the Snip without ink), then Show answer for its back (with ink and the "why" line), then Again or Good.
_Avoid_: quiz, study session, flashcards

**Due**:
An Entry is due when its due date is today or earlier. It is first due 3 days after it was added; Good stretches the gap 2.3 times (3, 7, 16, 37 days); Again makes it due tomorrow and starts the stretching over.
_Avoid_: overdue, scheduled

## Screen

**Pane**:
One side of the split view, holding one or more Tabs. There are at most two.
_Avoid_: window, split, editor

**Divider**:
The line between two Panes. Dragging it with a finger resizes them; its position is saved with the Layout.
_Avoid_: splitter, separator

**Focused Pane**:
The Pane last touched. A Document opened from the home screen or the tree drawer goes there.
_Avoid_: active pane, current pane

**Tab**:
One open Document inside a Pane.

**Page sidebar**:
The panel at the left of a Pane with the Document's pages as thumbnails, and its Outline if it has one. It belongs to one Tab, and isn't saved.
_Avoid_: navigator, page panel, tree drawer (that one shows files)

**Outline**:
The headings a PDF brings with it, each leading to a page. Chapters are the app's own, and only in Notebooks.
_Avoid_: table of contents, bookmarks, chapter list

**Layout**:
The Panes, their Tabs with each Tab's page and zoom, and which Tab each Pane shows. Saved so it comes back after a restart.
_Avoid_: workspace, session

## Building it

**Milestone**:
One step of the build order, done only when its "done when" test passes on the tablet with the owner holding the pen. A milestone is made of several tickets.
_Avoid_: phase, release

**Preview app**:
The separate "RickNotes Preview" app that a pull request's build installs as, pointed at a copy of the Study folder. The real notes are only ever opened by "RickNotes".
_Avoid_: demo, test build, beta
