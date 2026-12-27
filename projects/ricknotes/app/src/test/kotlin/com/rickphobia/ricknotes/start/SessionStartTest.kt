package com.rickphobia.ricknotes.start

import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.scratch.Start
import com.rickphobia.ricknotes.core.scratch.StartAnswer
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import com.rickphobia.ricknotes.core.studyfolder.CourseFolders
import com.rickphobia.ricknotes.core.studyfolder.NotebookNotCreated
import com.rickphobia.ricknotes.core.studyfolder.TreeNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

class SessionStartTest {
    private var address = ReceiverAddress.parse("https://example.test")
    private var notebook: (String, String?) -> String = { course, _ -> "$course/Study notes.pdf" }
    private var answer: () -> StartAnswer = { StartAnswer.STORED }
    private val waiting = mutableListOf<Runnable>()
    private val happened = mutableListOf<String>()
    private val notes = mutableListOf<Int>()
    private val noteObjects = mutableListOf<StartNote>()
    private val wantedSeen = mutableListOf<Pair<String, String?>>()
    private val onItsWay = AtomicBoolean()

    /** As a screen makes it: home and the Tabs each have their own. */
    private fun session() =
        SessionStart(
            receiver = { address },
            steps =
                StartSteps({ course, wanted ->
                    wantedSeen.add(course to wanted)
                    notebook(course, wanted)
                }) { _, start ->
                    happened.add("sent $start")
                    answer()
                },
            threads = StartThreads(waiting::add, Runnable::run, onItsWay),
            open = { happened.add("opened $it") },
            show = { note, _ ->
                notes.add(note.words)
                noteObjects.add(note)
            },
            log = { _, _ -> },
        )

    private fun runAll() {
        while (waiting.isNotEmpty()) waiting.removeAt(0).run()
    }

    @Test
    fun `the Notebook opens first and the Start names it, its course and what was picked`() {
        session().start(StartWish(CIRCUIT, "$CIRCUIT/week1"))
        runAll()
        val start = Start("$CIRCUIT/Study notes.pdf", CIRCUIT, "$CIRCUIT/week1")
        assertEquals(listOf("opened $CIRCUIT/Study notes.pdf", "sent $start"), happened)
        assertEquals(listOf(R.string.start_sending, R.string.start_sent), notes)
    }

    @Test
    fun `a double tap is one Start, also from the next screen`() {
        session().start(StartWish(CIRCUIT))
        session().start(StartWish(CIRCUIT))
        assertFalse(session().isReady())
        runAll()
        assertEquals(2, happened.size)
        assertTrue(session().isReady())
    }

    @Test
    fun `each answer has its note`() {
        val expected =
            mapOf(
                StartAnswer.STORED to R.string.start_sent,
                StartAnswer.REFUSED to R.string.start_refused,
                StartAnswer.NOT_REACHED to R.string.start_not_reached,
                StartAnswer.NO_ANSWER to R.string.start_no_answer,
            )
        for ((given, note) in expected) {
            answer = { given }
            session().start(StartWish(CIRCUIT))
            runAll()
            assertEquals(note, notes.last())
        }
    }

    @Test
    fun `without an address nothing opens and nothing is made`() {
        address = null
        assertFalse(session().isReady())
        session().start(StartWish(CIRCUIT))
        runAll()
        assertEquals(listOf(R.string.start_no_receiver), notes)
        assertTrue(happened.isEmpty())
    }

    @Test
    fun `without a Notebook nothing is sent, and the next tap works`() {
        notebook = { _, _ -> throw NotebookNotCreated(pdfMade = false, IOException("disk full")) }
        session().start(StartWish(CIRCUIT))
        runAll()
        assertEquals(R.string.start_no_notebook, notes.last())
        answer = { error("a bug") }
        notebook = { course, _ -> "$course/a.pdf" }
        session().start(StartWish(CIRCUIT))
        runAll()
        assertEquals(R.string.start_failed, notes.last())
        assertTrue(session().isReady())
    }

    @Test
    fun `wanted is passed to notebook lookup and sent note names opened only when it differs`() {
        val tutorial = "$CIRCUIT/Tutorial 3.pdf"
        notebook = { _, wanted -> wanted ?: "$CIRCUIT/Study notes.pdf" }

        session().start(StartWish(CIRCUIT), StartTarget(wanted = tutorial, named = tutorial))
        runAll()
        assertEquals(CIRCUIT to tutorial, wantedSeen.last())
        assertEquals(StartNote(R.string.start_sent), noteObjects.last())

        notebook = { course, _ -> "$course/Study notes.pdf" }
        session().start(StartWish("y1s1/calc"), StartTarget(wanted = null, named = tutorial))
        runAll()
        assertEquals("y1s1/calc" to null, wantedSeen.last())
        assertEquals(StartNote(R.string.start_sent_in, name = "Study notes"), noteObjects.last())

        answer = { StartAnswer.NOT_REACHED }
        session().start(StartWish("y1s1/calc"), StartTarget(wanted = null, named = tutorial))
        runAll()
        assertEquals(StartNote(R.string.start_not_reached), noteObjects.last())
    }

    @Test
    fun `new Study notes matches Study notes and names Study notes (2)`() {
        notebook = { course, _ -> "$course/Study notes.pdf" }
        session().start(StartWish(CIRCUIT), StartTarget(named = "Study notes.pdf"))
        runAll()
        assertEquals(StartNote(R.string.start_sent), noteObjects.last())

        notebook = { course, _ -> "$course/Study notes (2).pdf" }
        session().start(StartWish(CIRCUIT), StartTarget(named = "Study notes.pdf"))
        runAll()
        assertEquals(StartNote(R.string.start_sent_in, name = "Study notes (2)"), noteObjects.last())
    }

    @Test
    fun `the courses to pick from are the Course folders, marked ones too`() {
        fun folder(
            path: String,
            vararg children: TreeNode,
        ) = TreeNode.Folder(path.substringAfterLast('/'), path, children.toList())
        val tree =
            folder(
                "",
                folder("Calc", folder("Calc/week1")),
                folder("y1s1", folder(CIRCUIT, folder("$CIRCUIT/week1")), folder("y1s1/other")),
            )
        val courses = CourseFolders().mark("Calc").unmark("y1s1/other")
        assertEquals(listOf("Calc", CIRCUIT), tree.courseFolders(courses).map { it.path })
    }

    private companion object {
        const val CIRCUIT = "y1s1/circuit"
    }
}
