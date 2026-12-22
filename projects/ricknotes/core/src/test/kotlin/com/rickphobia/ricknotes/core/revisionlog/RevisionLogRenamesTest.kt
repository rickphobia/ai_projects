package com.rickphobia.ricknotes.core.revisionlog

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.session.FakeClock
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.session.SharedSessions
import com.rickphobia.ricknotes.core.studyfolder.TreeEditRefused
import com.rickphobia.ricknotes.core.studyfolder.TreeEdits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path
import java.time.ZoneOffset

private val SNIPS = Snips(byteArrayOf(1, 2, 3), byteArrayOf(4, 5, 6))

private const val TUTO3 = "Y1/Sem1/EE2001/tutorial/tuto3.pdf"
private const val RENAMED = "Y1/Sem1/EE2001/tutorial/Tutorial 3.pdf"
private const val TUTO4 = "Y1/Sem1/EE2001/tutorial/tuto4.pdf"
private const val NOTES = "Y1/Sem1/EE2001/Notes.pdf"
private const val NOTES_IN_EE2002 = "Y1/Sem1/EE2002/Notes.pdf"

class RevisionLogRenamesTest {
    @get:Rule val folder = TemporaryFolder()

    private val clock = FakeClock()
    private val studyFolder: Path by lazy { folder.root.toPath() }
    private val course: Path by lazy { studyFolder.resolve("Y1/Sem1/EE2001").also { Files.createDirectories(it) } }

    // Runs each save at once, as if the save thread were idle.
    private val sessions = SharedSessions<RevisionLogSession>({ it }, { save -> save() })
    private val closes = mutableListOf<Boolean>()
    private val failures = mutableListOf<Pair<Path, Exception>>()

    private fun open(courseFolder: Path = course) = RevisionLogSession.open(courseFolder, clock, ZoneOffset.UTC)

    private fun sourceIn(documentPath: String) =
        EntrySource(documentPath, PageId("pdf-1"), 1, PageRect(0f, 0f, 10f, 10f))

    private fun logWith(vararg documents: String): List<Entry> =
        open().run {
            val added = documents.map { addEntry(EntryKind.MISTAKE, sourceIn(it), SNIPS) }
            saveNow()
            added
        }

    // What the app does after a tree edit: each log is opened through the shared sessions and closed again.
    private fun follow(
        from: String,
        to: String,
    ): Int =
        RevisionLogRenames.follow(
            studyFolder,
            from,
            to,
            using = { courseFolder, use ->
                val session = sessions.open(courseFolder) { open(courseFolder) }
                try {
                    use(session)
                } finally {
                    sessions.close(courseFolder) { closes.add(it) }
                }
            },
        ) { courseFolder, error -> failures.add(courseFolder to error) }

    private fun pathsIn(courseFolder: Path = course) = open(courseFolder).entries.map { it.source.documentPath }

    @Test
    fun `renaming a Document with two Entries finds both under the new path and none under the old`() {
        logWith(TUTO3, TUTO4, TUTO3)

        val carried = follow(TUTO3, RENAMED)

        assertEquals(2, carried)
        assertEquals(listOf(RENAMED, TUTO4, RENAMED), pathsIn())
        assertEquals(listOf(true), closes)
        assertEquals(emptyList<Pair<Path, Exception>>(), failures)
    }

    @Test
    fun `a renamed Document's logged red strokes, deleted Entries' too, are not offered again under its new name`() {
        open().apply {
            addEntry(EntryKind.MISTAKE, sourceIn(TUTO3), SNIPS, listOf(StrokeId("a")))
            delete(addEntry(EntryKind.MISTAKE, sourceIn(TUTO3), SNIPS, listOf(StrokeId("b"))).id)
            addEntry(EntryKind.MISTAKE, sourceIn(TUTO4), SNIPS, listOf(StrokeId("c")))
            saveNow()
        }

        follow(TUTO3, RENAMED)

        val reopened = open()
        assertEquals(setOf(StrokeId("a"), StrokeId("b")), reopened.loggedRedStrokes(RENAMED))
        assertEquals(emptySet<StrokeId>(), reopened.loggedRedStrokes(TUTO3))
        assertEquals(setOf(StrokeId("c")), reopened.loggedRedStrokes(TUTO4))
    }

    @Test
    fun `renaming a Course folder carries the Entries in the log that moved with it`() {
        logWith(TUTO3, TUTO4)
        val renamed = studyFolder.resolve("Y1/Sem1/EE2001 Circuits")
        Files.move(course, renamed)

        follow("Y1/Sem1/EE2001", "Y1/Sem1/EE2001 Circuits")

        assertEquals(
            listOf("Y1/Sem1/EE2001 Circuits/tutorial/tuto3.pdf", "Y1/Sem1/EE2001 Circuits/tutorial/tuto4.pdf"),
            pathsIn(renamed),
        )
        assertTrue(Files.notExists(course))
    }

    @Test
    fun `a Document moved to another course keeps its Entries in the old course's log, pointing at its new path`() {
        logWith(TUTO3)
        val other = studyFolder.resolve("Y1/Sem1/EE2002").also { Files.createDirectories(it) }

        follow(TUTO3, "Y1/Sem1/EE2002/tuto3.pdf")

        assertEquals(listOf("Y1/Sem1/EE2002/tuto3.pdf"), pathsIn())
        assertTrue(Files.notExists(other.resolve(RevisionLogSession.FOLDER)))
    }

    @Test
    fun `a Revision log open on a screen takes the new paths itself, so it saves no old path and no Conflict copy`() {
        logWith(TUTO3)
        // The Revision log screen has the log open, with an Entry not saved yet.
        val screen = sessions.open(course) { open() }
        screen.addEntry(EntryKind.KEY_POINT, sourceIn(TUTO3), SNIPS)

        follow(TUTO3, RENAMED)
        sessions.close(course) { closes.add(it) }

        assertEquals(listOf(RENAMED, RENAMED), pathsIn())
        assertEquals(emptyList<String>(), open().conflictCopies)
        assertEquals(listOf("revision_log.json"), logFilesIn(course))
    }

    @Test
    fun `a Revision log that can't be read is left as it was and reported, and nothing is thrown`() {
        val logFile = course.resolve(RevisionLogSession.FOLDER).resolve(RevisionLogSession.LOG_FILE)
        Files.createDirectories(logFile.parent)
        Files.write(logFile, "{ not json".toByteArray())

        val carried = follow(TUTO3, RENAMED)

        assertEquals(0, carried)
        assertEquals(course, failures.single().first)
        assertTrue(failures.single().second is RevisionLogDamaged)
        assertEquals("{ not json", String(Files.readAllBytes(logFile)))
    }

    @Test
    fun `a Revision log that can't be written keeps the new paths in its session and saves them on a retry`() {
        logWith(TUTO3, TUTO3)
        // A folder where the temporary file goes makes every write fail, as a full disk would.
        val temporary = course.resolve(RevisionLogSession.FOLDER).resolve(".revision_log.json.tmp")
        Files.createDirectory(temporary)
        Files.write(temporary.resolve("keep"), byteArrayOf(0))

        val carried = follow(TUTO3, RENAMED)

        assertEquals(2, carried)
        assertEquals(listOf(false), closes)
        assertEquals(listOf(TUTO3, TUTO3), pathsIn())
        Files.delete(temporary.resolve("keep"))
        Files.delete(temporary)
        clock.advance(RevisionLogSession.RETRY_DELAY_MS)
        assertEquals(listOf(RENAMED, RENAMED), pathsIn())
    }

    @Test
    fun `a Document moved to another course and back finds its Entries again, its red strokes still logged`() {
        open().apply {
            addEntry(EntryKind.MISTAKE, sourceIn(NOTES), SNIPS, listOf(StrokeId("r")))
            saveNow()
        }
        Files.createDirectories(studyFolder.resolve("Y1/Sem1/EE2002"))

        follow(NOTES, NOTES_IN_EE2002)
        val carried = follow(NOTES_IN_EE2002, NOTES)

        assertEquals(1, carried)
        assertEquals(listOf(NOTES), pathsIn())
        assertEquals(setOf(StrokeId("r")), open().loggedRedStrokes(NOTES))
    }

    @Test
    fun `a Document moved through two other courses, then renamed, still has its Entries follow it`() {
        logWith(NOTES)
        follow(NOTES, NOTES_IN_EE2002)
        follow(NOTES_IN_EE2002, "Y1/Sem1/EE2003/Notes.pdf")

        follow("Y1/Sem1/EE2003/Notes.pdf", "Y1/Sem1/EE2003/Notes 1.pdf")

        assertEquals(listOf("Y1/Sem1/EE2003/Notes 1.pdf"), pathsIn())
    }

    @Test
    fun `a Course folder whose Revision log is held with nothing to save can be renamed, and its Entries follow`() {
        logWith(TUTO3)
        // Home's due count has the log open, with no change.
        sessions.open(course) { open() }
        val edits = TreeEdits(studyFolder, stillSaving = { sessions.hasUnsavedLog(it) })

        edits.renameFolder("Y1/Sem1/EE2001", "EE2001 Circuits")
        follow("Y1/Sem1/EE2001", "Y1/Sem1/EE2001 Circuits")
        sessions.close(course) { closes.add(it) }

        val renamed = studyFolder.resolve("Y1/Sem1/EE2001 Circuits")
        assertEquals(listOf("Y1/Sem1/EE2001 Circuits/tutorial/tuto3.pdf"), pathsIn(renamed))
        // The held session's close wrote nothing under the old name.
        assertTrue(Files.notExists(course))
    }

    @Test
    fun `a Course folder whose Revision log has a change not yet saved can't be moved until it is saved`() {
        logWith(TUTO3)
        sessions.open(course) { open() }.addEntry(EntryKind.KEY_POINT, sourceIn(TUTO3), SNIPS)
        val edits = TreeEdits(studyFolder, stillSaving = { sessions.hasUnsavedLog(it) })

        assertThrows(TreeEditRefused::class.java) { edits.renameFolder("Y1/Sem1/EE2001", "EE2001 Circuits") }

        sessions.held(course)?.saveNow()
        edits.renameFolder("Y1/Sem1/EE2001", "EE2001 Circuits")
    }

    @Test
    fun `a Revision log holding fields this app doesn't know is left byte for byte and reported`() {
        val logFile = course.resolve(RevisionLogSession.FOLDER).resolve(RevisionLogSession.LOG_FILE)
        Files.createDirectories(logFile.parent)
        val entry =
            """{"id": "e-1", "kind": "mistake", "document": "$TUTO3", "page": "pdf-4", "pageNumber": 4,
              "area": {"left": 0, "top": 0, "right": 10, "bottom": 10},
              "addedAtMs": 1, "dueDate": "2026-10-26", "gapDays": 3"""
        val logs =
            listOf(
                """{"formatVersion": 1, "entries": [$entry, "extraReview": {"answer": "keep me"}}]}""",
                """{"formatVersion": 1, "entries": [$entry}], "extraTopLevel": true}""",
                """{"formatVersion": 1, "entries": [${entry.replace("\"right\"", "\"depth\": 2, \"right\"")}}]}""",
            )
        for (text in logs) {
            Files.write(logFile, text.toByteArray())
            failures.clear()

            val carried = follow(TUTO3, RENAMED)

            assertEquals(0, carried)
            assertTrue(failures.single().second is RevisionLogUnknownFields)
            assertEquals(text, String(Files.readAllBytes(logFile)))
        }
    }

    // The visible files in a log folder other than Snips: the log and any Conflict copy.
    private fun logFilesIn(courseFolder: Path): List<String> =
        Files.list(courseFolder.resolve(RevisionLogSession.FOLDER)).use { files ->
            files
                .map { it.fileName.toString() }
                .filter { !it.startsWith(".") && !it.endsWith(".png") }
                .sorted()
                .toList()
        }
}
