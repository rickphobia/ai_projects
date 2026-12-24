package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.Base64

class NewItemsPollTest {
    @get:Rule val temp = TemporaryFolder()
    private val address = checkNotNull(ReceiverAddress.parse("https://example.test"))
    private val pdf by lazy { temp.newFile("Tutorial 3.pdf").toPath() }
    private val root by lazy { temp.newFolder("private") }
    private val received by lazy { ReceivedItems(root.toPath(), pdf) }
    private val sinces = mutableListOf<Long?>()
    private val log = mutableListOf<String>()
    private val png = pngBytes()
    private val coded = Base64.getEncoder().encodeToString(png)

    private fun ask(
        status: Int = 200,
        body: () -> String,
    ): Boolean {
        val get =
            NewItemsGet { _, document, since ->
                assertEquals("y1s1/circuit/Tutorial 3.pdf", document)
                sinces.add(since)
                ReceiverAnswer(status, body().encodeToByteArray())
            }
        return NewItemsPoll("y1s1/circuit/Tutorial 3.pdf", received, get, log::add).ask(address)
    }

    @Test
    fun `it tells which taps the receiver takes, and that an older one takes none of the new`() {
        val told = mutableListOf<Set<String>>()
        val bodies =
            listOf(""","can":["stop","rest","back"]""", "", ""","can":"stop"""", ""","can":[1,"rest",null]""")
        for (can in bodies) {
            val get =
                NewItemsGet {
                    _,
                    _,
                    _,
                    ->
                    ReceiverAnswer(200, """{"v":1,"next":7,"items":[]$can}""".encodeToByteArray())
                }
            assertTrue(can, NewItemsPoll("n.pdf", received, get, log::add, told::add).ask(address))
        }
        val silent = NewItemsGet { _, _, _ -> ReceiverAnswer(500, ByteArray(0)) }
        NewItemsPoll("n.pdf", received, silent, log::add, told::add).ask(address)
        assertEquals("a failed request says nothing about it", 4, told.size)
        assertEquals(listOf(setOf("stop", "rest", "back"), emptySet(), emptySet()), told.take(3))
        assertTrue("rest" in told[3])
    }

    private fun asked(id: String) = """{"kind":"asked","id":"$id","text":"Find V.","png":"$coded"}"""

    private fun seen() = AskedQuestions(pdf, received.asked).look().map { it.id }

    @Test
    fun `what comes is kept, and the next request goes on from there`() {
        val reply = """{"kind":"reply","id":"2-1","questionId":2,"text":"Right."}"""
        assertTrue(ask { """{"v":1,"next":7,"items":[${asked("1000")},$reply],"later":true}""" })
        assertTrue(ask { """{"v":1,"next":8,"items":[${asked("2000")}]}""" })
        assertEquals(listOf(null, 7L), sinces)
        assertEquals(8L, received.cursor())
        assertEquals(listOf(1000L, 2000L), seen())
        assertEquals(
            "2-1.md",
            received.replies
                .toFile()
                .list()
                .orEmpty()
                .single(),
        )
    }

    @Test
    fun `a Lesson by the receiver and by the sync is one, and its files stay as they are`() {
        assertTrue(ask { """{"v":1,"next":7,"items":[{"kind":"lesson","id":"1000","text":"Z = R","png":"$coded"}]}""" })
        val lessons = Lessons(pdf, received.lessons)
        assertEquals(listOf(1000L to "Z = R"), lessons.look().map { it.id to it.words })
        val folder = temp.newFolder("Tutorial 3.pdf.scratch", "lessons")
        val half = File(folder, "1000.png").apply { writeBytes(png.copyOf(png.size / 2)) }
        File(folder, "1000.md").writeText("Z = R")
        File(folder, "1000 (conflict).md").writeText("x")
        assertEquals(
            png.size.toLong(),
            lessons
                .look()
                .single()
                .picture
                ?.bytes,
        )
        half.writeBytes(png)
        assertEquals(
            half.toPath(),
            lessons
                .look()
                .single()
                .picture
                ?.path,
        )
        assertEquals(listOf("1000 (conflict).md", "1000.md", "1000.png"), folder.list().orEmpty().sorted())
    }

    @Test
    fun `a cursor of nothing stored yet, or of a time in ms, goes back as it came`() {
        assertTrue(ask { """{"v":1,"next":0,"items":[]}""" })
        assertTrue(ask { """{"v":1,"next":1797950000000,"items":[]}""" })
        assertTrue(ask { """{"v":1,"next":1797950000001,"items":[]}""" })
        assertEquals(listOf(null, 0L, 1_797_950_000_000), sinces)
    }

    @Test
    fun `the cursor stays when the items can't be stored, so they are asked for again`() {
        ask { """{"v":1,"next":7,"items":[]}""" }
        // A file where the folder should go stands for a full disk or a kill in between.
        val inTheWay = received.asked.toFile().apply { writeText("x") }
        assertFalse(ask { """{"v":1,"next":8,"items":[${asked("1000")}]}""" })
        assertEquals(7L, received.cursor())
        inTheWay.delete()
        assertTrue(ask { """{"v":1,"next":8,"items":[${asked("1000")}]}""" })
        assertEquals(listOf(null, 7L, 7L), sinces)
        assertEquals(listOf(1000L), seen())
    }

    @Test
    fun `a bad item never holds up the rest and can't leave its folder`() {
        val bad =
            listOf(
                asked("../../1000"),
                asked("01"),
                """{"kind":"lesson","id":"2-1","text":"x"}""",
                """{"kind":"asked","id":"5","png":"%%"}""",
                """{"kind":"asked","id":"6"}""",
                """{"kind":"other","id":"7","text":"x"}""",
                """{"kind":"asked","id":8,"text":["x"]}""",
                "3",
            )
        assertTrue(ask { """{"v":1,"next":7,"items":[${(bad + asked("1000")).joinToString()}]}""" })
        assertEquals(listOf(1000L), seen())
        assertEquals(
            listOf("private", "Tutorial 3.pdf").sorted(),
            temp.root
                .list()
                .orEmpty()
                .sorted(),
        )
        assertEquals(bad.size, log.count { "passed over" in it })
    }

    @Test
    fun `an answer that isn't the contract's changes nothing`() {
        val bodies = listOf("", "<html>", "[]", """{"v":2,"next":1,"items":[]}""", """{"v":1,"next":-1,"items":[]}""")
        for (body in bodies) assertFalse(body, ask { body })
        assertFalse(ask(status = 404) { """{"v":1,"next":7,"items":[]}""" })
        assertNull(received.cursor())
    }

    @Test
    fun `a dead receiver is logged once, without its address`() {
        val poll = NewItemsPoll("a.pdf", received, { _, _, _ -> throw IOException("example.test refused") }, log::add)
        repeat(3) { assertFalse(poll.ask(address)) }
        assertEquals(listOf("receiver: IOException, new items wait for the sync"), log)
    }

    @Test
    fun `a receiver that doesn't answer is asked less and less`() {
        val pace = PollPace()
        assertEquals(listOf(6L, 12L, 24L, 48L, 60L, 60L), List(6) { pace.next(answered = false) / 1000 })
        assertEquals(3_000L, pace.next(answered = true))
        assertEquals(6_000L, pace.next(answered = false))
    }

    @Test
    fun `a path with spaces, brackets and a dash is encoded`() {
        val url = address.newItemsUrl("y1s1/circuit/Ch 3 – Thévenin (1)+2 & [a].pdf", 12)
        val path = "y1s1%2Fcircuit%2FCh%203%20%E2%80%93%20Th%C3%A9venin%20%281%29%2B2%20%26%20%5Ba%5D.pdf"
        assertEquals("https://example.test/new?document=$path&since=12", url)
        assertEquals("https://example.test/new?document=a.pdf", address.newItemsUrl("a.pdf", null))
    }

    @Test
    fun `a leftover of an interrupted write is no question`() {
        ask { """{"v":1,"next":7,"items":[${asked("1000")}]}""" }
        File(received.asked.toFile(), ".2000.png.tmp").writeBytes(png)
        assertEquals(listOf(1000L), seen())
    }

    /** What the receiver said, in order: the Replies, the states, and whether the items were kept by then. */
    private inner class Heard : HearsReceiver {
        val all = mutableListOf<Any?>()

        override fun coming(
            replies: Map<Int, Int>,
            sends: Map<TapKey, TapState>?,
        ) {
            all += replies to received.cursor()
        }

        override fun answered(sends: Map<TapKey, TapState>?) {
            all += sends to received.cursor()
        }

        override fun silent() {
            all += "silent"
        }
    }

    private fun hear(
        status: Int = 200,
        body: String,
    ) = Heard().also { heard ->
        val get = NewItemsGet { _, _, _ -> ReceiverAnswer(status, body.encodeToByteArray()) }
        NewItemsPoll("a.pdf", received, get, log::add).ask(address, heard)
    }

    @Test
    fun `how the Sends stand comes round the items, and an odd entry holds nothing up`() {
        val replies = """{"kind":"reply","id":"2-1","text":"a"},{"kind":"reply","id":"2-2","text":"b"}"""
        val sends =
            """{"kind":"done","timestamp":5,"questionId":2,"state":"working","since":9},""" +
                """{"kind":"next","timestamp":6,"state":"no_chat"},{"kind":"ask","timestamp":7,"state":"new"},""" +
                """{"kind":"ask"},3"""
        val states =
            mapOf(
                TapKey("done", 5) to TapState.WORKING,
                TapKey("next", 6) to TapState.NO_CHAT,
                TapKey("ask", 7) to TapState.RECEIVED,
            )
        val heard = hear(body = """{"v":1,"next":7,"items":[$replies],"sends":[$sends]}""")
        assertEquals(listOf(mapOf(2 to 2) to null, states to 7L), heard.all)
    }

    @Test
    fun `an older receiver tells no states, and one that gives no answer is silent`() {
        for (sends in listOf("", ""","sends":null""", ""","sends":"soon"""")) {
            val heard = hear(body = """{"v":1,"next":7,"items":[]$sends}""")
            assertEquals(null to 7L, heard.all.last())
        }
        assertEquals(listOf<Any?>("silent"), hear(status = 500, body = "").all)
        assertEquals(listOf<Any?>("silent"), hear(body = "x").all)
    }
}
