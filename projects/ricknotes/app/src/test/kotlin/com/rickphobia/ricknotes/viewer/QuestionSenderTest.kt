package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.scratch.InstantSend
import com.rickphobia.ricknotes.core.scratch.Question
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import com.rickphobia.ricknotes.core.scratch.SendPost
import com.rickphobia.ricknotes.core.session.Clock
import com.rickphobia.ricknotes.core.session.Scheduled
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.net.SocketTimeoutException

class QuestionSenderTest {
    @get:Rule val temp = TemporaryFolder()

    private val pdf by lazy { temp.newFile("Tutorial 3.pdf") }
    private val sentFolder by lazy { temp.root.resolve("Tutorial 3.pdf.scratch/sent") }
    private val notes = mutableListOf<String>()
    private val posted = mutableListOf<String>()
    private val drawn = mutableListOf<Question>()

    // Null when the Question is too tall to draw.
    private var picture: ByteArray? = byteArrayOf(1)

    // The send thread's work, run when the test says so.
    private val waiting = ArrayDeque<Runnable>()

    // Saves run at once, so a Send's marker is written before send() returns.
    private object AtOnce : Clock {
        override fun nowMs() = 1_000L

        override fun schedule(
            delayMs: Long,
            task: () -> Unit,
        ): Scheduled {
            if (delayMs == 0L) task()
            return Scheduled {}
        }
    }

    private val pad by lazy {
        ScratchPad.open(pdf.toPath(), AtOnce).apply { add(newQuestion(), stroke("working")) }
    }

    private fun stroke(id: String) =
        Stroke(StrokeId(id), PageId.ofPdfPage(0), Tool.PEN, -1, 2f, 1L, listOf(StrokePoint(10f, 20f, 0.5f, 0)))

    private fun markers() = sentFolder.list().orEmpty().toList()

    private fun sender(
        receiver: String,
        post: SendPost,
    ): QuestionSender {
        val route =
            ReceiverAddress.parse(receiver)?.let { address ->
                InstantRoute(address, InstantSend(post) {}, waiting::add) { question ->
                    drawn.add(question)
                    picture
                }
            }
        val text = { id: Int, args: Array<Any> -> (listOf(NAMES.getValue(id)) + args).joinToString(" ") }
        return QuestionSender("circuit/Tutorial 3.pdf", route, text) { note, _ -> notes.add(note) }
    }

    private fun send(
        choice: ScratchSend,
        receiver: String = "https://example.test",
        answer: () -> Int,
    ) {
        val post =
            SendPost { _, body ->
                assertEquals("the marker is written before the request", 1, markers().size)
                posted.add(body.decodeToString())
                answer()
            }
        sender(receiver, post).send(pad, 1, choice)
    }

    @Test
    fun `the marker comes first, then one request`() {
        send(ScratchSend.FAIRLY_SURE) { 200 }
        assertEquals(listOf("1-1000.json"), markers())
        assertEquals(emptyList<String>(), posted)
        assertEquals(listOf("sending 1 done 75%"), notes)
        waiting.removeFirst().run()
        assertTrue(waiting.isEmpty())
        assertTrue("\"timestamp\":1000" in posted.single() && "\"confidence\":75" in posted.single())
        assertEquals(listOf("sending 1 done 75%", "sent 1 done 75%"), notes)
    }

    @Test
    fun `the picture is of the Question as it was at the tap`() {
        val atTap = pad.question(1)
        send(ScratchSend.STUCK) { 200 }
        pad.add(1, stroke("next"))
        waiting.removeFirst().run()
        assertEquals(listOf(atTap), drawn)
    }

    @Test
    fun `unreachable, refused or late leaves exactly the marker and the note`() {
        val answers =
            listOf<() -> Int>({ throw IOException("refused") }, { 500 }, { throw SocketTimeoutException("late") })
        for (answer in answers) {
            sentFolder.deleteRecursively()
            notes.clear()
            posted.clear()
            // A new pad each time: the same Question sent again at once is a double tap.
            val again = ScratchPad.open(pdf.toPath(), AtOnce)
            if (again.ids.isEmpty()) again.add(again.newQuestion(), stroke("working"))
            sender("https://example.test") { _, body ->
                posted.add(body.decodeToString())
                answer()
            }.send(again, 1, ScratchSend.STUCK)
            waiting.removeFirst().run()
            assertEquals(1, posted.size)
            assertTrue(waiting.isEmpty())
            assertEquals(listOf("1-1000.json"), markers())
            assertEquals(listOf("sending 1 stuck", "by sync 1 stuck"), notes)
        }
    }

    @Test
    fun `a page that is too big isn't sent and the note says so`() {
        for (tooBig in listOf(null, ByteArray(InstantSend.MAX_BODY_BYTES))) {
            sentFolder.deleteRecursively()
            notes.clear()
            picture = tooBig
            val again = ScratchPad.open(pdf.toPath(), AtOnce).apply { add(newQuestion(), stroke("working")) }
            sender("https://example.test") { _, _ -> error("asked") }.send(again, again.ids.last(), ScratchSend.STUCK)
            waiting.removeFirst().run()
            assertEquals(1, markers().size)
            assertEquals("too big", notes.last().substringBefore(" ${again.ids.last()}"))
        }
    }

    @Test
    fun `no address means no request and the note as before`() {
        send(ScratchSend.SURE, receiver = "") { error("asked") }
        assertTrue(waiting.isEmpty())
        assertEquals(1, markers().size)
        assertEquals(listOf("sent 1 done 100%"), notes)
    }

    @Test
    fun `a failed marker sends nothing`() {
        sentFolder.parentFile!!.mkdirs()
        assertTrue(sentFolder.createNewFile())
        sender("https://example.test") { _, _ -> error("asked") }.send(pad, 1, ScratchSend.STUCK)
        assertTrue(waiting.isEmpty())
        assertEquals(listOf("marker failed 1"), notes)
    }

    private companion object {
        val NAMES =
            mapOf(
                R.string.scratch_done to "done",
                R.string.scratch_stuck to "stuck",
                R.string.scratch_sending to "sending",
                R.string.scratch_sent to "sent",
                R.string.scratch_sent_by_sync to "by sync",
                R.string.scratch_sent_by_sync_too_big to "too big",
                R.string.scratch_marker_failed to "marker failed",
            )
    }
}
