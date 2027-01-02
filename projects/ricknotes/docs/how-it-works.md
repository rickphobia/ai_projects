# How RickNotes works

## How it works

Two Gradle modules:

- **`core`**: plain Kotlin on the JVM with no Android code. It holds all the rules: settings (`settings/`), Study folder tree, file edits, Notebooks and Recent Documents (`studyfolder/`), Stroke, Picture and paper models (`ink/`), Ink file codec and point packing (`inkfile/`), Panes/Tabs Layout (`layout/`), safe writes, Versions, disk-change guard and sessions (`session/`, reused by `revisionlog/`), Revision logs (`revisionlog/`), Red marks (`redink/`), Log PDF layout (`logpdf/`), Send to Presets (`presets/`), Export planning (`export/`), and touch/palm interpretation (`touch/`).

  Two build checks run as part of `check` and `lintAll`: `:core:checkNoAndroidDependencies` fails if an Android library or an `android`/`androidx` import enters `core`, so its tests always run on a plain JVM. `:core:checkAndroidApis` checks `core`'s compiled classes against the SDK's `platforms/android-<compileSdk>/data/api-versions.xml` and fails on any Java API missing at `minSdk` (for example `Files.readString`, which needs Android 36.1 while the tablet runs 36.0).
- **`app`**: the Android app. `MainActivity` only wires things together: it checks "All files access" on every resume (decision [0002](decisions/0002-all-files-access.md)) and hands the SharedPreferences adapter to `RickNotesApp`, which picks the screen: the permission explanation, the folder picker, the home screen, Settings, or the open Documents' Tabs. The system folder picker returns a tree document ID (`primary:Study`), which `files/TreeDocumentPaths` turns into a normal path.

A Document is drawn by `viewer/PdfPages`, the `PdfRenderer` adapter. `PdfRenderer` isn't safe to share between threads, so each open Document gets its own render thread and every renderer call runs there. The PDF is opened with `MODE_READ_ONLY` and nothing writes to it. Drawn pages are kept in an `LruCache` limited to a quarter of the app's heap limit; a page that scrolls away before its turn on the render thread is never drawn. `viewer/PageList` lays the pages out in a `LazyColumn`, each box sized to its page's shape before the page arrives, so the list never jumps.

Zoom (`viewer/ZoomView`, 1x is the page filling the screen's width, from 0.5x to 5x) makes the list wider than the screen and slides it sideways, or below 1x narrower than the screen and centred; one finger scrolls up and down (and sideways when zoomed), two fingers pinch about the point between them and pan.
Whole pages are only ever drawn at the screen's width, because a whole page at 5x would be hundreds of MB; while zooming they are stretched, and below 1x shrunk. The toolbar's zoom lock (one per Tab, not saved) makes a pinch only scroll and pan.

Once the view has been still for 250 ms, each zoomed page on screen gets a second, sharp image of just the part that shows, plus an eighth of the screen to spare (`viewer/PageDetail` decides, `PdfPages.renderPart` draws it with a transform). It is drawn over the stretched page, kept while scrolls stay inside it, and redrawn when they leave it or the zoom changes.

The page filling most of the screen (the earlier one on a tie) is the current page, except that a page jumped or reopened to stays current until the pages move (`ChapterPosition.wentTo`), since near the end it can't reach the top of the screen.
It is shown by `viewer/PageJump`'s indicator, and saved with the zoom half a second after either changes and again when the Document closes.

A page jump counts as the indicator does: in a Notebook with Chapters, within the Chapter shown. A saved page past the end opens a Notebook at its first page and any other PDF at its last.

A Question in the scratch pad zooms the same way, with the same limits and padlock. `viewer/QuestionPlace` keeps the page point at the panel's top left and the zoom, never pixels, so another panel width keeps the place. It is saved with how the panel was left (`viewer/ScratchView`).
`viewer/QuestionScroll` turns that into one `PagePlacement`, which drawing, the pen, the Eraser and the Lasso all use (on a page that answers an asked question there are [two](#the-question-stays-at-the-top)). A stroke keeps the one it began with. A Send's picture is drawn from the saved Question alone, so the zoom can't change it.
`viewer/QuestionFingers` has the finger rules: only a page no wider than the panel turns with a swipe, and a pinch that ends within 5% of the panel's width settles on it.
A two- or three-finger tap goes to `viewer/QuestionTaps`, which undoes or redoes that Question as the toolbar does; Finger erase stays off there.

The Chapter bar (`viewer/ChapterBar`) is one 48 dp row above a Notebook's pages, there from the first frame, so the page never moves for it. `ShownChapter.hasBar` says when: never on a lecture PDF, and on a read-only Notebook only with two or more Chapters.
Where the row is narrower than 320 dp, **+ Chapter** is only **+**. A palm on it is kept off as on the row under the writing side (`palmsOff` in `viewer/PenNearby`).
A sideways swipe asks for the same turn as **‹ ›** (`viewer/SwipeToTurn`, around the pages' own `PageNavigation`). It is decided when the finger lifts: at least 12 mm, more sideways than down, no second finger, no pen near since it landed, and the pages no wider than the screen.

The Page sidebar (`viewer/PageSidebar`) sits beside the pages of the Chapter shown and takes some of their width, so it never covers ink. Whether it is open is kept with the zoom lock in `panes/OpenTabSwitches`, above the Panes, so a restarted screen keeps it. A tap goes through the page counter's jump (`ChapterNavigation.jumpTo`).

Its thumbnails (`viewer/Thumbnails`) are drawn only for rows in view, on the Document's one render thread, where `viewer/RenderQueue` lets every waiting page go first. They have their own 16 MB cache, so they never push a page out of the pages' cache. Ink and Pictures are drawn over a thumbnail in the background, half a second after the pen pauses.

The Outline is read with PdfBox (`viewer/PdfOutline`) when the sidebar first opens, not when the PDF does. One that can't be read is logged and gives no Outline tab.

Every touch on the pages goes to the ink layer over them (`ink/InkLayer`), an Android View because low-latency ink needs the raw `MotionEvent`s. It turns each one, and the pen's hover events, into plain events (`ink/RawPointer`, with the contact's width from `getTouchMajor`) for `core`'s `TouchInterpreter`, which says what it means: the pen draws (only a stylus counts as a pen), one finger scrolls (or erases, with Finger erase on, and a second finger landing calls that erase off), two fingers pinch, and two- and three-finger taps undo and redo when switched on.

`core`'s `HandRejection` keeps a resting hand out: a finger that lands while the pen hovers or touches, or within `penLockoutMs` after, is ignored until it lifts, and so is one whose contact is ever wider than `maxFingertipMm`. A finger already down when the pen comes near does nothing until the pen has gone, and an erase it was making is called off. A palm the screen itself detects arrives as a pointer Android cancels, which is dropped too, while the pen writes on. When Android cancels the whole gesture, every touch ends and nothing is saved for it, whatever pointer the event names: Compose's own cancel names only a pointer 0 of unknown tool type.

While the Eraser hovers, `ink/EraserRing` shows how far it reaches. It is a small view of its own over the ink view, moved and
hidden without a new drawing or layout of the page. It finds the page the way a stroke does when it starts, and it is no
part of the ink, so no save, Send, export or copy has it. `LocalEraserRing` carries its setting to both kinds of page.

A palm may also land before the pen and lift while it writes. Compose would take the pen for a new device then and drop the rest of the stroke, so `MainActivity` passes every touch through `ink/SteadyTouch`, which shows Compose the tool the gesture began with; the ink views read the real event back (decision [0012](decisions/0012-compose-sees-one-tool-per-gesture.md)).

While that palm rests on a page, Compose also sends the page a pen's tap on the toolbar, the Lasso menu or the other
Pane; `ink/PenLandings` tells the page to ignore a pen that came down elsewhere. The other way round, a palm that landed
first on something else (the other Pane, the toolbar, the tree) makes Compose send the page nothing, so `PenLandings`
hands it the events of a pen that lands on it.

Compose leaves an Android View out until every touch has lifted once it sees an event of the view's own taken
(`consume`d), even a hover or a wheel turn: the pen's next stroke would be lost. So `keepOff` in `viewer/PenNearby`
takes touches only, and `mouseWheel(taken = false)` scrolls a page without taking the turn. One hover that jumps from
page to page reaches both, and Compose itself then leaves one out; `PenLandings` sees that the pen's landing never
reached the view and hands it over. A finger is not handed over: its first swipe after such a jump may do nothing.

A Question tapped, swiped to or started takes a few hundred ms to be laid out, and until then the pen would write on the
page being left, or on nothing. So `MainActivity` passes every touch through `ink/PenHold` first, and `ink/HeldTouches`
keeps the pen's strokes for the new page. It holds from the first pen that comes down where that page will be, and every
touch after it too, so an Undo or a Next tapped then finds the stroke written. Once the page is laid out they are played in
order, each gesture once the screen has followed the one before (Undo is grey until then), with the times they were made at.
If no page comes, because the panel or its Tab closed or the app was left, they are dropped and the log says so. Each Pane
waits for its own page and drops only its own strokes, with the taps that follow them; the rest is played in order. While a
stroke is held in either Pane, no question opens and no side turns by itself (`viewer/PenNearby.keepsWhatShows`).
Switching Tabs or sides and turning the tablet aren't covered.

A Compose menu is a window of its own that takes every touch on the screen until it has faded out, and `PenHold` never
sees those. So a menu over a page is a `toolbar/MenuOverPage`, which goes away at once. The second tap of a double tap
then reaches the page: for 0.3 s after such a menu closes, `ink/SecondTap` holds a touch until it moves, and drops it if
it lifts first.

The limits are in `core`'s `TouchThresholds` (0.5 s lockout, 15 mm fingertip, a tap at most 300 ms with no finger moving over 3 mm, and two fingers zoom only once their distance apart has changed by 8 mm since they landed, so a two-finger swipe only scrolls); millimetres are turned into pixels with the screen's real density.

`ink/DocumentTouch` carries that out: fingers move the list through `viewer/PageNavigation` (`ink/FingerTouch`), both the pen eraser and Finger erase go through `ink/StrokeEraser`, and a pen stroke goes to Jetpack Ink's `InProgressStrokesView`, which draws it straight to the screen's front buffer for the lowest lag. The stroke belongs to the page the pen went down on (`core`'s `pageAt`; none in the gap between pages), and its points are converted to that page's PDF points as it is drawn.

**Scribble to erase** (ticket 121): when the pen lifts, `core`'s `session/Scribble.kt` decides whether that stroke scribbled ink out. If so the ink goes as one undo step and the stroke is never kept, so one Undo brings the ink back.
A Document asks through `ink/ScribblesErase`, a Question through `viewer/QuestionStroke`; `LocalScribbleErase` carries the setting. The Redo pad has no Undo, so it doesn't ask. All of these must hold. The price of the last one: a long line alone can't be scribbled out, so it needs the Eraser or longer swings. The outline is what lies within an eighth of the hull's narrower side from its edge.
These are guesses, so some sketches still lose ink until Undo: a quick wave on an L-shaped, dashed or ticked axis, or shading that goes about 1 mm or more past a small shape.

| Rule | Keeps as ink |
|---|---|
| Drawn with a pen | highlighting back and forth |
| 6 swings or more, each at least 3 mm on the screen | an "m" or a "w", filling in something small |
| At most 200 ms a swing on average | shading and hatching drawn with care |
| The swings go along one line (0.55 or more, where 1 is exactly and narrow loops are about 0.6) | circles, wide loops |
| The scribble's hull covers at least half of a stroke's length; only such strokes go | a long underline |
| At least half of the swings meet ink the hull covers that is more than its outline, an almost straight line of 2 swings or more, or close back and forth itself (0.8 or more) | a big zigzag with a little ink under it, a shape shaded up to its edge, a filled arrowhead, a wave, resistor or coil on its axis or wire, shading gone over again |

**Fast moves:** Android may put several of a pen's points in one event. The interpreter sees only the newest, so whatever follows a path (the Eraser, the Lasso) reads all of them from the event with `pathOf` (`ink/RawPointer`).
For a stroke or an erase the app also asks for each point as it comes (`askUnbuffered`): a move sent once a frame ends in Android's guess at where the pen goes next.
It asks on every move, because Android ignores the request when the pen lands after a palm.

The moment the pen lifts, the stroke is a `core` Stroke in `ink/DocumentInk` (`ink/PenStrokes`), so it is saved even
if its page goes away at once. Ink hands its own copy back only some frames later, and never to a page that has gone,
so the points come from the pen's events, read exactly as Ink reads them (`ink/PenInputs`; the device test
`PenInputsTest` compares the two). The Redo pad works the same way.

Until Ink hands the stroke back, only Ink's wet layer draws it: drawn twice, the see-through highlighter would show
darker. Then each page draws its own strokes scaled to its width (`PageInk`), so they stay put while scrolling and
zooming. The wet copy stays until the page has drawn the stroke once (`ink/WetInkHandoff`, at most 250 ms): removing
it at handover, as Ink suggests, left a frame with the stroke nowhere, which flickered on pen up.

A page that goes away (another Question, Tab or app) closes Ink's buffers. Jetpack Ink 1.0.0 does that while it may still be
drawing, which crashed the app, so `ink/SafeInkClose` holds Ink's thread until they are closed. It also takes the ink view
out of the closed page, because Ink can keep that view for good and the page with it, and ends the page's Ink thread once
the page is garbage collected. `ink/InkBuffers` closes the buffer Ink forgets when a page closes half open (decision
[0014](decisions/0014-hold-inks-thread-while-it-closes.md)).

A fast pen's points come several to one event. `DocumentTouch` gives a Lasso loop every one of them, up to where the pen
lifts, so its corners aren't cut; dragging a selection only follows the newest.

The Lasso (`ink/LassoTool`, `ink/LassoTouch`, `ink/LassoMenu`) changes the strokes it holds with one `core`
`session/StrokeEdit` for resize or recolour, keeping the strokes' IDs. A recolour leaves the alpha as it was, so the
highlighter stays see-through.

Every move (drag or **Move**, same page or another page) goes through `core`'s `session/InkLanding` and
`InkSide.move` (`Change.Relocated`), taking the strokes and any Pictures the loop went round (`selection.pictures`)
together as one undo step and one save. It replaces them in place by ID, keeping IDs, times, drawing order and
`hiddenStrokes`. While the pen drags a selection across pages, it previews on the nearest page under the pen
(`core`'s `nearestPage`), wholly on that page, shrinking only if it is too big for it; back on its own page it clamps
as before (`keepOnPage`), using the box round both ink and Pictures. `PageInk` and `PagePictures` hide moved items
on their old page and draw the carried copies on the new one, recomposing only when the shown page changes.

Holding a dragged selection in the top or bottom 48 dp of the view scrolls the pages with `View.postOnAnimation`
(up to about 1000 dp/s, via `TouchNavigation.nudge` so it never feeds fling velocity or sideways swipes), only after
the pen has been outside the band or moved 8 dp towards that edge. It stops at lift, cancel, a cleared selection or a
detached view; loops and resizes stay pinned to their page and never scroll.

**Move** (first in the Lasso menu, hidden on a read-only Document or an empty loop) keeps the selection while fingers
scroll, zoom, jump and turn or add Chapters, showing only the chip and a hint (at the top centre when the selection is
out of sight). The next pen down on any page puts the selection's middle there until lift, then turns Move off. A
cancelled pen gesture puts everything back and turns Move on again if it was.

A one-finger tap outside the selection lets go with `lasso.clear()`, never an undo step, on both a page
(`DocumentTouch.tap`) and a Question (`QuestionView`). `TouchInterpreter.tapAt` reports a clean one-finger tap (also
with Finger erase on), never a scroll, pinch, hold, palm, pen lockout, multi-finger tap, cancel, or a tap while a
rejected touch is down. With Move on in a Question, a tap outside lets go too. A tap inside a selection holds it, even
when the loop holds no strokes.

The selection's corner and grab margin (`ink/LassoCorner`) are measured in dp on the screen, so they stay the same size
at any zoom and in a split. The grab margin is 12 dp. The resize corner's touch area reaches 24 dp outward and up to
24 dp (at most 30% of the on-page box) inward; the drawn 12 dp square reaches 6 dp (at most 30% of the box) inward and
shifts outward on a tiny box, so the touch area always contains it and the box's middle still moves. Pictures follow
the same rule.

A resize scales points and width from the box's top-left corner. `session/StrokeResize` keeps it on the page, its longer
side at least 10 pt and every width between 0.3 and 48 pt. On a Question, `viewer/QuestionLasso` resizes with
`StrokeResize` as one undo step and keeps the strokes selected; Move wins over the corner when Move is on, and
`viewer/QuestionDrawing` shares `PageInk`'s `Matrix.showDragged` to draw resized strokes while dragging.
A loop never selects only Pictures, and resizing, recolouring and deleting what it selects are for the strokes only.
Every move takes the Pictures the loop went round along with the strokes, keeping the combined box on the page. A
tapped Picture has its own corner (`core`'s `resizedPicture`) and no colours.

Ink is saved by `core`'s Document session (`session/DocumentSession`), which `ink/DocumentInk` gets from `ink/InkSessions` (one session per PDF) (decision [0003](decisions/0003-ink-beside-the-pdf.md)). `Week 1.pdf` gets `Week 1.pdf.ink.json`: readable JSON (`inkfile/InkFileCodec`) with a format version, the PDF's page count, the page list (`pdf-1`, `pdf-2`, ...) and the strokes, whose points are packed as difference-encoded whole numbers in text (`inkfile/PointPacking`, positions to 1/100 PDF point). A Notebook's `chapters` list is optional: without it there is one, "Chapter 1", and it is written once another is added or that one is renamed. A bad one (an unknown page, out of order, not starting at the first page) never makes the file damaged: the Notebook opens as one Chapter with a warning, its ink stays editable, and the next save leaves the bad list out. The Version taken on opening still has it.

A save runs 2 seconds after the last stroke, or 10 seconds after the oldest unsaved one if you write without a pause (`session/SaveSchedule`, also used by the Revision log and the scratch pad), and at once when the app goes to the background or the Document closes, on the app's one save thread (`ink/SaveThread`). It writes the hidden `.Week 1.pdf.ink.json.tmp`, flushes it to disk, and renames it over the Ink file in one step, so a crash mid-save leaves the old file whole; a temporary file left behind is ignored on open and written over by the next save.

A Picture still being copied when its Document's last Tab closes keeps the session open until it is placed (`InkSessions.keepOpen`, ticket 80). Otherwise the ended session would save later, over what the Document opened again had written.
If its page was removed meanwhile, nothing is placed and a message says so: a Picture on a missing page would make the whole Ink file unreadable.

A failed save keeps the strokes in memory, shows "Not saved" and retries every 5 seconds, however much is written meanwhile. Closing a Document saves it; if that save fails, its session stays in `InkSessions` and keeps retrying, and reopening the Document gets that same session back, so no newer ink is replaced by an older file. On open, strokes are rebuilt into Jetpack Ink meshes with the same brush. An Ink file that can't be read (bad JSON, bad points, or a newer format version) opens the Document read-only with a message, and the pen draws nothing until it is fixed.

**Versions** (`session/VersionStore`): opening a Document whose Ink file can be read copies that file into the hidden `.versions` folder beside it, before any new stroke, as `.versions/Week 1.pdf.ink.json.<time in ms>.version`. While you write, the save that comes at least 15 minutes after the last Version first takes another one of the Ink file as it was before that save. Only the newest 10 per Document are kept. A Question in the scratch pad follows the same 15 minutes, inside its pad (`scratch/ScratchStore`), but a Question file the app didn't write itself always gets a Version before a save replaces it.

Versions are written the same safe way as the Ink file (via a hidden `.tmp` file in `.versions`). A Version that can't be written doesn't stop the Document opening or saving; it is tried again at the next save. A damaged Ink file gets no Version, so it can't push a good one out. Opening takes no Version when the Ink file is byte for byte the same as the newest one, so the 10 kept are 10 different moments (the same applies to a Revision log). To restore one, see [Getting old ink back](debugging.md#getting-old-ink-back).

**Sync app:** the Study folder is a folder on the tablet's own storage that mirrors the Course folders the owner studies from Drive, pairing only each course's own class folder (what the course-files job writes; the seniors' material stays on Drive unless a folder of it gets its own pair), with each in a short folder of the owner's choosing on the tablet. A folder two levels down (`y1s1/circuit`) is a Course folder without any setup, and the home screen opens on the semester of the last Document opened (decision [0011](decisions/0011-course-folders-two-levels-in.md)). Any other folder is marked as a Course folder by long-pressing it in the tree, once; an optional seniors' folder such as `y1s1/circuit pyq` is a course of its own unless it's unmarked the same way.

Revision log Entries keep tablet paths, so a course folder isn't renamed once Entries exist (decision [0009](decisions/0009-study-folder-mirrors-usm.md), spec [`docs/specs/one-study-folder.md`](specs/one-study-folder.md)). FolderSync syncs it with one two-way folder pair per Course folder, so the tablet holds only the courses that are paired, plus one small pair for the Presets file (`_ricknotes/` on both sides).

Every pair uses a Google Drive account signed in as the study account, the account the course-files job uploads as, with the course folders under "Shared with me" (decision [0010](decisions/0010-sync-deletions-on.md)). Google lets only a file's owner delete it, so with any other account a delete on the tablet of a file the course-files job put there fails.

The owner's own pairs (which account, which Drive and tablet folders, which courses) and the one-off cut-over steps are personal setup notes, so they live in `docs/sync-setup.local.md` on the owner's machine, not in this public repo (git ignores `*.local.md`; see "Personal setup notes" in the root README).

To add a course, copy an existing pair (FolderSync's Copy) and change its two folders. To leave part of a course off the tablet (say `Labs/`), add an exclude filter for that folder to its pair. RickNotes' Study folder ("Change folder" in Settings) is the tablet's mirror folder itself, not a course; it stays on internal storage, since RickNotes refuses an SD card.

Set up every pair the same way:

1. **Sync type:** two-way, between the folder on the tablet and its course folder on Drive.
2. **Schedule:** every 15 minutes.
3. **Instant sync:** on. It syncs when a file in the pair changes, and RickNotes saves the moment it goes to the background, so leaving the app sends the ink up. FolderSync only allows instant sync on a scheduled folder pair, which the schedule above covers.
4. **Sync deletions:** on. A delete, rename or move on either side follows through to the other, with no duplicate. The cost, seen in the behaviour table: a Course folder that is **empty** on the tablet deletes from Drive everything the study account owns in it. A missing folder only stops the sync. Files the study account doesn't own, such as the seniors' material, can't be deleted from the tablet. Everything a sync deletes goes to the study account's Drive Trash for 30 days (see "Drive lost files" below).
5. **Conflicts** (sync option "If both local and remote file have been modified", default "Skip file"): **Rename oldest**, so both are kept and RickNotes asks which to keep. Never "Use local file", "Use remote file" or an overwrite option: they silently replace one side's ink. Leave "Overwrite old files" on Always: that is how a newer file replaces the older one on the other side.
6. **Filters** (four excludes): File extension `.tmp`, the app's half-written saves. File extension `.del`: the tablet's file manager doesn't delete a file but renames it to `.fmtrashed-<name>.del` in the same folder (its recycle bin), which would otherwise upload. Folder name equals `.versions`: Versions are per tablet. Folder name equals `needs review`: answer packs that still need checking, and preview packs, wait in `answer packs/needs review/` on Drive and must never reach the tablet. The `.ink.json` files and `.assets` folders must sync.
7. **File encryption:** off, so the course-files job, the laptop and the ink backup can read the files.
8. FolderSync needs Android's "All files access" to write the tablet folders; without it every sync fails with `SyncFailedException`.

**Rules for the Study folder:**

- **Never empty or delete a Course folder on the tablet while its pair exists.** Remove the pair in FolderSync first. An empty folder deletes the course's course-files job files and ink on Drive.
- **A seniors' file deleted on the tablet comes back failing.** The study account can't delete it on Drive, so the pair shows Failed ("File deletion error") on every sync until it is restored from the file manager's recycle bin. Other files still sync. To keep part of a course off the tablet, use an exclude filter on its pair instead.
- **Notebooks and dropped PDFs go inside a Course folder.** Only Course folders and `_ricknotes` are paired, so a Notebook, a dropped or shared PDF, or a new folder anywhere else (the top of the tree, a year folder) stays on the tablet only, with no copy on Drive.

**FolderSync behaviour** (the spec's step 2): what a two-way pair with the settings above really does, checked by the owner on the tablet on 23–24 Nov 2026 with a throwaway pair, with the settings above. The first rounds ran with Sync deletions off and FolderSync signed in as the owner's own account; the duplicates and the refused deletes they gave are why both changed.

| Check | With deletions off, as the owner's own account | With deletions on, as the study account (the settings above) |
|---|---|---|
| Delete on the tablet | Stays on Drive, then comes back to the tablet | Deleted on Drive (into the study account's Trash). A file the study account doesn't own is refused: "File deletion error", run marked Failed, other files still sync |
| Delete on Drive | Copied back from the tablet | Deleted on the tablet |
| Rename on either side | Both names on both sides (a duplicate) | The new name only, on both sides |
| Move to… in RickNotes | The PDF and its Ink file in both folders (a duplicate) | In the new folder only |
| Keep mine on a Conflict copy | The copy comes back from Drive and RickNotes asks again on every sync | Stays resolved: the copy is deleted on Drive too |
| PDF in `needs review` on Drive | Never reaches the tablet | Never reaches the tablet |
| Tablet folder renamed away (missing) | — | "Folder not found", nothing deleted on Drive |
| Tablet folder present but empty | — | Everything the study account owns in the pair is deleted on Drive; `rclone backend untrash` put all of it back |

**Drive lost files** (a sync deleted what it shouldn't, say after a Course folder was emptied on the tablet): first remove that course's pair in FolderSync so nothing syncs back. Then on the home server, `rclone backend untrash "<drive remote>:<course folder>"` puts back everything in the study account's Trash under that folder; it works for 30 days after the delete.

Ink is also in the nightly ink backup on the home server, and the course-files job keeps its own copy of its files there. Check the folder on Drive, then make the pair again. The remote's name and the backup's folder are in `docs/sync-setup.local.md`.

**Conflict copies** (ticket 39): when the tablet and Drive both changed an Ink file before a sync, FolderSync keeps both, and the renamed one is the Conflict copy. FolderSync names it after the Ink file with the time and `.foldersync.old` added, like `Week 1.pdf.ink.json.2026-11-23_23.34.39.foldersync.old` (seen on the tablet 23 Nov 2026).

`core`'s `session/ConflictCopyNames` counts a file beside the Ink file only when its whole name is a copy of that Ink file's in one of three forms: FolderSync's (`<Ink file>.<UTC time>.foldersync.old`), the app's own (`<Ink file>.<UTC time>.ricknotes.old`, see below) or `<Ink file less .json> (<n>).json`. Another Document's files never count, even when its name starts with this one's: the copies of `Week 1.pdf.ink-notes.pdf`'s Ink file are not `Week 1.pdf`'s.

Opening such a Document shows a warning naming the copy, with **Keep mine** and **Keep the other**, and the pen draws nothing until one is picked (the Document session is read-only until then, in every Tab that shows it). Keep mine moves the Conflict copy into `.versions` as a Version (a rename, so it's never copied and deleted).

Keep the other reads the copy first (a damaged one is refused with a message and nothing moves), takes a Version of the current Ink file, then renames the copy over it in one step, as the safe write does, and shows its ink. Either way no file is deleted, and with two copies each is asked about in turn. Nothing is ever merged.

A choice is finished and drawn in every Tab even though the warning leaves the screen halfway, and only
one is made at a time (`ink/ConflictChoice.kt`).

A Version taken in the same millisecond as another goes one millisecond later rather than writing over it. Renaming or moving the Document in the app carries its Conflict copies too. The log says which copy was found and which side was kept, by file name only. An unreadable Ink file isn't offered its copies, since it is never written; copy one over it by hand.

**Files changed on disk while open:** a save never writes over an Ink file or `revision_log.json` that changed on disk since the app read it or last saved it, say because FolderSync brought down a newer one while the Document or log was open. `core`'s `session/SeenFile` notes the file's size, modified time and a SHA-256 of its bytes when it is read and after each of the app's own saves.

Before writing, `session/DiskGuard` compares: the same size and time count as unchanged; otherwise the file is read, and only different bytes count as a change, so a sync app that just touches the time makes no copy.

A changed file is first copied whole beside itself as a Conflict copy named like FolderSync's, `<name>.<UTC time>.ricknotes.old` (`-2`, `-3` … when taken). When that, with its hidden temporary file, would pass the 255-byte name limit, `<name>` is cut at a character boundary and ends with `~` and 8 hex digits of the whole name's SHA-256, so the copy fits and belongs to that file only.

The save then writes the open session's contents under the real name, so the session's changes keep the name and the other side becomes the copy, as with FolderSync's "Rename oldest". An Ink file's copy is offered with Keep mine and Keep the other the next time the Document opens; the open session stays writable, so the pen never stops mid-page. A Revision log's copy shows in the Revision log screen's warning.

A file deleted on disk is written again, with nothing to keep; a file that appeared after an open that found none is kept as a copy like a changed one. A change that leaves the size and modified time exactly as the app's last save (possible where the time ticks in 1–2 s steps) isn't caught.

Revision log sessions are held only while something uses them: the Revision log screen, Review, the "Added · Edit" note, or a moment for the home screen's due count and the Red ink badge. The last one to close saves the log and lets the session go (or keeps it, retrying, until the save works, then lets it go at the next use of the sessions), so the next open reads the log from disk again.

**Pictures** (ticket 24): dragging an image onto an open page, from the screenshot preview or from another app in split screen, places it as a Picture where it is let go. `viewer/PictureDrop` takes the drop, asks Android for read permission on the dropped content, and `imports/ReceivedImage` reads it into the app's cache, checking by decoding its header (not by the type the other app claims) that it is a PNG, JPEG or WebP of at most 50 MB; anything else shows a message and is logged with its type and size only.

`core`'s `fitPicture` sizes it to at most half the page's width and height (never past one pixel per point), centred where it was let go and kept on the page; a drop in the gap between pages goes on the nearer page. The Document session copies the image into `<pdf name>.assets/` (for example `Week 1.pdf.assets/<id>.png`) through the safe write before the Ink file refers to it, then adds the Picture as one undo step in the same history as strokes.

The Ink file (format version 2) lists each Picture's page, image name, position and size in PDF points; a version 1 Ink file opens with no Pictures. Undo leaves the image in `.assets`, so redo and Versions still find it. Pictures are drawn over the page and under the ink (`viewer/PagePictures`), so the pen writes over them. The original file is only read. The `.assets` folders must sync with the `.ink.json` files.

**Copy and paste pictures** (ticket 74): `viewer/LassoCopy` draws the Lasso's area with its Pictures and ink (`snip/SnipRenderer`'s `renderArea`, sized like a Snip).
An Entry's Snips use the same drawing (ticket 94): the front has the Pictures, the back the ink over them too. `viewer/OverPage` reads both from the page.
Entries saved before ticket 94 keep the Snips they have, without Pictures.
Copy as picture writes it to the app's cache as `copied/<uuid>.png`, and `viewer/PictureClip` puts a link to it on the clipboard. Only the newest copy is kept.

`viewer/PagePaste` reads the clipboard only when Paste is tapped, since Android tells the student each time. It offers Paste from the clip's description, which shows no notice.
A paste goes the way of a drop (`viewer/PicturePlacer`: the same checks, size and messages, but a copied area is never bigger than it was on its page), then is selected with the Lasso. Every placed Picture is saved at once, not after the save delay.

Copy to new page places the area at the size it was, or smaller to fit (`core`'s `topOfPage`). The page and its Picture are one `PageInserted` step, so one Undo takes both. The view scrolls to the page and pans to its middle, where the Picture is, or at 3x it would be off the screen.

A held finger sends no event, so `ink/InkLayer` asks `core`'s `touch/HeldFinger` half a second after one lands. It says no for a palm, a finger that moved, two fingers, and while the pen is near.
The menu it opens lets touches beside it through to the page, so the pen never loses a stroke to it. With Finger erase on, a held finger that is offered Paste stops erasing and what it erased comes back; with nothing to paste it erases on.

**Copy, cut and paste ink** (ticket 89): a side is a Document's pages or one Question (`core`'s `session/InkSide`). `session/InkClip` holds the strokes taken with the Lasso and where a Cut came from, and `ink/CopiedInk` keeps the last one for the whole app. It is in memory only, as Android's clipboard can't hold ink.
Paste puts down what was copied last, ink or picture. Its `PasteSpot` places the ink round the finger and keeps it on the page, smaller only if it is too big for it. The strokes get new IDs and keep their time, so pasted ink isn't new to **Ask**. Red ones go in `hiddenStrokes`.

A Picture goes along when at least three quarters of it is inside the loop (`core`'s `picturesInLoop`). `session/InkPiece` is the strokes and Pictures of one Copy, placed, scaled, cut and undone together.
Ink pasted with a Picture is left unselected, though a loop round both moves them together.
A Question holds no Pictures: it gets the ink, a cut Picture stays on its page, and a message says so.
In another Document the image is first copied into its `.assets`, off the main thread (`InkClip.bringImages`), so its Ink file never names an image that isn't there. If that fails nothing is pasted. In the same Document both Pictures use the one image, as images are never changed or removed.

A Cut changes no file. Its strokes and Pictures are drawn faint until the paste. The paste takes them away in memory at once, but their file keeps them (`HeldBack`, and for Questions `scratch/HandOvers`) until the other side's file is saved. A stop in between leaves the ink on both sides, never on neither. Undo and Redo of it hand the ink over in the same order.

That paste is one step in both sides' histories, so either side's Undo takes it back whole.
If later cuts moved that ink again, Undo checks every side and page first, then undoes the newest cut (with any other
ink in it) before the first.
Later steps forget the ink that left (`Change.without`), keeping a removed page itself, so undoing an erase or a
removed page never restores it twice.
Redo puts one step back at a time. It stays grey until the ink it cuts is back on that side and any later undone step
using that ink has been redone first.
For a pasted Cut, the Redo button follows changes on both sides and turns grey when either side closes.
Redo changes only what the step changed and keeps the ink as it is now for Undo. Undo straight after Redo
restores every side exactly as it was before Redo, including drawing order and hidden strokes.
If any side involved is closed or gone, Undo changes nothing and a message says so.
`CutOnDiskTest` and `CarriedCutOnDiskTest` look at the files after every save step.

**Inserted pages** (ticket 36): an Inserted page lives only in the Ink file's page list (format version 3), with an ID of its own (`inserted-<uuid>`) and its background, so inserting renumbers no stroke; the PDF is never changed. A version 1 or 2 Ink file opens unchanged, and an older app refuses a version 3 file rather than saving its Inserted pages back as PDF pages.

`core`'s `ink/Paper` holds the paper geometry (A4, lines 8 mm, grid and dots 5 mm, light grey, 20 mm top margin) shared with Notebooks and Exports; `viewer/PaperDrawing` draws it as shapes, so it is sharp at any zoom. Insert and remove are Document session steps in the same undo history as strokes; removing a page keeps its strokes and Pictures in the step, so undo brings them back. `viewer/DocumentPage` turns the Ink file's pages into the list the viewer shows. A Revision log Entry displays its original page number. "Open in Document" (`EntryOpener`) finds its page by ID and falls back to the original number if the page was removed or the Ink file can't be read.

**Dropping a PDF in** (ticket 26): a PDF dragged from another app in split screen onto a folder row in the home tree is copied into that folder; dropped onto an open page, it is copied into that Document's folder. Either way the copy then opens in a new Tab.

`imports/PdfDrop` hands it to `imports/PdfCopyIn`, which reads the content into the app's cache, checks it starts with `%PDF-`, and `core`'s `copyPdfInto` copies it in through the safe write (streamed, so a big textbook isn't held in memory) under the name the other app gives it. A taken name becomes `tuto3 (2).pdf`, `tuto3 (3).pdf` …, never overwriting. The original is only read. It logs the size and whether the name clashed, never the name or content.

**Share → RickNotes** (ticket 27): the activity takes `ACTION_SEND` for PNG, JPEG, WebP and PDF, and is `singleTask`, so a share while the app is open arrives in `onNewIntent` on the open screen instead of starting a second copy of the app on the same Document.

`imports/IncomingShare` reads the intent and `imports/ShareRoute` decides where it goes from the Recent Documents (skipping ones that were moved): a PDF to the folder picker (`imports/ShareFolderPicker`) at the last Document's folder, then `PdfCopyIn` as for a drop; an image to the last Document, where `viewer/PictureDrop` places it in the middle of the page view, once the pages are laid out, and selects it with the Lasso.

With Documents open, the image goes to the Tab in view in the Focused Pane (ticket 78). `core`'s `layout/PictureTab` follows the Layout until the image has been read, so a Tab closed or switched before then doesn't take it along, and then stays with that Tab, so it is placed once.
If the Tabs close before it is placed, or another image is shared first, a message says it wasn't added. Sharing the same picture again places it again.

"Different Document…" takes the Picture off again (one undo step; the image stays in `.assets`) and goes home to pick another Document. If Android restarts the screen while home asks for the Document, it asks again (`rememberScreen` in `ShareRoutes`). A share before a Study folder is picked, or of another type, shows a message.

**Add PDF** (ticket 68): the home screen's button opens Android's file picker, then `home/AddPdfDialog` asks for the folder, starting on the newest Recent Document's Course folder, and `PdfCopyIn` copies it in as for a drop.
`imports/AddPdf` holds the pick. It is kept in the settings until the copy ends, so an app killed under the file picker or the dialog asks again.
`imports/AddPdfModel` keeps the copy running if Android restarts the screen, so it is never made twice. A pick left when the app was closed is dropped, because Android's leave to read it ended.

**Turning the tablet** (ticket 96) doesn't restart the screen, and neither do the split screen with another app, dark mode, the text size or a keyboard: `configChanges` in the manifest lists them, and Compose lays out again.
A restart closes every Tab, and with the last Tab of a Document its session and undo history end.
So whatever lays out by the screen's shape must keep its content in place, as `panes/PaneRow` does for the Panes, and nothing may read the size only once.
A turn also runs the saves still waiting (`SaveThread.runWaitingNow`), so leaving the app right after it loses no more than before.
A new display size doesn't either (ticket 98). A new language still restarts it.

**The screen holds still while the pen is near** (ticket 118): strokes made while Android turns the screen are lost, so `ink/TurnHold` asks for `SCREEN_ORIENTATION_LOCKED` from the pen's first hover or touch until 2 s after it has left, or the app is paused.
`LOCKED` is the request Android 16 obeys on a tablet; it ignores one for landscape or portrait.
A turn that began before the pen came near can still lose strokes. Beside another app in Android's split screen, Android doesn't promise to obey it.

**Panes and Tabs** (tickets 29–33): the open Documents are `core`'s Layout (`layout/Layout`), plain data with operations so the rules are tested without Android. It holds up to two Panes (`MAX_PANES = 2`), each with an ordered list of Tabs and the selected one, plus the Focused Pane and divider share (at least a quarter of the screen per Pane). Each Tab is a Document's path relative to the Study folder with its page and zoom (and a `missing` flag if its PDF was moved or renamed outside the app).

Opening a Document adds a Tab after the others in the Focused Pane, or selects its Tab where it was if it is already open there. Closing the selected Tab selects the one that took its place (or the one before it when it was last); closing a Pane's last Tab closes the Pane, and closing the last Tab goes home.

`settings/LayoutSetting` saves the Layout as JSON in app settings (key `layout`, through `core`'s `LayoutLoader`) on every change, including each Tab's page and zoom half a second after they settle, and restores it on start. A saved Layout that can't be read starts empty, with a warning naming the problem (not the paths) in the log.

`panes/PaneScreen` draws one or two Panes (side by side when wider than tall, stacked otherwise) with a draggable `panes/PaneDivider` (double-tap makes them equal), `panes/TabBar`, and `panes/TabDragging` to drag a Tab to the other Pane. Each selected Tab draws pages; background Tabs keep their session and position without drawing. Opening the same Document in both Panes shares one session through `ink/InkSessions` (`core`'s `session/SharedSessions`), so ink and undo history stay live across both until its last Tab closes.

Only a finger drags the divider, and not while the pen writes or just after (`fingersOnly` in `viewer/PenNearby`, as on the bar beside the scratch pad), so a resting palm leaves it alone.

The tab bar and the toolbar of both Panes keep palms off by the same rule (`palmsOff`): while the pen writes or hovers in either Pane, and for half a second after, a touch there presses nothing until it lifts. The pen itself always works there.

A Tab dragged across closes in its old place before it opens in the new one, so `panes/MovedTabs` keeps its session until it leaves the new place. That holds even if it never opened there: a session nobody lets go would refuse Rename and Move.

A Pane has an index, which changes when the one before it closes, and a place (`Layout.placeOf`), which stays the same while it is open (ticket 80). `PaneScreen` keys each Pane by its place and `panes/PaneTabs` each Tab by its path, both outside any `if`, because Compose matches a key inside one only at the same index.
So the Tabs that stay keep their session, undo history, page and zoom when another Tab or Pane closes.
What belongs to a Tab (its position, switches and scratch panel) is kept by place too, and the saved Layout holds the first Pane's place.

When a Pane's size changes, the page in view stays the one in view (`ChapterPosition.showOn`). A Tab dragged onto the same Document's Tab brings its page and zoom to the viewer already open there (`ReadingPositions.movedTo`).

Going home keeps the saved Layout while closing the open Document sessions (after saving). Ctrl+W (close Tab) and Ctrl+\ (split) reach the screen through `panes/KeyShortcuts`, which `MainActivity` hands every key no view took (`onKeyShortcut` for Ctrl keys, `onKeyDown` for the rest), since Compose only passes keys to a focused element and the page list never takes focus. The number keys go the same way, to the Question showing in the Focused Pane: a text box keeps the digits typed in it, so they never arrive. The log records the number of Panes and Tabs when they change, never the paths.

**Tree drawer** (ticket 32): `panes/TreeDrawer` draws `home/StudyFolderTree` over the Panes, listed by the same `home/Listing` as the home screen and walked again each time it opens and after a + Notebook beside it; it leaves out the Revision log rows and PDF drops onto folders. A Document row long-pressed and dragged reports where the finger is in screen coordinates, and `panes/TabDragging` opens it in the Pane under the finger (`panes/DropSpot`, which ignores a drop on the drawer itself) and focuses that Pane.

**Send to** (ticket 38): `core`'s `presets/PresetsFile` reads `_ricknotes/presets.json` in the Study folder each time the Send to menu opens, so edits synced from the laptop show at once. When the file is missing it is written with the main spec's Default Presets through the safe write; after that it is never written again.

A file that can't be read, isn't valid JSON, has no Presets, or has a Preset with no name, no prompt or a repeated name gives the Default Presets, with the reason at the top of the menu and in the log; the file is left as it was. Each Preset is `{"name": ..., "prompt": ..., "inkOn": true|false}` inside `{"presets": [...]}` (`inkOn` may be left out and is then off).

`sendto/SendTarget` puts the prompt on the clipboard, then sends `ACTION_SEND` with the PDF as a `FileProvider` content URI (in both `EXTRA_STREAM` and `ClipData`, with read permission for that one URI) straight to the Gemini app (`com.google.android.apps.bard`) or the Claude app (`com.anthropic.claude`), or through the full share menu when that app isn't installed; the manifest's `<queries>` lets the app see them.

Both Panes (ticket 46): `core`'s `layout/otherPaneDocument` gives, for a Pane, the other Pane's selected Tab when there are two Panes, their selected Tabs are different Documents and the other isn't missing; the Document screen asks it with its own Pane as the menu opens. Both Panes sends `ACTION_SEND_MULTIPLE` with both URIs in `EXTRA_STREAM` and `ClipData`, read permission for those two only.

Every direct send adds `FLAG_ACTIVITY_LAUNCH_ADJACENT` with `FLAG_ACTIVITY_NEW_TASK`, which Android honours only on large screens from 12L; elsewhere the app opens full screen, which is not an error. The fallback share menu goes without them, as it is a sheet over RickNotes.

With ink (ticket 51), `core`'s `presets/PresetSend` asks the Export plan for each Document, with ink only when the Preset is ink on, and `sendto/InkExportRun` makes each Export in its own cache subfolder (`shared/export/0`, `1`), so two same-named PDFs don't clash, then sends the Exports in place of the PDFs; the other Pane's ink is read from its open session (`ink/InkSessions.session`). The log records the target, the Preset name, how many Documents went and whether ink went, never the prompt or the Documents' names.

Default Presets are only written to a new Presets file, so an existing `_ricknotes/presets.json` doesn't get "Overview with tutorial". To add it, paste this into the `presets` list on the laptop, with a comma after the Preset before it:

```json
{
  "name": "Overview with tutorial",
  "prompt": "One PDF is lecture slides and the other is the tutorial for the same topic; tell them apart by their content. Give me a chapter overview of the lecture: list the major concepts; under each, the smaller concepts; for each smaller concept, an explain-like-I'm-five explanation, the key formula, and the tutorial questions that use it, by their number in the tutorial. Then list any tutorial question that no concept covers. Use the notation on the slides. Do not solve the tutorial questions.",
  "inkOn": false
}
```

**Red ink** (ticket 40): `core`'s `redink/RedMarks` finds a Document's Red marks from its strokes, the time now and the stroke IDs to leave out. Only pen strokes in the red pen's colour count, never the highlighter. Per page, in the order they were drawn, a stroke joins the group before it when it starts at most 60 s after the group's last stroke ended (`TIME_LIMIT_MS`) and its box is at most a fifth of the page's shorter side from the group's box (`DISTANCE_LIMIT_SHARE`); otherwise it starts a new group.

A stroke the Lasso made red was not written as a mistake, so it goes in the Ink file's list of hidden strokes (`hiddenStrokes`, shared with Not a mistake) until the recolour is undone. Moving strokes across pages keeps their IDs, times and `hiddenStrokes`, so red ink written as a mistake is offered on its new page, while hidden, logged and Lasso-recoloured red ink stays out.

A group is offered once its last stroke ended more than 60 s ago (`SETTLE_MS`). `viewer/RedInk` reads the strokes on the main thread and groups them on a background one, half a second after the ink changes (in any Tab of the Document) and then once a minute, so ink written before this ticket counts too. `viewer/RedInkList` shows the badge and the list; each row's picture, with the page's Pictures and ink, is drawn when it shows (`viewer/RedMarkPicture`, about 480 px on its long edge) and never saved; `viewer/RedMarkJump` scrolls to a picked row and outlines it until the ink changes.

Red marks leaves out the stroke IDs hidden as Not a mistake (kept in the Ink file) and those logged in the Revision log: once there are Red marks, `viewer/RedInk` opens the Course folder's Revision log, asks it for this Document's logged red stroke IDs (`revisionlog/loggedRedStrokes`) and groups again without them; it also hides the badge if the log is read-only.

Add mistake (ticket 42) goes through the same `revisionlog/RevisionLogAdder` as the Lasso menu: it draws the whole page as both Snips off the main thread (capped like any Snip), outlines the Red mark on the back (`snip/SnipRenderer`), and adds an Entry that keeps the mark's red stroke IDs and its box; both are optional fields of `revision_log.json`, so its format version stays 1. The log records how many Red marks were found, never the strokes. The distance limit is a first guess; record here whether it merges or splits marks wrongly on real tutorial pages.

**Log PDF** (ticket 45): `core`'s `logpdf/LogPdfLayout` decides which Entries go on which A4 portrait page, in the order and filter the Revision log screen shows. Each Entry is a text block of `LABEL_LINES` lines (`TEXT_BLOCK_HEIGHT_PT`) over its back Snip, scaled to the printable width (inside `MARGIN_PT`) but no taller than half the printable height (`MAX_SNIP_HEIGHT_PT`); an Entry with a box (from a Red mark) is cropped to the box grown by the same margin it opens with on screen (`snip/SNIP_ZOOM_MARGIN_PT`).

An Entry that doesn't fit on what is left of a page starts the next one, so none is split, and an empty list throws `NothingToExport`. `logpdf/LogPdfFile` writes `<course> revision log.pdf` in the Course folder through the hidden temporary file and one rename, like the safe write, so a failed export leaves the last one whole.

In `app`, `revisionlog/ExportPdfButton` runs `logpdf/exportLogPdf` off the main thread with a spinner: it reads each back Snip's size, lays out the pages, draws them with Android's `PdfDocument` (`logpdf/LogPdfDrawing`, one Snip decoded at a time) and then opens the Share sheet through the `FileProvider` (`share/sharePdf`). The log records the Entry count, page count and size in bytes, or the failure, never Snips or "why" text.

**Export with ink** (tickets 49 and 126): `core`'s `export/ExportPlan` decides what goes from a `DocumentSnapshot` (the session's pages, strokes and Pictures read together under its lock as Export with ink is tapped, so later ink is left out) and whether ink is wanted: Bare (ink not wanted, or no strokes, Pictures or Inserted pages), With ink (every page in order, each the PDF's page by index or an A4 Inserted page, with its strokes in the order written; pages the PDF no longer has are left out), Ink unreadable, or Pick a side first.

In `app`, `sendto/ExportButton` is its own toolbar button, after undo and redo and before the zoom lock, grey until the
ink has loaded; one tap calls `sendto/InkExportRun.start` with no picker. **Save a copy…** stays in the Send to menu
(`sendto/SendToButton`), for the Document Send to was opened from. `sendto/InkExportRun` acts on the plan: Bare shares
the PDF itself, the refusals show a dialog, and With ink runs `export/exportWithInk` off the main thread behind a
progress dialog (pages done of all) with Cancel, then shares through `share/sharePdf`, as the Log PDF export does.

`export/ExportDrawing` opens the PDF with PdfBox-Android (decision [0008](decisions/0008-export-with-pdfbox-android.md)), appends one content stream to each PDF page that has strokes (its own content is copied unchanged and wrapped in `q`…`Q`), adds Inserted pages after the page before them, and saves the Export, without the PDF's encryption, as `cache/shared/export/<Document name>.pdf`; that folder is emptied before each Export.

Strokes are mapped from the app's top-left page points through the page's crop box and rotation, and each is the outline of the mesh Jetpack Ink builds with the on-screen brush, filled with the non-zero rule in its colour; a colour with alpha (the highlighter) gets a graphics state with that alpha.

Cancel stops between pages; a cancel or failure deletes the partial file and shares nothing. The log records each Export's page count, Inserted pages, stroke count, size in bytes and time, a cancel, a failure with its step (emptying the folder, reading the PDF, drawing, writing), and a refusal, never strokes or file names.

**How each app receives a shared PDF** (checked on the tablet 2026-10-30, after the Send to crash fix in PR #316): the Gemini and Claude apps both open a new chat with the PDF attached, and the prompt pasted from the clipboard goes in with it. A share made while a chat is open still starts a new chat. Both apps also accept two PDFs in one share (tried from a file manager), which Send both Panes (ticket 46) relies on. Typing `/` in the Gemini app lists skills, which replace Gems from 17 November 2026; a share can't open a chat inside one, so Presets carry their full instructions.

**Dragging the screenshot preview on ZUXOS:** not checked on the tablet yet. Record here whether the corner preview can be dragged into RickNotes; if it can't, Share → RickNotes (ticket 27) covers it.

A PDF that can't be opened raises `DocumentOpenException` (`Missing`, `PasswordProtected` or `Damaged`), and the screen shows its message, which names the file and the reason.

Logging goes through `logging/AppLog`, which writes every line to logcat and to a rolling file in the app's private storage (`files/logs/`): `logging/RollingLogFile` moves `ricknotes.log` to `ricknotes.1.log` when it would pass 1 MB, so the log never takes more than 2 MB. "Share log" in Settings copies both into one file in the cache and sends it through the Android share menu with a `FileProvider`. The file leaves the tablet, so it holds file names, timings and errors only: never stroke data, page images or clipboard text (the pen test screen logs to logcat only for that reason).

## Instant Send

Done and Stuck always save the Question and write its Send marker first (`core`'s `scratch/ScratchStore`), and the folder sync carries both.
With a receiver's address in Settings, `viewer/QuestionSender` then also hands the Send to a receiver you run:

1. It shows "Sending…" and moves to a thread of its own, so neither the pen nor the save thread waits.
2. `viewer/QuestionPicture` draws the Question as it was at the tap: the whole page on white, 2 pixels to the point, with the asked question at its top if it answers one.
3. `core`'s `scratch/InstantSend` builds the request, and `adapters/receiver/HttpSendPost` posts it once.
4. [The waiting line](#the-waiting-line) then says it was sent, or goes by the folder sync when it didn't get there.

**The request:** `POST <address>/send`, `Content-Type: application/json`, at most 10 MB (10,000,000 bytes), with these fields:

| Field | Value |
|-------|-------|
| `v` | 1 |
| `document` | the PDF's path inside the Study folder |
| `questionId`, `questionNumber` | the Question's number, twice: today they are the same |
| `kind` | `done`, `stuck` or `ask` |
| `confidence` | 25, 50, 75 or 100; left out for Skip, Stuck and Ask |
| `unfinished` | `true` on the `done` a [Stop](#stop-and-rest) sends; otherwise left out |
| `heightPt` | the page's height in PDF points |
| `timestamp` | the same as in the Send marker |
| `askedId` | on a page that answers an asked question, that question's ID; otherwise left out |
| `png` | the page, in base64 |

**The answer:** any 2xx means the receiver has stored the Send. Anything else, a redirect included, or no answer within 5 seconds counts as not delivered. There is no retry, since the marker comes with the sync anyway.
So a receiver can get the same Send twice, by POST and later by sync, and tells by `questionId` and `timestamp`.
A request over 10 MB, or a Question over about 20 A4 pages tall, isn't sent, and [the waiting line](#the-waiting-line) says so.

The log has one line per try: the Question's number and the HTTP status or the kind of error. It never has the address or the picture.
Only `https` works, with a certificate Android trusts: decision [0013](decisions/0013-instant-send-over-https-only.md).

## Next

**Next** tells the waiting study chat to go on, as typing "next" there does (`viewer/NextState`, `viewer/WritingRow`). Its marker always comes first, and with a receiver set it is then posted once, to the same address as a Send:

| Field | Marker `sent/next-<timestamp>.json` | Request |
|---|---|---|
| `v` | – | 1 |
| `document` | – | the PDF's path inside the Study folder |
| `kind` | `next` | `next` |
| `timestamp` | when it was tapped, in ms | the same |
| `questionId` | the Question on the screen; left out on Learning and on a page nothing was written on | the same |
| `after` | the `timestamp` of the Send or Ask to read first; otherwise left out | the same |

- **No Question is needed.** A Next can be the first thing in a pad, and then makes its folder.
- **Unsent writing** on the Question showing makes Next ask: **Send it** or **Skip it**. Unsent is ink the last Send didn't have. After a restart, any Question with ink that changed after its last Send counts.
- **Send it** writes the Send's marker, then the Next's with `after`. The Next is posted once every earlier Send has ended, well or badly (`viewer/PostOrder`). If the Send can't be saved, no Next goes.
- **Right after Done, Stuck or Ask,** for 2 minutes, a Next names the last of them in `after` too. **Skip it** never does.
- **A double tap** counts once. After a tap Next is off until a Lesson or question arrives, or for 5 seconds, and in any case while it is still on its way (`core`'s `scratch/NextPause`).
- **A palm** resting on the row does nothing while the pen writes and for half a second after. The pen itself always works there.

An older receiver answers a Next with an error. The waiting line then says it goes by sync, as when nothing answers.

## Stop and Rest

**Stop** and **Rest** are in a row of their own under the AI panel (`viewer/StudyRow`, `viewer/StudyTaps`), on Learning and on Doing questions, and away from **Next**. With the AI panel off there is no row. A palm does nothing there while the pen writes.
The row is above the strip where a swipe leaves the app: right after a tap in that strip Android may keep the next one to itself, and an **Undo** must not get lost.

**Stop** tells the study chat to mark what is there, wrap up and end. The row says "Stopping…" with **Undo** for 5 seconds (`viewer/StopState`), and leaving the app ends that time. Then these go, the marker first and then the POST, as for a Next:

1. The Question on the screen, if it has unsent writing: a Send of kind `done` with `unfinished: true` and no `confidence`. The Question stays open. Writing on the Document's own page isn't sent.
2. A `stop`, once that Send has ended, well or badly.

**Rest** offers 5, 15 and 25 minutes. The row then counts down beside **I'm back**. At the end it rings and says "Break over", and nothing goes on until **I'm back** is tapped.

| Field | `stop` | `rest` | `back` |
|---|---|---|---|
| Marker in `sent/` | `stop-<timestamp>.json` | `rest-<timestamp>.json` | `back-<timestamp>.json` |
| `timestamp` | when Undo was over | when it was tapped | when it was tapped |
| `questionId` | the Question on the screen, if there is one | – | – |
| `after` | the `timestamp` of the Send or Ask to read first, as in a Next | – | the Rest's `timestamp` |
| `minutes` | – | 5, 15 or 25 | – |

The request adds `v` and `document`, as for a Next. **What the receiver takes:** its answer to `/new` can have `can`, a list of the kinds it knows of `stop`, `rest` and `back`.

- **Without `stop` there,** Stop sends nothing at all and says so, since such a receiver would take the unfinished writing for an answer. The same before its first answer, and without a receiver.
- **Without `rest` there,** the break counts and rings, and a note says that the study chat isn't told.
- **A Back goes if its Rest went,** also right after the app was started again.

**The break** (`rest/Breaks`, `core`'s `scratch/Rest`) is one for the whole app, and belongs to the Document it was tapped in, also after a rename. It is kept in the app's settings by when it began, so it goes on over another Document, a killed app and a restart.

- **Any other tap ends it,** its alarm and its message: Done, Stuck, Ask, and Stop once Undo is over. The receiver ends the break on such a tap by itself, so no Back goes.
- **Next and Start ask first** while there is time left. **End it and go on** sends the Back before them. Once it has rung they go at once, without a Back.
- **During a break** nothing turns by itself, neither the side nor the question.

**The ring** (`rest/AndroidBell`):

- **On time:** `AlarmManager.setAlarmClock` rings with the app closed, the screen off and in Doze. Android starts the app for it (`rest/RestReceiver`).
- **The sound** is that of a notification, over and over, at the volume of alarms. A tap on **I'm back**, there or in the app, ends it, and so does swiping it away. After a minute a silent notification takes its place.
- **"I'm back" on the notification** opens the app and sends the Back.
- **On the screen** "Break over · I'm back" is in the row, or on a card at the bottom left where there is no row, also on home.
- **Notifications** are asked for at the first Rest. Without them it rings only while the app is on the screen (`rest/AppSound`), and each Rest says so.
- **After a restart** the alarm is set again, once the tablet was unlocked. An end that was missed rings then if it is at most 10 minutes ago, or else only shows.

## Ask

**Ask** is a switch that lets the student circle what they don't get with the pen (`viewer/CircleAsk`, `viewer/AskSender`). The study chat answers it and never marks it. One `CircleAsk` state belongs to each Document, so both Panes and both writing sides share it.

- **Switch:** tapping **Ask** under the page (AI panel on) or under a Question turns circling on; tapping it again or
  tapping a finger on the page, Question or AI panel turns it off (a tap on a Reply there does nothing else). It also
  turns off when a tap closes the last Ask button in this Pane (closing the AI panel with the pad folded, or folding
  the pad with the AI panel off) and when the Pane stops or leaves the Document (`onStopOrDispose`, after settling).
  Opening a second Pane doesn't turn it off in the first. While on, the button is filled with a `selected` accessibility
  state and the line slot of `WritingRow` says "Circle what you don’t get". It is not grey for want of ink.
- **Unheld pad:** a Pane whose scratch pad isn't held yet (`state.held == null`) can't send an Ask, so the pen writes
  as always there (and a finger tap leaves circling alone) even while circling is on in the other Pane. `InkLayer`
  reads the current `AskCircling` through updated state, not a copy captured when the view was made.
- **Circling:** the pen draws a dashed loop like the Lasso's. It selects nothing, shows no Lasso menu, writes no ink, isn't an undo step, works on a read-only Document and on a blank page or Question, and lets go of any Lasso selection when it turns on. Fingers still scroll, zoom and Finger erase.
- **Slips:** a loop narrower or shorter than 4 pt (`MIN_CIRCLE_PT`), a pen down beside the page, or a cancelled stroke sends nothing and leaves circling on.
- **Freeze and Undo:** when the pen lifts, circling turns off so the next stroke writes as before. The page picture
  inputs (or the `Question` object), `boxPt` (cut to the page), and lift timestamp are frozen right then. For 3 seconds
  the loop stays drawn and the line slot says "Asking about this" with **Undo** (leaving no marker, no request and no
  "You asked"). Writing made during those 3 seconds never enters the request and is never overwritten on disk:
  `ScratchPad.askQuestion` saves the Question as it was when queued (through `handOvers.fileOf`) while writing the
  marker and POST from the frozen one, and leaves later strokes in `unsaved` for their own save so every queued send
  writes in order.
- **Settling:** **Done**, **Stuck**, **Next**, **Stop**, **Rest**, **I’m back**, **Start**, another tap on **Ask**,
  and leaving the app (`ON_STOP`) send a pending Ask first, at once, so markers and posts keep their order. A Done or
  Stuck behind an Ask is posted once the Ask’s post has ended, well or badly (`viewer/PostOrder`). When the Document
  closes within the 3 seconds and its shown `PdfPages` is closed, the page Ask opens a `PdfPages` of its own on the
  same file to draw and send the picture, and always closes it afterwards (other draw failures still fail as before).
- **AI panel off:** a circle drawn on the page beside a Question still works and opens the AI panel with the page side
  showing once the Ask goes out and the pen has been away (`PenNearby.keepsWhatShows()`, checked on the same look loop
  as `AiState` and `AskedPanel`), since its answer is a Lesson there. Whether to open is decided at pen lift
  (`PendingAiOpen` is armed while AI is off, disarmed while on), so closing AI during the 3 seconds keeps it closed.
  If the pen is already away it opens at once; any tap on AI or Scratch pad (`open`, `fold`, `toggleAi`,
  `openAiOnPage`) or hiding the Tab (disposing `Beside`) disarms and drops the wait (pressing Home keeps it), and it
  is never saved with the view. Undo doesn’t disarm `PendingAiOpen`: it drops the send, so the arm is never used and
  the next page Ask sets it anew.
- **Timestamps and double taps:** the marker and request timestamp is when the pen lifted (made unique through `LastTaps`). Two circles within a second on one page or Question are two Asks.

**On a Question** it is a Send of kind `ask`, without Confidence. **On the Document's page** or **on an AI panel
item** it has its own marker `sent/ask-<timestamp>.json` and request. All three add `"circled": true` (never written
when false); older markers without `circled`, `boxPt`, `pageSizePt` or `about` (and markers with an unknown
`about.kind`) are still read everywhere markers are read. Other kinds (Done, Stuck, Unfinished) stay byte for byte as
before.

| Field | Page marker `sent/ask-<timestamp>.json` | Page request | Question marker `sent/<id>-<timestamp>.json` | Question request | Item marker `sent/ask-<timestamp>.json` | Item request |
|---|---|---|---|---|---|---|
| `v` | – | 1 | – | 1 | – | 1 |
| `document` | – | PDF path inside Study folder | – | PDF path inside Study folder | – | PDF path inside Study folder |
| `questionId`, `questionNumber` | – | – | `questionId` only | both | – | – |
| `kind` | `ask` | `ask` | `ask` | `ask` | `ask` | `ask` |
| `timestamp` | when the pen lifted, in ms | the same | when the pen lifted, in ms | the same | when the pen lifted, in ms | the same |
| `pageId` | page's `id` in Ink file | the same | – | – | – | – |
| `pageNumber` | from 1 through Document | the same | – | – | – | – |
| `about` | – | – | – | – | `{"kind":"lesson"\|"reply"\|"ask","id":"<text>"}` | the same |
| `heightPt` | – | – | frozen Question height in pt | the same | – | – |
| `boxPt` | `[left, top, right, bottom]` cut to page | the same | `[left, top, right, bottom]` cut to frozen Question | the same | `[left, top, right, bottom]` in picture px, cut to picture | the same |
| `pageSizePt` | `[width, height]` as shown | the same | `[page width, heightPt]` | the same | `[width, height]` in picture px | the same |
| `circled` | `true` | `true` | `true` | `true` | `true` | `true` |
| `png` | – | whole page with Pictures and ink, base64 | – | frozen Question with asked head, base64 | – | whole picture file bytes, or window copy without loop, base64 |

- **In the AI panel** (`viewer/AiPanelCircling`, `viewer/AiPanelTouch`, `viewer/WindowCopy`): while circling is on, a
  parent of the list consumes stylus touches (never hovers) in `PointerEventPass.Initial`, so the pen never reaches a
  live `DrawingView` (`DrawingFingers` also drops any consumed down before calling the web page). A finger still scrolls
  the list and moves a live drawing; a clean finger tap turns circling off and consumes its up event so a Reply doesn't
  open its Question. On lift, the item holding most of the loop's box wins (none under it keeps circling on). The loop
  stays with its item if the list scrolls during Undo.
- **What is sent for an AI panel item:** an item showing its picture sends that file's own bytes whole with `boxPt`
  mapped onto the picture's pixels. Words only or a live drawing copies what shows of the item on screen with
  `PixelCopy` after hiding the loop for a drawn frame, then puts the loop back; if the copy fails, nothing is written
  or sent and a message says so. `about.id` is a lesson's id, a reply's `<question-id>-<n>`, or an own question's
  timestamp, always as text.
- **What needs `circle`:** circling an AI panel item checks `"circle"` in `can` of `GET /new` (`ReceiverKinds.known`),
  like `stop`, with its own messages for no address, no answer yet, and an older computer ("needs the computer's
  update"). Without it nothing is written or sent. Page and Question circles never depend on `circle`.
- **The ink is saved first,** on the save thread, and only then the marker (for a page Ask). If the save fails there is no marker, and the waiting line says so.
- **It is no answer.** Next still asks about the writing, and the page doesn't give way to a new question. A request for a Next still waits until that of an Ask before it has ended.
- **"You asked"** in the AI panel comes from the markers (`core`'s `scratch/Asks`). Item Asks are titled "You asked ·
  lesson", "You asked · reply on Q3" or "You asked · your own question", and the waiting line names them alike (never
  "page 0"). Its picture cuts all four sides (`PagePart`/`cutPicture`, box plus `RED_MARK_MARGIN_PT`) and puts the crop
  at its horizontal place on a white strip as wide as the picture, so a small circle isn't blown up to the panel's width.
  Kept in `you-asked/`, the newest 100.

An older receiver refuses the kind, and the waiting line says it goes by sync. An older RickNotes passes over `ask-` markers, but takes a Question's Ask for an answer after a restart.

## Start

**Start** opens a revise session for a Course folder (`start/SessionStart`, wired in `StartRoute`). It is on home and in the Document toolbar, and opens a window with, from the top (`start/StartWindow` and `start/StartFlow`):

- **Carry on** with the course on it: the one of the Document showing, or else of the newest Recent Document. **Another course** changes it.
- **The Notebook line** under it (`start/StartNotebook`): the Notebook's name without `.pdf` (or a new "Study notes"), with **Change** to pick another Notebook of that course for this window only. Its height is reserved while loading or before a course is known.
- **Suggested** and **My queue,** the student's own list for later. A tap on an entry starts it; the **×** takes one off the queue.
- **A box for his own words,** with **Start** and **Add to queue**. While an entry is on its way to the queue, adding the same one again does nothing.
- **Pick a file:** the course's folders and PDFs (`start/StartDialog`), each with its own **Add to queue**.

What was picked then goes these steps:

1. `core`'s `studyfolder/StudyNotebooks` finds the course's study Notebook: what he picked with **Change** if it is in that course, else the Document showing if it is a Notebook of the course, else the last one used with the AI panel on that is still in the course, or else "Study notes", which `Notebooks` makes if it isn't there.
   The window reads the same choice without making a file or noting it. A wish of another course uses that course's last Notebook unless the student is in one of that course, and the note of a sent Start names the opened Notebook whenever it wasn't the one the window named.
   The list of used ones is in the app's settings and follows a rename or move in the app.
2. The Notebook opens in the Focused Pane, and `viewer/StudyTurn` turns that Tab to the AI panel with the page beside it.
3. `core`'s `scratch/Starts` posts the Start once, to the same address as a Send. **There is no marker:** a Start never goes by the sync.

| Field | Request |
|---|---|
| `v` | 1 |
| `document` | the opened Notebook's path inside the Study folder (the one he is in, picked, last used, or made): this session's Lessons and questions go there |
| `kind` | `start` |
| `timestamp` | when it was tapped, in ms |
| `course` | the Course folder's path inside the Study folder; `document` is inside it |
| `about` | the folder or PDF picked, inside `course` |
| `pick` | the `id` of the list entry picked. `course` is that entry's own |
| `words` | what the student typed: one line, at most 500 characters |
| `courseId` | the course the student said this folder is, if he was asked |

At most one of `about`, `pick` and `words` is there; with none it is **Carry on**.

- **A 2xx means stored, not started.** If the session can't open, the receiver sends a Lesson that says why.
- **A refusal,** any other status, means no session. **Not reached** (no such address, nothing listening, no secure connection) means the same. The note says so.
- **No answer** in 5 seconds may mean either, so the note says only that. The Start is kept in the app's settings, and typed words stay in the box: the same one tapped again within 10 minutes has the same `timestamp`, and the receiver opens no second session. Any answer ends that.
- **A double tap** is one Start: a new one waits until the last has its answer.
- **A second Start asks first** while the last one, at most 10 minutes old, still waits for a chat. Once a chat works on it, only a Start for the same course asks.
- **A refused `pick`** may be gone from the list, so the note says that. Each opening asks for the list again.
- **[The waiting line](#the-waiting-line)** in the study Notebook says what became of it.
- **It counts as a send** for what turns the side: the first question or Lesson turns it, unless the student has written since.

### The list of what to start

`GET <address>/starts`, with the login of `/new`, answers with it (`adapters/receiver/HttpStarts`, `core`'s `scratch/StartsChoices`):

| Field | Holds |
|---|---|
| `v` | 1 |
| `suggested` | what the receiver suggests, best first; the app shows 4 |
| `queue` | the student's own, oldest first, at most 50 |
| `courses` | each course on offer: `id`, `name`, and `course`, its Course folder, if the receiver knows it |

An entry has `id`, `title`, `courseName`, maybe `why` ("due Thu 31 Dec"), and `course` if known. One the app can't read is passed over.

- **It is asked for at every opening** and kept in the app's settings, so the window shows the last one at once. A new list waits until nobody has touched the window for a moment, so no entry moves under a finger (`start/SteadyList`).
- **The order waits in the same way:** from the home screen, his latest course comes first only once the Study folder is listed. For the same reason the two lists take no tap for 0.6 seconds after they change.
- **Out of reach,** the window shows the kept list and since when. A 401 or 403 is a wrong login and is said so.
- **An older receiver** answers with a 404 or 405, and only those count as one. Then there is the file list alone, without the box or a queue.
- **An entry without `course`** asks once which Course folder it is. **A folder in no `course`** asks once which course it is, and `courseId` tells the receiver. Without `courses` nothing is asked.

`POST <address>/starts` changes the queue, and a 2xx means it is on the receiver's disk:

| Field | Holds |
|---|---|
| `v` | 1 |
| `do` | `add` or `remove` |
| `id` | for an `add`, when it was tapped, in ms |
| `title`, `course` | `add` only. The title is cut at 120 characters |
| `about` or `words`, `courseId` | `add` only, as in a Start |

- **After no answer** the same thing added again has the same `id`, so it is there once. Once a list has had that `id`, it is a new entry.
- **Undo sends nothing.** The `remove` goes 6 seconds after the **×**, or when the window closes or the app goes to the background. Put back by an `add`, an entry would lose its place and its words, which the list doesn't give. If the `remove` fails the entry comes back.
- **The box empties only after a 2xx.** Its half-typed words are kept when the app is closed.

## Replies from the study chat

The study chat answers a Question by writing files into the Document's scratch pad, and the folder sync brings them to the tablet:

| File in `<name>.pdf.scratch/` | Written by | Holds |
|---|---|---|
| `replies/<question-id>-<n>.png` | the study chat only | the Reply as a picture |
| `replies/<question-id>-<n>.md` | the study chat only | the same Reply as text |
| everything else | RickNotes only | Questions, their Versions and Send markers |

**Each file has one writer.** RickNotes never writes, renames or deletes anything in `replies/`, and makes no such folder. The study chat writes nowhere else in the pad.

**Names:** `question-id` is the Question's number and `n` counts up from 1, both without leading zeros, at most nine digits. The ending is lower case. Either file alone is a Reply too. Any other name is passed over, so a sync app's temporary and conflicting copies never show, and so are links.

**What shows:** `core`'s `scratch/Replies` lists the folder, and `viewer/ReplyShelf` shows it below the Question, newest last, or the AI panel does when it is on. While the panel is open and the app on screen it lists again every 2 seconds, since nothing reliably tells an app what a sync app wrote.
A Reply whose Question isn't in the pad goes in the **Loose replies** row. A blank new Question can take the number of one that is gone: the Reply stays loose until that page is written on or sent.

**Pictures:** a listing reads only the size of a new picture, so each row has its full height from the start. Only those in view are decoded (`viewer/ReplyItem`), at most 1,600 pixels wide.
The text shows instead when a picture is missing, broken, half-synced or too big, and a short message when there is no text either. Too big means over 100 million pixels, over 16 million once made narrower, or over 20 times as tall as wide.
A file the sync goes on writing changes size or time, so it is read again by itself. Text shows as written, without Markdown formatting, up to 20,000 characters.

**What the rest of the app does with `replies/`:**

| Doing this | Replies |
|---|---|
| Rename or move the Document, or its folder | go with it, unchanged: the whole pad folder moves in one step |
| Link Orphaned ink to a PDF | go with it, like the pad |
| A Question's Undo, eraser, Done or Stuck | untouched |
| Export with ink, Send to, Log PDF, instant Send | left out |
| Home screen and tree drawer | hidden, with the rest of the pad |
| Versions | none kept: the study chat has the original |

A Reply on its way under the old name while the Document is renamed comes down into a pad folder of the old name, and isn't shown. An older RickNotes doesn't read the folder.

## Questions from the study chat

The study chat asks a question by writing it into the Document's scratch pad. It is answered on a page of its own:

| File in `<name>.pdf.scratch/` | Written by | Holds |
|---|---|---|
| `asked/<asked-id>.png`, `asked/<asked-id>.md` | the study chat only | the question as a picture, as text, or both. `asked-id` is when it was asked, in ms |
| `asked/<asked-id>.json` | the study chat only | optional section numbers it covers: `{"topicNumbers":["8.1.9","8.1.14"]}`, at most 10,000 bytes |
| `links/<question-id>.json` | RickNotes only | `askedId`, the asked question this Question answers, and `headPt`, how far down the page it reaches |

Names, links, broken and huge pictures are treated as in `replies/`, and RickNotes never writes, renames or deletes anything in `asked/`.

**The page:** the question fills the page's width at the top (`viewer/AskedHead`), with a whole blank page below it. It is no ink, so the pen, eraser, Lasso and Undo never change it.
Until the first stroke only the app's memory ties the page to the question. The link is then saved just before the Question. It is a file of its own because an older app refuses a Question file with a field it doesn't know.
Once there is ink, `headPt` stays. A picture that comes after its text is made to fit in that space, so it can't slide under the ink.

### The question stays at the top

The view of such a page has two bands (`viewer/QuestionBands`), each with a `QuestionScroll` of its own. They show two parts of the one page:

| Band | Shows | Height |
|---|---|---|
| the question | the page from its top to `headPt` | what the question needs at the panel's width, at most 40% of the view (`ASKED_SHARE`) |
| the working | the page from `headPt` down | the rest |

- **Nothing on disk changes.** Ink keeps its place on the page, also ink written over the question, and Done draws the whole page as before.
- **Fingers and the wheel** move the band they are on. The question's place isn't saved: it opens from its top. A question that is longer than its band has a bar at its right.
- **Zoom:** each band has its own. The question never gets narrower than the panel, and its band keeps its height.
- **While the working is at its top** and the question at its end, both bands are one page (`joined`), and a stroke may cross the line. Otherwise what is past the line is another part of the page: a stroke is cut off there and kept only as far as it showed, the Lasso stops, and the Eraser takes only what shows under it.
- **An older app's place** higher up than the working shows the working from its top.

### When it opens

**When it opens:** by itself if the page showing is blank, or unchanged since it was sent or passed with **Skip it**, and the pen has been away for 2 seconds. A pen that is only near delays it. Otherwise the **New question** badge shows, and each tap goes to the next one (`viewer/AskedState`). On a narrow panel the badge is short (**New · 2**), so the Question numbers stay in view.
A question asked over a day ago waits behind the badge. One passed with **Next** while nothing was written under it leaves the badge for good. That is noted in `skipped.json` in the app's private folder for the Document, and losing that file only brings the badge back.

**The fast route:** while the scratch panel or the AI panel is open, the app on screen and a receiver's address set, the app asks `GET <address>/new?document=<path>&since=<cursor>` every 3 seconds (`core`'s `scratch/NewItems`, `adapters/receiver/HttpNewItems`).
`document` is the PDF's path inside the Study folder, percent-encoded. `since` is left out the first time. The answer, at most 32 MB (32,000,000 bytes) and within 15 seconds:

| Field | Value |
|-------|-------|
| `v` | 1 |
| `next` | a whole number, sent back as `since` next time |
| `sends` | optional: what became of the student's taps, see [the waiting line](#the-waiting-line) |
| `items` | each with `kind` (`asked`, `reply` or `lesson`), `id` (the file's name without its ending), `text`, `png` (base64), `questionId` for a Reply, `html` (a [moving drawing](#a-moving-drawing)) or `topic` (`{"number","at","of"}`) for a Lesson, and optional top-level `topicNumbers` (array of valid section strings, at most 50) for `asked` and `lesson` |

Items go in the app's private storage (`core`'s `scratch/ReceivedItems`), and only then does the cursor move on. So a crash means asking again, and losing nothing. An item it can't read is passed over.
The app's own copy goes once the synced file is all there: a picture that ends as a PNG does, a drawing that ends in `</html>`, a topic JSON that reads with a valid `topic` or at least one valid `topicNumbers` entry, or a text at least as long.
Items received before this version get their numbers from the synced file.
Anything but a 200 with such an answer doubles the wait, up to a minute, and the synced files come as usual. The log never has the address or an item's contents.

| Doing this | Asked questions and links |
|---|---|
| Rename or move the Document, or its folder | both go with it, and so does what the receiver sent |
| Delete the Document outside the app | the pad stays, as today. What the receiver sent stays in private storage, unused |
| Delete a Question's file outside the app | its asked question waits for a page again. A later Question with that number doesn't get the old link |
| Delete an asked question's files | the page keeps its ink and its space, and says the question can't be shown |
| Export with ink, Send to, Log PDF | left out, like the rest of the pad |

An older RickNotes reads neither folder. It shows such a page with blank space where the question is.

## The AI panel

With the AI panel on, the study chat's Lessons and Replies, and what the student asked, are on the left (`viewer/AiPanel`), and on the right the Document's page or its scratch pad, never both.

| File in `<name>.pdf.scratch/` | Written by | Holds |
|---|---|---|
| `lessons/<id>.png`, `lessons/<id>.md` | the study chat only | the Lesson as a picture, as text, or both. `id` is when it was made, in ms |
| `lessons/<id>.html` | the study chat only | its moving drawing, if it has one: one web page, at most 2 MB, that ends in `</html>` |
| `lessons/<id>.json` | the study chat only | its topic and/or section numbers: `{"topic":{"number":"7.1","at":1,"of":6},"topicNumbers":["7.1","7.2"]}`, at most 10,000 bytes |

A valid topic has `number` matching `[0-9A-Za-z]+(\.[0-9A-Za-z]+)*` (at most 12 characters, JSON string) and JSON whole numbers `1 ≤ at ≤ of ≤ 999`; unknown keys are ignored.
`topicNumbers` is an array of strings checked by the same `number` rule: bad entries are dropped, duplicates removed, and at most 50 kept.
Anything else, or a file over 10,000 bytes, half-written or not UTF-8 JSON, counts as no topic or numbers and logs nothing passed over. A `.json` file alone waits for its picture or text.

**Links between headings, questions and notes** (`core`'s `scratch/HeadingLinks`): nothing is tagged by hand or written to `asked/`, `lessons/`, `links/` or the ink.

- **Section numbers** (`core`'s `scratch/SectionNumbers` parses the title) come from the item's JSON `topicNumbers` if
  present, else from the first markdown line starting with `#` after stripping `$`, `\textcolor{..}`, `\textsf`, braces
  and `\&` (with same-parent ranges such as `7.2.2–7.2.4` expanded). For a Lesson only a run at the start of the title
  counts, with `topic.number` prepended if missing; for an asked question only numbers following `Section`/`Sections`
  or `Ch <number>:`.
- **Heading → question pages** (`viewer/HeadingLinksRow`, `viewer/HeadingLink`): under each Lesson's heading, every section number lists chips
  (`Q33`, `Q34`, …) for question pages whose linked asked question equals that heading or starts with `<heading>.`
  (`10.3` matches `10.3.4`; `8.1.1` never matches `8.1.12`). Tapping a chip opens that question page. "No question page
  yet" shows only once both the asked questions were read and the pad is held.
- **Question page → notes page** (`viewer/NotesButton`, `viewer/NotesLookup`): a **Notes** button in `QuestionRow` looks off the main thread
  for the page with the most strokes (earlier page on a tie) inside the first candidate lesson window that has strokes,
  checking lessons sharing a heading (either way round) made before the question (newest first), then after it (oldest
  first), then the last lesson before it. A headed lesson's window runs to the next headed lesson (an unheaded lesson's
  to the next lesson of any kind), capped at 3 hours. If the AI panel is on, the scratch side folds so the page takes
  its place. None or an IO failure shows a Toast.

Names, links, broken and huge pictures, renames and exports are treated as in `replies/`, and both ways to the tablet are those of asked questions.

**The switch** is the scratch panel's own state: open is **Doing questions**, folded is **Learning**. So the side that goes away closes as a hidden Tab or a folded panel does, and comes back at the same page, zoom and Question. A jump to a Red mark, **Open in Document** and a shared Picture turn to the page.

**The order** is by time. A Reply's name has no time, so it keeps the one its files had when first seen. `core`'s `scratch/AiItems` writes that and what was read to `ai-panel.json` in the app's private folder for the Document. Losing that file loses only the reading place.
An item is read once its end was on the screen. A new one scrolls into view only if the list was at its end. Otherwise **New** shows. The student's own question always scrolls into view: it is never unread, so no **New** would tell of it.

**What an arriving item turns** (`core`'s `scratch/SideTurns`):

| Arrives | Turns the right side to |
|---|---|
| a Lesson | the page |
| an asked question | the scratch pad |
| a Reply | nothing |

Only if nothing was written, on either side, since the last Done, Stuck, Ask or Next, and once the pen has been away for 2 seconds. Otherwise that side of the switch gets a dot. Of several at once the newest decides. A Lesson or question over a day old turns nothing, and nor does one that was there before the panel was turned on.
With one Document in both Panes only one of them turns to a new question, as they share the scratch pad.

An older RickNotes doesn't read `lessons/`, and passes over a `lesson` from the receiver.

### A moving drawing

A Lesson with `html` shows that page live (`viewer/DrawingItem`), with the Lesson's text above it. Its picture, a
still of the same drawing, covers it until it has loaded and drawn itself (seconds for a big one), and stays for good if
the page is too big, isn't all there, crashes or hangs. A finger on the still scrolls the panel. A page that broke isn't
tried again until the AI panel or the Document is opened anew. A drawing whose text and picture haven't come yet isn't listed.

**The pen comes first:** loading a page, and drawing it for the first time, each hold up the main thread, and ink with
it (1.6 seconds for the first real drawing on the emulator, which has no graphics chip). So the page loads unseen, and
each of the two waits until the pen has been away from both Panes for 2 seconds (`MainActivity.penIsNear`).

**Shut in** (`viewer/DrawingView`): the page was written by an AI, so its scripts run and reach nothing. It comes from
memory, at an address that can't exist, with a policy that allows only what is in the page. There is no file access,
no storage, no link out and no way into the app. Android's web view is sent through a proxy where nothing listens,
since a page's policy doesn't stop every connection (decision
[0015](decisions/0015-drawings-are-cut-off-with-a-dead-proxy.md)).

**Whose finger it is** (`viewer/DrawingFingers`, `viewer/DrawingTouch`): where the page's CSS has `touch-action:
none`, the drag is the drawing's. Where it lets the page pan up and down, a drag up or down scrolls the panel and one
sideways stays with the page. Compose gives a view all the fingers and the pen or none of them (decision
[0012](decisions/0012-compose-sees-one-tool-per-gesture.md)), so the app hands the page its one finger itself. The pen
writes beside it meanwhile.

## The waiting line

After a Done, Stuck, Next, Ask, Start, Stop or Back one line says what became of it, until its answer comes (`viewer/WaitingRow`, `viewer/WaitingState`, `core`'s `scratch/AwaitedAnswers`). It is about the Document, so both Panes show the same one. The first of these that fits wins:

| The line | When |
|---|---|
| Q1 couldn’t be sent. Try again | the marker couldn't be written |
| Sending Q1 … | the marker is written and the request is under way |
| Q1 sent · can’t reach your computer now | `/new` has had no answer for a minute |
| Q1 sent. No study chat is open: open one or tap Start | `no_chat` |
| No reply to Q1 after 10 min. Look in your study chat | 10 minutes after the tap, also while a chat works on it |
| Q1 sent · your study chat is working on it | `working` |
| Couldn’t reach your computer. Q1 goes by the folder sync | the request failed, and `/new` hasn't named it since |
| Q1 is a big page, so it goes by the folder sync | it is too big for a request |
| Q1 saved · it goes with the folder sync | there is no receiver, or the app was stopped while sending |
| Q1 sent · waiting for your study chat | otherwise |

For a Start the line says **Start sent** in place of the Question, and with `no_chat` that no study chat opened. One that didn't get there has no line, as it doesn't go by the sync: a note says so.
For a Stop it says that the chat is wrapping up while it works, and with `no_chat` only that none is open. A Rest has no line: the countdown is there.

From one minute on it also shows the minutes since the tap. Of several the newest shows, with **+1** for the others. The **×** takes away the one showing. After an hour a tap is forgotten.

**What ends it:**

| Tap | Ends with |
|---|---|
| Done, Stuck | a Reply to that Question with a higher number than the newest at the tap |
| Next | an asked question or a Lesson newer than the newest at the tap |
| Ask | a Reply to that Question as for Done, or a Lesson as for Next |
| Start | as for Next, or the next Start in this Notebook |
| Stop | a Lesson, as for Next |
| Back | as for Next |

- **An Ask and a Next** can both wait for a Lesson. It ends the older one only, since a Lesson that answers an Ask isn't the Next's.
- **Several on one Question:** a Reply ends them all, but not those the receiver still calls `received` in the same answer.
- `answered` and `passed` end a line too.

**What the receiver tells:** its answer to `/new` can have `sends`, a list with one entry for each tap on this Document in the last hour: `kind`, `timestamp`, `questionId` if it had one, and `state`:

| `state` | Meaning |
|---|---|
| `received` | stored, and a study chat is there that will take it |
| `working` | a study chat was told of it and still runs |
| `no_chat` | no study chat will take it now |
| `answered` | the study chat has sent its answer |
| `passed` | no study chat will act on it any more |

A state the app doesn't know counts as `received`, and an entry it can't read is passed over. A tap that isn't listed is only not known there, so its line stays. Without `sends`, from an older receiver, or while nothing answers, the line never says that a chat is working.

**Where it is kept:** `waiting.json` in the app's private folder for the Document. The markers aren't enough: they don't tell whether the receiver got one or that the line was tapped away, and another tablet's come with the sync. One that can't be read counts as empty.

**Where it shows:** between the buttons under the writing, or above them where fewer than 224 dp are free there (`viewer/WritingRow`). That room is there with nothing to say too, so neither the page nor a button moves. The row is above Android's gesture strip, which loses quick taps (ticket 114).

## Folder layout

```
core/src/main/kotlin/com/rickphobia/ricknotes/core/
  settings/            Settings model, SettingsSource/SettingsStore ports, SettingsLoader, CourseFoldersLoader
  studyfolder/         Study folder tree listing (app files hidden), Recent Documents, which folders start open
  ink/                 Stroke and Picture models, page IDs, screen to page coordinates and back, sizing a dropped Picture
  inkfile/             Ink file model, JSON codec, point packing
  layout/              Layout: Panes, their Tabs and where each is, and saving it in the settings as JSON
  session/             Document session: load, save timing, safe write, Pictures' `.assets` folder, Clock port
  revisionlog/         Revision log session: Entries, their JSON codec, Snip files in `_revision_log`
  redink/              Red marks: a Document's red pen strokes grouped into one mark per mistake
  logpdf/              Log PDF layout: which Entries go on which page of a Revision log's PDF; writing that file safely
  presets/             Presets file (`_ricknotes/presets.json`), Default Presets, and PresetSend export planning
  export/              Export plan: what an Export of a Document sends (bare PDF, pages with their strokes, or why not)
  touch/               touch interpreter: plain touch events in, actions (draw, erase, scroll, pinch, undo, redo) out; palm rejection, thresholds
core/src/test/kotlin/  JUnit tests, mirroring core's packages
app/src/main/kotlin/com/rickphobia/ricknotes/
  MainActivity.kt      entrypoint: wiring only
  RickNotesApp.kt      which screen shows (Screen.kt lists them; DocumentRoutes.kt, ShareRoutes.kt and AddPdfRoute.kt lead to them)
  TreeEditRoutes.kt    tree edits and + Notebook, joined to the Tabs, Recent Documents and Course folders
  adapters/settings/   SharedPreferences-backed settings and reading-position storage
  adapters/receiver/   posts a Send to the receiver, and asks it for new questions and Replies, over HTTPS
  logging/             AppLog and the rolling log file behind "Share log"
  files/               picker result to path, the PdfEntry a Document opens with
  studyfolder/         "All files access" and folder picker screens
  home/                home screen: Recent Documents row and Study folder tree (Compose)
  settings/            Settings screen ("Change folder", Favourite pens, finger gestures, instant Send)
  diagnostics/         hidden pen test screen: raw stylus events, newest first
  ink/                 touch layer over the pages: MotionEvent conversion, Jetpack Ink strokes, drawing finished strokes, Document sessions and the save thread
  imports/             reading dropped content into the app and checking it is an image or a PDF; Add PDF's steps
  panes/               Document screen: one or two Panes, tab bar, divider, tab dragging, tree drawer, Ctrl+W and Ctrl+\
  theme/               Material 3 light and dark theme (pages stay white)
  toolbar/             Document toolbar icons: pens, highlighter, eraser, Lasso, undo/redo, back, tree and split buttons
  viewer/              open Document: PdfRenderer adapter, zoomable page list, Pictures and dropping them, finger navigation, page jump, reading position, open errors, the Red ink badge and list
  snip/                renders a Lasso area of a page as front (with Pictures, no ink) and back (with ink too) PNGs, or as one picture to copy
  revisionlog/         Add mistake / Add key point and the Revision log screen: one Revision log session per Course folder while a screen uses it, the "Added" note and edit dialog, Export PDF
  logpdf/              draws a Revision log's PDF pages with Android's PDF writer
  sendto/              Export with ink toolbar button, Send to menu (Presets by target app, Both Panes, Save a copy…) and the Export progress dialog
  export/              draws an Export with PdfBox-Android: strokes onto the PDF's own pages, Inserted pages between them
  share/               opens the Share sheet for a PDF through the FileProvider (Log PDF and Export with ink)
app/src/test/kotlin/   JUnit tests for app code that runs on the JVM
app/src/preview/res/   the Preview app's label
config/detekt.yml      detekt rules on top of the defaults
gradle/                version catalog, wrapper, pinned daemon JDK, dependency verification metadata
scripts/               setup-android-sdk.sh; pr-try-link.sh (CI's PR-body link); retry-on-download-error.sh (CI's retries of the SDK setup and the builds after a download error), with tests in scripts/tests/
docs/                  spec, specs, tickets, decisions, history
```

## Pen buttons

Which buttons of the Lenovo Xiaoxin Stylus 2023 reach the app on ZUXOS, as seen on the pen test screen (Settings, long-press the "Settings" title). Draw, hover or press buttons in the grey area; each row shows the event, tool type, buttons held, pressure, hover state, tilt in degrees from upright and key code. Rows are also logged at debug level (`adb logcat RickNotes:D '*:S'`). Ticket 15 was to build the Pen button settings from this table; see the results below.

Results, 2026-12-26 (TB375FC, ZUXOS 1.5.10.060, the pen paired as "Lenovo Tab Pen Plus"), from a recording over USB:

| Side button | Key code (Lenovo's own) | What comes |
|---|---|---|
| One press | 600 | `ACTION_UP` only |
| Two quick presses | 601 | `ACTION_DOWN` and `ACTION_UP` together |
| Held | 603 | one `ACTION_UP`, and nothing when it is let go |
| Held, then pressed | 604 | `ACTION_UP` only |

The button talks over Bluetooth, so no touch or hover event ever carries it. Compose gives no view a key's `ACTION_UP` without its `ACTION_DOWN`; the test of 4 October saw nothing and the pen test screen showed 601 alone until ticket 120. `MainActivity.onKeyUp` still gets them all, and passes them to the pen test screen while it is open.

By default ZUXOS also creates a note on a hold and shows its pen menu on a press (Settings → stylus); turn both off. The pen has no eraser end.

`toolbar/EraserKeys` makes the pen erase from two keys while a Document shows. One press of the side button picks the Eraser and the next what was picked before, in both Panes at once.

The volume-up key does it for as long as it is held, as the side button can't tell when it is let go; it also counts as let go when the window loses its focus, since the app may not hear it then. A stroke already begun stays a stroke, and an erase an erase.
