# History: RickNotes

Why things in RickNotes' docs (`README.md`, `GLOSSARY.md`, `docs/spec.md`, `docs/decisions/`) changed, and what they said before. Read it when you need the reason behind a change or the earlier wording. Main files say what's true now.

Covers: `projects/ricknotes/README.md`, `projects/ricknotes/GLOSSARY.md`, `projects/ricknotes/docs/`

## README.md

### Intro

- **2026-12-14: replaced "an error log" with "a Revision log".** Was "An Android tablet app for studying PDFs with a pen: it writes ink beside each PDF instead of into it, and collects red-ink mistakes into an error log." Why: `GLOSSARY.md` defines **Revision log** and lists "error log" under `_Avoid_`.

### Status

- **2026-12-28 (ticket 128): Lasso moves cross pages and Chapters, and take enclosed Pictures along.**
  Was "**Lasso colour and size** (tickets 73 and 124) — Loop some strokes, then tap a colour in the menu to recolour
  them, or drag the box's bottom-right corner to resize them...". Why: the student asked to move Lasso selections
  across pages and Chapters (ticket 128).

- **2026-12-28 (ticket 126): Milestone 6 names the Export with ink toolbar button.** Was "Export with ink (PDF pages with strokes, Inserted pages and Pictures)". Why: the owner chose to move Export with ink out of the Send to menu to its own toolbar button (ticket 126).

- **2026-12-14: replaced the single-paragraph Status with a short list of milestones done, what is next, and known open checks.** Why: the old Status was one 13,193-character paragraph that left out tickets 19, 28 and 33, held a stray `amp;`, repeated feature descriptions already covered under "How it works", and still said milestones 1 and 2 were waiting on their tablet checks while not listing the two unchecked ticket items (tickets 24 and 45). The old paragraph verbatim:

> `in progress`: tickets 01-06 (milestone 1, waiting on its check on the tablet), 07 (shareable log), 08 (first ink), 09 (saving ink), 10 (Versions), 11 (pens and highlighter), 12 (eraser, undo and redo), 13 (Lasso), 14 (palm safety and finger gestures; with these, milestone 2 waits on its check on the tablet), 15 (polished Document screen), 16 (floating Lasso menu), 17 (home screen tree), 18 (Course folders), 20 (Add mistake and Add key point), 21 (Revision log screen), 22 (Review), 23 (Redo), 24 (drop a screenshot), 25 (move, resize and delete a Picture), 26 (drop a PDF in) 27 (Share → RickNotes), 29 (Tabs in one Pane), 30 (split into two Panes), 31 (divider and moving Tabs), 32 (tree drawer), 34 (rename, move and new folder), 35 (Orphaned ink), 36 (Inserted pages), 37 (Notebooks), 38 (Send to with Presets) 39 (Conflict copies and the FolderSync setup), 40 (Red ink list), 41 (Not a mistake), 42 (Add mistake from a Red mark), 43 (open zoomed to the Red mark), 44 (no duplicates from the Lasso or deletes), 45 (export a Revision log as PDF), 46 (Send both Panes), 47 (sync setup for the `usm` mirror), 48 (Versions only when the ink changed), 49 (Export with ink), 50 (Inserted pages and Pictures in the Export) and 51 (Presets send with ink). On first launch the app asks for "All files access", then for the Study folder. The home screen shows a "Review · N due" button, then Recent Documents (the last 8 opened), above a tree of the Study folder that opens on the most recently used semester; folders collapse and expand, folders three levels in (`Y1/Sem1/EE2001`) show as Course folders, long-pressing a folder marks or unmarks it as one, and Ink files, `.assets`, `.versions`, `_revision_log`, `_ricknotes` and temporary files are hidden. On the home screen, long-pressing a folder also offers New folder, New Notebook, Rename and Move to… (a folder picker), and long-pressing a Document offers Rename and Move to…; a New folder button makes one at the top. A renamed or moved Document takes its Ink file, `.assets` and Versions with it (they move first, and are moved back if a step fails), a name that is taken refuses the whole change with a message, and nothing is ever overwritten; its Tabs, Recent Documents, reading position, any Course folder marks and its Revision log Entries follow the new name (decision 0007). New Notebook asks for a blank, lined, grid or dotted background and makes a one-page A4 PDF with it printed in, named `Notes <date>.pdf` (`(2)`, `(3)` … when taken), in the long-pressed folder or in its `pnotes` folder when it is a Course folder that has one; a name box offers a new name, and Open (or Keep this name) opens it. On a Notebook's last page, Add page beside the page menu adds an Inserted page with the same background. There is no Delete. An Ink file whose PDF is missing (say, the PDF was renamed with a file manager) shows greyed in the tree as Orphaned ink, and tapping or long-pressing it offers "Link to PDF…": a list of the PDFs in the same folder with no ink yet, and picking one renames the Ink file, `.assets` and Versions to match it (a name that is taken refuses with nothing moved). Settings has "Change folder" and "Share log", and long-pressing its title opens a hidden pen test screen. Tapping a PDF opens it as a Document that scrolls continuously from page to page, in a Tab of the Document screen (or selects its Tab if it is already open); the tab bar scrolls when full, tapping a Tab switches to it with its page, zoom and undo history kept, and its ✕ or Ctrl+W closes it. The split button in the toolbar, or Ctrl+\\, opens the current Document in a second Pane at the same page (or, with two Panes open, in the other one): side by side in landscape, stacked in portrait. The Pane last touched is the Focused Pane, marked with a thin outline, and a Document opened from home goes there; closing a Pane's last Tab closes the Pane. The divider between the Panes drags to resize them (each keeps at least a quarter of the screen) and a double-tap makes them equal; a Tab long-pressed and dragged onto the other Pane moves there with its page, zoom and undo history (moving a Pane's last Tab closes that Pane).amp; The tree button in the toolbar opens a drawer over the Document screen with the same tree as home, on the same semester: tapping a Document opens it in the Focused Pane, and long-pressing and dragging it onto a Pane opens it there; either closes the drawer. Each Pane scrolls, zooms and takes ink on its own, and the same Document in both shares its ink live and one undo history until its last Tab closes. Back goes home and keeps the Panes and Tabs, and they come back at their pages, with the Focused Pane and the divider, after a restart. A damaged or password-protected PDF shows a message instead. The pen writes with the pen or highlighter picked in the toolbar, erases whole strokes with the eraser, or with the Lasso draws a loop round strokes to select them (or taps a Picture to select it, and drags its corner to resize it), then drags them elsewhere on the page or deletes them from a small menu that floats beside the selection. The same menu has Add mistake and Add key point, which work even on a loop round no strokes: one tap adds an Entry to the Revision log of the Document's Course folder (`<course>/_revision_log/revision_log.json`, saved and Versioned like an Ink file) with two PNG Snips of the area, without and with ink, and an "Added to EE2001 · Edit" note sets a Mistake's category and a "why" line; a Document in no Course folder says how to mark one, and a damaged log is never written; Undo and Redo step through the changes made since the Document was opened. An open Course folder in the tree starts with a Revision log row: its Entries newest first, filterable by Mistakes and Key points; an Entry shows its Snips without and with ink, its category and "why" (editable), "Open in Document" (which opens at its page, or says "Document not found") and Delete after a confirmation; a Conflict copy of `revision_log.json` shows a warning and is never merged; a save that finds the log or an Ink file changed on disk since the app read it (say, brought down by the sync app) keeps that file as a Conflict copy instead of writing over it. Export PDF on that screen writes the Entries the filter shows, newest first, to `<course> revision log.pdf` in the Course folder, replacing the last export (it shows in the tree like any other Document), then opens the Share sheet: on A4 pages, each Entry shows its kind, Document, page and date, its category and "why", over its Snip with ink (cropped to the box for one from a Red mark), and no Entry is split across two pages. An empty list says there is nothing to export, and a write that fails says so and leaves the last export whole. Review shows every Entry due today from every Revision log in the Study folder (any `_revision_log`, so unmarking a folder hides nothing), one course at a time, with a course picker to review only one: a card's front is its Snip without ink, with a blank area under a Mistake's front where the pen writes an optional Redo; Show answer adds the Snip with ink and the why line beside it, and Again or Good schedules it and keeps the Redo with its Entry (as strokes in the log), where the Entry screen lists every earlier Redo with its date. A new Entry is first due 3 days after it was added, Good multiplies the gap by 2.3 (3 → 7 → 16 → 37 days), and Again brings it back tomorrow and starts over; each rating is kept in the log at once, so leaving halfway loses nothing, and there is no daily limit. One finger scrolls (and flings), two fingers pinch-zoom (1x to 5x) and pan; a finger never draws. A resting palm does nothing: fingers are ignored while the pen hovers or touches and for half a second after, and so is any contact wider than a fingertip. Settings has switches, all off at first, for Finger erase (one finger erases whole strokes instead of scrolling), two-finger tap to undo and three-finger tap to redo. Strokes stay on their spot of the page at any zoom and are saved to an Ink file beside the PDF 2 seconds after the last stroke and whenever the app goes to the background, so they are there after a force-close; a Version of the Ink file is kept on every open where the ink changed since the last Version, and every 15 minutes of writing (newest 10; see "Getting old ink back"). A failed save shows "Not saved" until a retry works; an unreadable Ink file opens the Document read-only and is never overwritten; a PDF whose page count changed shows a warning; a Document whose Ink file has a Conflict copy from the sync app asks Keep mine or Keep the other before the pen writes, and the side not kept becomes a Version. Share → RickNotes from another app takes PNG, JPEG and WebP images and PDFs: a PDF opens a folder picker at the last Document's folder and is copied there and opened; an image opens the last Document at its page with the Picture in the middle of the screen, selected so the pen can move it, and a "Different Document…" choice; with no Document opened yet it asks for one first. Pages turn sharp again a moment after the view stops moving. The Document toolbar is icons (long-press one for its name) and the app follows the tablet's dark mode, with PDF pages staying white. The page indicator ("12 / 100") jumps to a page when tapped, and each Document reopens at the page and zoom it was left at. The ⋮ button beside it is the page menu for the page on screen: Insert page after, with a blank, lined, grid or dotted background, adds an A4 Inserted page and scrolls to it, and Remove page (only on an Inserted page) removes it, asking first if it has ink; both are undo steps, and page numbers count Inserted pages. The Send to button in the toolbar lists the Presets under the Gemini app and the Claude app: choosing one puts its prompt on the clipboard and shares the PDF to that app, which opens in split screen beside RickNotes where the tablet allows it and full screen otherwise (or through the full share menu when it is not installed); each Preset row says "with ink" or "no ink": an ink-off Preset sends the bare PDF, and an ink-on one sends an Export of the Document with its ink (made as Export with ink makes it, behind the same progress bar with Cancel), putting the prompt on the clipboard only once the Export is ready; a Document with no ink goes as it is. A cancel or failure shares nothing and leaves the clipboard alone; a Document whose Ink file can't be read goes bare with a note that the ink was left out, and one with a Conflict copy waiting asks for Keep mine or Keep the other first. When the two Panes show two different PDFs, the menu starts with This Document or Both Panes (naming both, This Document picked each time it opens): Both Panes sends the two PDFs in one share, the one Send to was opened from first, with any Preset; with an ink-on Preset each goes with its own ink. A new Presets file also has "Overview with tutorial" for the lecture and its tutorial. Export with ink, the menu's last row, makes a new PDF of the whole Document named like it (`Week 3 tutorial.pdf`): the PDF's own pages kept as they are, sharp with selectable text, with the pen, red ink and see-through highlighter strokes drawn on them as on screen, Inserted pages in their place as A4 pages with their blank, lined, grid or dotted background, and Pictures where they sit on the page, under the strokes. A progress bar ("Page 12 of 100") with Cancel shows while it is made, then the Share sheet opens; no copy is kept in the Study folder, and the PDF itself never changes. A Document with no ink shares the PDF as it is; one whose Ink file can't be read says "Ink can't be read, so it can't be exported" and points to Getting old ink back, one with a Conflict copy waiting asks for Keep mine or Keep the other first, one whose Picture image is missing from `.assets` says so, and a cancelled or failed Export says so; none of these shares anything. A "Red ink · N" badge in the Document toolbar counts the Red marks (red pen strokes grouped by when and where they were written, each offered once a minute old); tapping it lists them in page order with a small picture and the page number, and a row jumps to its page with a box around it. Add mistake on a row adds it to the Revision log as a Mistake whose Snips are the whole page, the one with ink with a box around the Red mark, and shows the "Added to EE2001 · Edit" note; a Red mark added never comes back, nor does red ink inside a Lasso loop added with Add mistake, or that of an Entry later deleted (its stroke IDs stay in the log). In Review and on its Entry screen such a Mistake opens zoomed to the Red mark with a margin, and pinching zooms out to the whole page and back in. Not a mistake on a row hides that Red mark for good (its stroke IDs are kept in the Ink file). Outside a Course folder the badge says how to mark one, and it is hidden while the Document or its Revision log is read-only. Every merge to `main` publishes a signed APK for Obtainium, and every green pull request a signed Preview app. Next: milestone 7, Simple UI, once it is grilled.

### Put a version on the tablet

- **2026-12-26: added "A new file format": a version reads a new format before a later one writes it.** Was:
  each codec had one number, `FORMAT_VERSION`, for both, so the release that learned a format wrote it at
  once, and any version before it refused those pages. Why: since the button can go back, the owner said yes
  to closing that gap (task card C565). CI compares with the version last offered to the tablet, not with the
  last merge: two merges on one day would pass while the tablet jumps over the one that only reads. A format
  that an offered version already writes passes, so an older version put back doesn't stop every other change. The
  button compares again: a change that passed CI can still be too new once the tablet went back (found by Codex).

### Signing key

- **2026-12-25: removed "Known limit until they move there".** Was "the four secrets still stand under the repository's own secrets, where such a branch can read them. Moving them needs the key's password, which only the owner has." Why: the four `RICKNOTES_KEY*` secrets now stand only in the environment `ricknotes-release`, and the repository's own copies are deleted.

### Configuration

- **2026-12-14: corrected to name all four loaders that write private app settings.** Was "App settings (the Study folder, Favourite pens, and the Finger erase, two-finger tap and three-finger tap switches) live in the app's private storage and are loaded, validated and saved in one place, `core/.../settings/SettingsLoader.kt`." Why: four loaders write to `SharedPreferencesSettingsSource` (`settings`): `SettingsLoader`, `CourseFoldersLoader`, `LayoutLoader`, and `RecentDocuments`. Also updated `RICKNOTES_BUILD_NUMBER` from "CI sets the run number" to "CI sets the run number plus 1000" to match `.github/workflows/ci.yml`.

### How it works

- **2026-12-14: fixed stale future tense and split long single-line paragraphs.**
  - Under `core`: was "It will hold all the rules (Ink files, the Document session, the touch interpreter, settings). Today it has the settings model and loader, ... the safe write, Versions and save timing that the Revision log will reuse too (`session/`), ...". Why: `core` already holds all rules, including `layout/`, `revisionlog/`, `redink/`, `logpdf/`, `presets/` and `export/`, and `RevisionLogSession` already reuses `session/`.
  - Under Inserted pages: was "`core`'s `ink/Paper` holds the paper geometry (A4, lines 8 mm, grid and dots 5 mm, light grey, 20 mm top margin) that Notebooks will share". Why: `home/NotebookPdf.kt` (and `export/ExportPaper.kt` and `logpdf/LogPdfDrawing.kt`) already share `core`'s `ink/Paper`.
  - Under Tabs: was "Today it holds one Pane, an ordered list of Tabs and the selected one; ... Tabs stay open while the Document screen shows; going home closes their sessions (after saving), and a second Pane with shared sessions comes in ticket 30." Why: tickets 30–33 added two Panes, the draggable divider, dragging Tabs across Panes, and `SharedSessions` via `InkSessions`.
  - Long single-line paragraphs under "How it works" were split into shorter paragraphs (under 600 characters per line) without dropping technical details.

### Debugging

- **2026-12-14: updated the Preview job name to match `.github/workflows/ci.yml`.** Was "the `preview` job in the PR's `ricknotes` run publishes it". Why: `.github/workflows/ci.yml` (`name: ci`) replaced `ricknotes.yml`, and its Preview job is named `ricknotes-preview`.

### Development: the device tests

- **2026-12-25: they run every night on GitHub.** Was "The last task only compiles the device tests; CI runs none of
  them." Why: a broken pen was found only when a builder ran the right class by hand, or by the owner. They stay out of
  the merge check for now, because an emulator can fail a test that is fine, and one red would hold every merge.
  Decision 0012 and the test files' own comments said "CI doesn't run device tests" and now say it runs them at night.

### Reference sections moved to `docs/`

- **2026-12-14: moved long reference sections out of `README.md` to bring it under 150 lines (plan task AI-19).** Moved verbatim, updating only relative link targets: `Configuration` and `Pinned versions` to `docs/configuration.md`; `How it works`, `Folder layout` and `Pen buttons` to `docs/how-it-works.md`; `Getting old ink back` and `Debugging` to `docs/debugging.md`. `README.md` keeps the intro, `Status` (unchanged from AI-20), `Requirements`, `Setup`, `Build`, `Test`, `Install on the tablet`, `Signing key`, links under `Reference`, and `Decisions`.

## GLOSSARY.md

### Intro

- **2026-12-14: replaced "error log" with the glossary's own term.** Was "An Android tablet app for studying lecture and tutorial PDFs with a pen, with a red-pen error log that fills itself." Why: `GLOSSARY.md` defines **Revision log** and lists "error log" under `_Avoid_`, and Red marks are offered in the Red ink list and added with a tap rather than collected automatically.

### Course folder

- **2026-12-22 (ticket 67): Course folders are two levels in.** Was "The folder for one course, such as
  `Y1/Sem1/EE2001`. Folders three levels inside the Study folder are Course folders, and any folder can be marked or
  unmarked as one by hand." `docs/how-it-works.md` ("Sync app") said "A course folder that isn't three levels down is
  marked as a Course folder by long-pressing it in the tree, once." Why: the tablet holds short `semester/course`
  folders (`y1s1/circuit`), so every course had to be marked by hand; decision 0011.

### Scratch pad

- **2026-12-28 (ticket 125, round 2): Ask circling also works on AI panel items when the receiver lists `circle`.**
  `GLOSSARY.md` and `README.md` noted only the page and Question; `docs/how-it-works.md` had only the page and Question
  columns. Added the item Ask contract (`about`, pixel `boxPt`/`pageSizePt`, no `questionId`/`pageId`/`pageNumber`),
  the `circle` capability check, `PointerEventPass.Initial` pen capture with `PixelCopy` for words-only items and live
  drawings, and the new "You asked" titles.

- **2026-12-28 (ticket 125): Ask turns circling on with a 3-second Undo.** Was "The button that sends the student's own
  handwritten question, from a Question or from the Document's page." (and in `README.md`: "Write a question of your own
  and tap **Ask**, under a Question or, with **AI** on, under your page."). Why: the owner asked "the ask should be like
  a lasso when i press the ask button, then i can circle the part i dont get it, i wanna it work in learning, in doing
  questions, in the ai panel too".

- **2026-12-22: a Question grows when a stroke ends near its bottom, and is saved from its first stroke on.** Was "grows downward as the pen nears its bottom".
  Why: growing under a moving pen left the page taller after a cancelled stroke, and opening the panel saved an empty Question (ticket 61).

## docs/how-it-works.md

### Touch and ink: when a stroke is kept

- **2026-12-23 (ticket 85): a stroke is kept when the pen lifts.** Was "Once finished, Ink hands it back; it becomes a
  `core` Stroke kept in `ink/DocumentInk`". Why: Ink hands nothing back to a page that has gone, so on the emulator only
  1 of 20 last strokes was kept when the Tab was closed at once.

- **2026-12-23 (ticket 93): a closed page lets go of its ink view, and its thread ends.** Was "`ink/SafeInkClose` holds
  Ink's thread until they are closed" and no more. Decision 0014 said of the threads that they "pile up as before, and
  closed pages stay in memory ... a fault of its own, not fixed here". Why: 300 switches between two Questions added
  about 560 MB of pages and threads. The buffers Ink forgets (about 740 MB before, 680 MB now, computed) are left for ticket 100.

- **2026-12-24 (ticket 100): a stroke made right after a switch to another Question waits for its page.** Was nothing
  about it. Why: about 7 in 100 such strokes were lost or landed on the page being left on a slow emulator, each one that
  came before the new page was laid out. A stroke's time is now when the pen lifted, not when it was saved.

### When ink is saved

- **2026-12-22 (ticket 84): a save also starts at most 10 seconds after the oldest unsaved change.** Was "A save runs 2
  seconds after the last stroke". `docs/spec.md` said the same (story 42, "Saving" and "Rules that protect notes").
  Why: every stroke started the 2 seconds again, so writing without a pause saved nothing. Killed after 60 seconds of
  writing on the emulator, the scratch pad lost 74 of 74 strokes and the page 6 of 74.
  A change after a failed save used to put the retry off to 2 seconds after that change; the retry now keeps its 5
  seconds, so more writing neither delays it for ever nor writes to a failing disk more often.
  The scratch pad used to take a Version at every save. Ten of them, 10 seconds apart, would have covered under two
  minutes of writing, so it now waits 15 minutes between them, as the Ink file does.

### How a palm is kept out

- **2026-12-22 (ticket 77): the pen's stroke is whole when a palm that landed first lifts.** Was "Compose also sends
  one when a palm that landed before the pen lifts mid-stroke, and drops the rest of that stroke; `ink/PalmLift` keeps
  what was written up to there." Why: Compose no longer cancels there (decision 0012), so nothing has to be guessed.

### Ask

- **2026-12-28 (ticket 125): Ask circles a region and sends on pen lift with 3 s Undo.** Was a single tap sending the
  page written on since the last Lesson, Reply, asked question or Ask (`askBox`, `pageToAsk(inView, …)`, `newSinceMs`),
  with Ask grey without ink, a double-tap rule suppressing a second tap within 1 s, and `PagePart`/`cutPicture` cropping
  only top and bottom at full width. Why: the owner asked "the ask should be like a lasso when i press the ask button,
  then i can circle the part i dont get it, i wanna it work in learning, in doing questions, in the ai panel too".

### Copy, cut and paste ink

- **2026-12-29 (ticket 131)** Only a removed page kept its current ink on Redo. Undo on the other side of a
  Cut could drop a move, yet undoing a redone erase brought the stroke back where the move had left it.
  Redo now records the current ink and drawing order. A move keeps its chosen destination and a recolour
  leaves the ink in place. A Cut checks where its source ink is now because its old page may be gone.

- **2026-12-29 (ticket 130)** Redo used to follow only the local history. Undo on the other side or closing its
  last Tab could leave the button active when the Cut could no longer be made, or grey when it could.
  Compose now watches the sessions checked by the Cut, with visibility separate from ink changes.
  Redo also used the original list of ink removed with a page. Undo on the source could drop a later move or
  erasure, so redoing the Cut put ink on a page whose removal no longer accounted for it. Each removal now
  records the page's current ink so Undo brings it all back.

- **2026-12-29 (ticket 129): Undo of a pasted Cut takes back later cuts of its ink first, strips leaving IDs from
  later steps, and Redo waits for its ink.** Was "`takeBack` removes only the IDs the first paste put on B" and
  dropped only later steps where `changesOnly` was true, while `canMakeAgain` checked only `havePagesOf`. Why:
  cutting pasted ink again gave it new IDs so Undo on the first side left a duplicate, mixed erasures or removed
  pages could bring leaving ink back a second time, and Redo on a later side before the earlier one could double ink.
  Also in ticket 129, `LassoTool.moveTo` now scales `grabOffset` by `InkLanding.fitScale` so a grabbed spot stays
  under the pen when shrinking onto a smaller page.

### Lasso

- **2026-12-28 (ticket 128): Lasso moves use `InkLanding` and `Change.Relocated` across pages, with edge scrolling and
  Move.** Was "The Lasso (`ink/LassoTool`, `ink/LassoMenu`) changes the strokes it holds with one `core`
  `session/StrokeEdit`: move, recolour or resize", "moving, recolouring, resizing and deleting what it selects is for
  the strokes, so none of them touches one", and `DocumentTouch.lassos` pinned every Lasso gesture to the page it began
  on while `ChapterNavigation` always called `lasso.clear()` when turning, adding or jumping Chapters. Why: a drag alone
  could not cross pages or reach another Chapter, and left Pictures behind (ticket 128).
- **2026-12-29 (ticket 128): updated pasted-ink wording in `docs/how-it-works.md` and `PagePaste.kt`.**
  Was "The pasted ink isn't selected then, as a drag moves strokes only and would pull them off the Picture." and
  "Dragging the selected strokes would pull them off their Pictures." Why: since ticket 128, a loop round strokes and
  Pictures moves them together, though ink pasted with a Picture is still left unselected.

### Export with ink

- **2026-12-28 (ticket 126): Export with ink runs from its own toolbar button (`sendto/ExportButton`).** Was inside
  the Send to menu (`Send to` → `Export with ink`), described as "**Export with ink** (ticket 49): ... In `app`,
  `sendto/InkExportRun` acts on it", and the folder layout line said `sendto/              Send to menu: Presets by
  target app, Both Panes, Export with ink and its progress dialog`. Why: the owner picked "Yes, own button: one tap,
  easy to find" (28 Dec 2026). **Save a copy…** stays in the Send to menu.

## .agents/skills/verify-ricknotes/features/export-with-ink.md

- **2026-12-28 (ticket 126): drive step 2 and "What it does" point at the toolbar button.** Was `` `Send to` → `Export with ink` `` and `` 2. Tap `Send to`, then `Export with ink`. `` Why: the row moved out of the Send to menu to its own toolbar button.

## docs/configuration.md and docs/debugging.md

- **2026-12-27: a retried CI build may ask Google's copy of Maven Central (`MAVEN_CENTRAL_COPY`).** Was: retries only
  waited, 60 s then 180 s. Why: the night build of 27 Dec, and a pull request's on 24 Dec, failed all three tries on a
  plugin that had not changed. The saved Gradle cache lacked 80 small files (the detekt plugin's among them), so
  each build asks Maven Central for them, and Gradle prints "was not found" when it is refused. The script now also
  logs what the servers answer.

## docs/decisions/0014-hold-inks-thread-while-it-closes.md

### What Ink keeps of a closed page

- **2026-12-24 (ticket 100): the buffers Ink forgets are closed too.** Was "**What stays:** the forgotten buffers, about 680
  MB in 300 fast switches", with 42 left by 104 switches. Why: they are graphics memory, and a long session could run out
  of it. Closing them only once the page was open had cost strokes, because Ink drew a second buffer for a page already gone.

## docs/decisions/0012-compose-sees-one-tool-per-gesture.md

### A palm that landed first on something else

- **2026-12-22 (ticket 79): the pen writes there too.** Was "**Known limit, older than this decision:** when the palm
  lands first on something else, such as the other Pane, the pen's stroke here doesn't arrive at all." Why: the owner
  agreed on 22 Dec 2026 to treat it as its own ticket, and this is it.

## docs/spec.md

### Testing Decisions: the on-tablet check

- **2026-12-22: the emulator check covers what isn't unit-tested.** Before, every ticket listed a short on-tablet check for the owner. He was being asked to repeat what the emulator had already shown, so now a ticket asks him only for what an emulator can't show.

## docs/decisions/0004-apks-from-github-releases.md

### The button (also README.md "Put a version on the tablet" and "Signing key", docs/spec.md)

- **2026-12-25: a merge no longer reaches the tablet by itself.** Was "Merging to `main` publishes a GitHub Release
  (`ricknotes-v<N>`) that Obtainium on the tablet installs". Why: every finished change was offered to the tablet at
  once with no way back, which is a risk in exam weeks. The owner chose "Yes, I press a button".
- **2026-12-25: the release key's place is an environment only `main` may use.** The README's "Known limit" said that
  a branch that edits the workflow file could still name the release secrets.

### The preview key (also README.md "Signing key", docs/spec.md "Platform and distribution")

- **2026-12-24: RickNotes Preview got a throwaway key of its own.** Was "All APKs are signed with one release key". Why: a pull request's build runs the code the pull request holds, and it was given the release key while doing so, so a bad change could have leaked the key that proves an update is genuine.

## docs/decisions/0009-study-folder-mirrors-usm.md

### Superseded deletions-off wording

- **2026-12-14: marked the deletions-off parts and duplicate-on-rename trade-off clearly as superseded.** Was a one-line note "**Deletions are now on:** decision [0010](0010-sync-deletions-on.md) replaces the deletions part of this record." while the title, body and Trade-offs still stated Sync deletions were off and renames left duplicates. Replaced the short note with a top callout and marked the superseded trade-off sentence inline.

## docs/specs/tutor-and-chapters.md

### Instant Send (stories 24–26)

- **2026-12-22 (ticket 71): a Send can go straight to a receiver.** Was "No watcher wakes the chat": the marker only
  went with the sync, and the owner typed "look" in the chat. Why: the owner asked for Sends to reach the study chat
  running at home at once, without typing.

### Story 18 and "The viewer shows one Chapter"

- **2026-12-22 (ticket 65): a page jump counts within the Chapter shown.** Was a number from the whole Notebook, which then
  opened the Chapter holding it. Why: the counter beside it says "1 / 2" for the Chapter, so typing 2 went somewhere else.

### Stories 13 and 20: the Chapter bar always shows

- **2026-12-24 (ticket 107): a Notebook with one Chapter has the bar too, and + Chapter sits in it.** Was "a Notebook
  without Chapters to look and work exactly as today": no bar until a second Chapter, and + Chapter in the toolbar.
  Why: the owner's study Notebooks have one Chapter, so he never saw the feature and thought it was gone.
- **2026-12-24 (ticket 107): the only Chapter's new name is saved.** Before, a lone Chapter was always left out of the
  Ink file, so its new name was lost on the next open. A lone "Chapter 1" is still left out.

### Why each idea was kept, changed or left waiting (grilling, 2026-12-19)

Three ideas came from the video *Agent Harness for Learning Things* (LearnHarness, `nfTDljFG2g0`), absorbed in `~/ee` on 19 Dec 2026 (`~/.claude/absorb-log.md`). The owner added two more during the grilling.

- **Scratch pad (continuous raw thinking): kept, as ticket 53 finished.** A scratch pad already existed as ticket 53 (Part 1 merged in PR #389). The owner chose "finish 53, and the tutor reads it", over dropping the pad for Inserted pages (working would mix into the notes and exports).
- **Ticket 53's watcher: dropped.** Ticket 53 Part 2 said FolderSync would carry the Send marker to Drive "for the watcher to wake the open chat once"; no watcher existed. The owner chose to type "look" in the chat instead, and asked for two buttons rather than one: Done ("I'm done") and Stuck ("I need a guide").
- **Confidence %: kept, on Done only.** Four taps after Done (25/50/75/100, or skip), saved in the Send marker. It was picked over typing it in chat (easy to forget, never stored with the working).
- **Keyboard and mouse: the owner's addition.** Keys 1–4 send Done at 100/75/50/25%, 5 sends Stuck, and the mouse wheel scrolls pages. Number keys act only while the scratch panel shows and no text box has focus, so typing never sends.
- **Concept & prerequisite graph view: waits, no tickets.** The graph file doesn't exist yet (`~/ee/usm/study/concept-graph-plan.md`, EEE105 first, format still open), and the ticks and mistakes it overlays live on the Beelink. The owner chose to write it down and build it only once the map exists and has been used in a revise session.
- **Chapters inside one Notebook: the owner's addition.** He wanted "chapter 1, page 1, 2, 3", a ‹ › button to the next chapter's pages, and an export that runs c1 p1, c1 p2, c2 p1 … He asked how Squid does it; a web search found Squid described only as vertical scrolling per note (Gemini had no quota that day). Offered "one file per chapter in a folder" (no new format)
  or "chapters inside one Notebook", he chose inside one Notebook. A Chapter is a named run of the existing page list, so Export, the Red ink list and `ink_view.py` don't change. Notebooks only, his pick; lecture PDFs stay one list.
- **+ Notebook button: the owner's addition.** New Notebook already existed (ticket 37) but only by long-pressing a folder; he chose a visible button too.
