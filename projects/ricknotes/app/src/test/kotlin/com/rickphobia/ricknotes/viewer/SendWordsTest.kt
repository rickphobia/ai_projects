package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.scratch.NEXT
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import com.rickphobia.ricknotes.core.scratch.TapKey
import com.rickphobia.ricknotes.core.scratch.Waiting
import com.rickphobia.ricknotes.core.scratch.WaitingLine
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class SendWordsTest {
    // The real strings, by the names their IDs have in R.
    private val strings: Map<Int, String> by lazy {
        val file = File("src/main/res/values/scratch.xml")
        val nodes =
            DocumentBuilderFactory
                .newInstance()
                .newDocumentBuilder()
                .parse(file)
                .getElementsByTagName("string")
        (0 until nodes.length).associate { index ->
            val node = nodes.item(index)
            val name = node.attributes.getNamedItem("name").nodeValue
            R.string::class.java.getField(name).getInt(null) to node.textContent
        }
    }

    @Suppress("SpreadOperator")
    private fun text(
        id: Int,
        args: Array<Any>,
    ) = strings.getValue(id).format(*args)

    @Test
    fun `Done offers each Confidence then Skip`() {
        val offered =
            confidenceLabels.map { (choice, label) ->
                choice to
                    text(label, listOfNotNull(choice.confidence).toTypedArray())
            }
        val expected =
            listOf(
                ScratchSend.GUESS to "Guess 25%",
                ScratchSend.UNSURE to "Unsure 50%",
                ScratchSend.FAIRLY_SURE to "Fairly sure 75%",
                ScratchSend.SURE to "Sure 100%",
                ScratchSend.SKIP to "Skip",
            )
        assertEquals(expected, offered)
    }

    private fun words(
        says: Waiting,
        minutes: Long = 0,
        kind: String = "done",
        questionId: Int? = 3,
    ) = WaitingLine(TapKey(kind, 1), questionId, 12.takeIf { questionId == null && kind == "ask" }, says, minutes, 0)
        .words(::text)

    @Test
    fun `a Start in plain words`() {
        val lines =
            mapOf(
                Waiting.SENT to "Start sent · waiting for your study chat",
                Waiting.WORKING to "Start sent · your study chat is working on it",
                Waiting.NO_CHAT to "Start sent, but no study chat opened. Tap Start again",
            )
        for ((says, line) in lines) assertEquals(line, words(says, kind = "start", questionId = null))
    }

    @Test
    fun `each line in plain words`() {
        val lines =
            mapOf(
                Waiting.NOT_SENT to "Q3 couldn’t be sent. Try again",
                Waiting.SENDING to "Sending Q3 …",
                Waiting.UNREACHABLE to "Q3 sent · can’t reach your computer now",
                Waiting.NO_CHAT to "Q3 sent. No study chat is open: open one or tap Start",
                Waiting.NO_REPLY to "No reply to Q3 after 0 min. Look in your study chat",
                Waiting.WORKING to "Q3 sent · your study chat is working on it",
                Waiting.BY_SYNC to
                    "Couldn’t reach your computer. Q3 goes by the folder sync",
                Waiting.TOO_BIG to "Q3 is a big page, so it goes by the folder sync",
                Waiting.SAVED to "Q3 saved · it goes with the folder sync",
                Waiting.SENT to "Q3 sent · waiting for your study chat",
            )
        assertEquals(lines, Waiting.entries.associateWith { words(it) })
    }

    @Test
    fun `the time shows from one minute on, once`() {
        assertEquals("Q3 sent · your study chat is working on it · 1 min", words(Waiting.WORKING, 1))
        assertEquals("No reply to Q3 after 10 min. Look in your study chat", words(Waiting.NO_REPLY, 10))
    }

    @Test
    fun `a Next and an Ask have names of their own`() {
        assertEquals("Next sent · waiting for your study chat", words(Waiting.SENT, kind = NEXT, questionId = null))
        assertEquals("Sending Ask on Q3 …", words(Waiting.SENDING, kind = "ask"))
        assertEquals("Sending Ask on page 12 …", words(Waiting.SENDING, kind = "ask", questionId = null))
    }
}
