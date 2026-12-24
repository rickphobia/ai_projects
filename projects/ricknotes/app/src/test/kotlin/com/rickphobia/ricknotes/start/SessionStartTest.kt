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
    private var notebook: (String) -> String = { "$it/Study notes.pdf" }
    private var answer: () -> StartAnswer = { StartAnswer.STORED }
    private val waiting = mutableListOf<Runnable>()
    private val happened = mutableListOf<String>()
    private val notes = mutableListOf<Int>()
    private val onItsWay = AtomicBoolean()

    /** As a screen makes it: home and the Tabs each have their own. */
    private fun session() =
        SessionStart(
            receiver = { address },
            steps =
                StartSteps({ notebook(it) }) { _, start ->
                    happened.add("sent $start")
                    answer()
                },
            threads = StartThreads(waiting::add, Runnable::run, onItsWay),
            open = { happened.add("opened $it") },
            show = { note, _ -> notes.add(note) },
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
        notebook = { throw NotebookNotCreated(pdfMade = false, IOException("disk full")) }
        session().start(StartWish(CIRCUIT))
        runAll()
        assertEquals(R.string.start_no_notebook, notes.last())
        answer = { error("a bug") }
        notebook = { "$it/a.pdf" }
        session().start(StartWish(CIRCUIT))
        runAll()
        assertEquals(R.string.start_failed, notes.last())
        assertTrue(session().isReady())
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
