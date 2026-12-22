package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import com.rickphobia.ricknotes.core.scratch.SendMarkerFailed
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.io.IOException
import javax.xml.parsers.DocumentBuilderFactory

class ScratchSendNoteTest {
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

    private fun note(
        choice: ScratchSend,
        error: Throwable? = null,
    ) = sendNote(3, choice, error, ::text)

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

    @Test
    fun `the note names the Question, the button and the Confidence`() {
        assertEquals("Sent · Q3 Done 75%", note(ScratchSend.FAIRLY_SURE))
        assertEquals("Sent · Q3 Done", note(ScratchSend.SKIP))
        assertEquals("Sent · Q3 Stuck", note(ScratchSend.STUCK))
    }

    @Test
    fun `a failed marker is told apart from a failed save`() {
        val full = IOException("disk full")
        assertEquals("Save failed. Couldn’t send Q3.", note(ScratchSend.SURE, full))
        assertEquals(
            "Q3 is saved, but couldn’t be sent. Try again.",
            note(ScratchSend.SURE, SendMarkerFailed(3, full)),
        )
    }
}
