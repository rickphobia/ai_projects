package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.scratch.ScratchStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.io.File

/** Ink written without a pause is saved while it is written, on a page and in the scratch pad alike. */
@RunWith(Parameterized::class)
class SaveWhileWritingTest(
    private val place: String,
) {
    @get:Rule val temp = TemporaryFolder()
    private val pdf by lazy { temp.newFile("Tutorial 3.pdf").toPath() }
    private val clock = FakeClock()
    private var failures = 0
    private var onFailure = {}
    private val listener =
        object : SaveListener {
            override fun saveFailed(error: InkSaveFailed) {
                failures++
                onFailure()
            }
        }
    private val writer by lazy { if (place == PAGE) PageWriter() else ScratchWriter() }

    private interface Writer {
        val session: SavingSession

        /** The hidden file a save writes first: a folder in its place makes every save fail. */
        val temporary: File

        fun write(stroke: Stroke)

        fun saved(): List<Stroke>
    }

    private inner class PageWriter : Writer {
        override val session = DocumentSession.open(pdf, 1, clock, listener)
        override val temporary = temp.root.resolve(".Tutorial 3.pdf.ink.json.tmp")

        override fun write(stroke: Stroke) = session.addStroke(stroke)

        override fun saved() = DocumentSession.open(pdf, 1, FakeClock()).strokes
    }

    private inner class ScratchWriter : Writer {
        override val session = ScratchPad.open(pdf, clock, listener)
        private val question = session.newQuestion()
        override val temporary = temp.root.resolve("Tutorial 3.pdf.scratch/.$question.json.tmp")

        override fun write(stroke: Stroke) = session.add(question, stroke)

        override fun saved() =
            ScratchStore(pdf)
                .questions()
                .singleOrNull()
                ?.strokes
                .orEmpty()
    }

    // Each stroke's ID is the time it was written, so the age of what isn't saved can be read back.
    private fun writeNow() {
        val now = clock.nowMs()
        val points = listOf(StrokePoint(10f, 20f, 0.5f, 0))
        writer.write(Stroke(StrokeId("$now"), PageId.ofPdfPage(0), Tool.PEN, -1, 2f, now, points))
    }

    private fun writeFor(
        ms: Long,
        check: () -> Unit = {},
    ) = repeat((ms / STROKE_EVERY_MS).toInt()) {
        writeNow()
        clock.advance(STROKE_EVERY_MS)
        check()
    }

    @Test
    fun `60 seconds of writing without a pause never leaves a stroke unsaved for more than 10 seconds`() {
        var written = 0
        var saves = 0
        var lastSaved = 0
        writeFor(60_000) {
            written++
            val saved = writer.saved().size
            if (saved != lastSaved) saves++
            lastSaved = saved
            val oldestUnsaved = saved * STROKE_EVERY_MS
            val age = if (saved == written) 0 else clock.nowMs() - oldestUnsaved
            assertTrue("a stroke was unsaved for $age ms at ${clock.nowMs()}", age <= LONGEST_WAIT_MS)
        }
        // Saving after every stroke would pass the check above but send the sync app far more files.
        assertTrue("$saves saves in 60 s", saves in 5..6)
    }

    @Test
    fun `one stroke is saved 2 seconds later, and nothing more is written after it`() {
        writeNow()
        clock.advance(SAVE_DELAY_MS - 1)
        assertTrue(writer.saved().isEmpty())
        clock.advance(1)
        assertEquals(1, writer.saved().size)
        assertEquals(SaveStatus.SAVED, writer.session.status)

        val file = temp.root.walk().single { it.isFile && it.name.endsWith("json") }
        assertTrue(file.delete())
        clock.advance(60_000)
        writer.session.saveNow()
        assertFalse("saved again with nothing changed", file.exists())
    }

    @Test
    fun `the longest wait starts again after each save`() {
        writeFor(9_000)
        writer.session.saveNow()
        val before = writer.saved().size
        writeFor(9_000)
        assertEquals(before, writer.saved().size)
        writeFor(1_000)
        assertEquals(before + 20, writer.saved().size)
    }

    @Test
    fun `a failed save is tried again every 5 seconds, no sooner and no later while writing goes on`() {
        assertTrue(writer.temporary.mkdirs())
        writeNow()
        clock.advance(SAVE_DELAY_MS)
        assertEquals(1, failures)

        writeFor(RETRY_DELAY_MS * 4)

        assertEquals(5, failures)
        assertEquals(SaveStatus.FAILED, writer.session.status)

        assertTrue(writer.temporary.delete())
        writeFor(RETRY_DELAY_MS)
        assertTrue(writer.saved().isNotEmpty())
        // Back to the usual timing: the strokes since are saved after a pause.
        clock.advance(SAVE_DELAY_MS)
        assertEquals(1 + 50, writer.saved().size)
        assertEquals(SaveStatus.SAVED, writer.session.status)
    }

    @Test
    fun `a stroke written while a save fails neither hides the failure nor brings the retry forward`() {
        assertTrue(writer.temporary.mkdirs())
        onFailure = { writeNow() }
        writeNow()
        clock.advance(SAVE_DELAY_MS)
        assertEquals(SaveStatus.FAILED, writer.session.status)

        clock.advance(RETRY_DELAY_MS - 1)
        assertEquals(1, failures)
        clock.advance(1)
        assertEquals(2, failures)
    }

    companion object {
        private const val PAGE = "page"
        private const val STROKE_EVERY_MS = 500L
        private const val LONGEST_WAIT_MS = 10_000L
        private const val SAVE_DELAY_MS = 2_000L
        private const val RETRY_DELAY_MS = 5_000L

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun places() = listOf(PAGE, "scratch pad")
    }
}
