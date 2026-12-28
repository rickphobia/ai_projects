package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.session.FakeClock
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ItemAskTest {
    @get:Rule val temp = TemporaryFolder()
    private val pdf by lazy { temp.newFile("Notes.pdf").toPath() }
    private val clock = FakeClock().apply { advance(1_000) }
    private val sent by lazy { temp.root.resolve("Notes.pdf.scratch/sent") }
    private val pictures by lazy { temp.root.resolve("private/you-asked").toPath() }
    private val receivedDir by lazy { temp.root.resolve("private/received").toPath() }
    private val address = checkNotNull(ReceiverAddress.parse("https://example.test"))

    private fun open() = ScratchPad.open(pdf, clock)

    @Test
    fun `marker and POST body match contract for lesson, reply and ask`() {
        val cases =
            listOf(
                Triple(ItemAbout(ItemAbout.LESSON, "9001"), 1000L, """{"kind":"lesson","id":"9001"}"""),
                Triple(ItemAbout(ItemAbout.REPLY, "3-2"), 2000L, """{"kind":"reply","id":"3-2"}"""),
                Triple(ItemAbout(ItemAbout.ASK, "1500"), 3000L, """{"kind":"ask","id":"1500"}"""),
            )
        val pad = open()
        val bodies = mutableListOf<String>()
        val sends =
            InstantSend({ _, body ->
                bodies.add(body.decodeToString())
                200
            }) {}
        val box = PageRect(10f, 20f, 110f, 80f)
        for ((index, case) in cases.withIndex()) {
            val (about, ts, aboutJson) = case
            val ask = ItemAsk(about, box, widthPt = 400f, heightPt = 300f)
            var result: SentItemAsk? = null
            pad.askItem(ask, ts) { result = it.getOrThrow() }
            clock.advance(0)
            val expectedMarker =
                """{"kind":"ask","timestamp":$ts,"about":$aboutJson,""" +
                    """"boxPt":[10.0,20.0,110.0,80.0],"pageSizePt":[400.0,300.0],"circled":true}"""
            val marker = File(sent, "ask-$ts.json").readText()
            assertEquals(expectedMarker, marker)
            assertFalse("questionId" in marker)
            assertFalse("pageId" in marker)
            assertFalse("pageNumber" in marker)
            assertFalse("document" in marker)
            assertFalse("png" in marker)

            val delivery = sends.deliver(address, "Notes.pdf", checkNotNull(result)) { byteArrayOf(1, 2, 3) }
            assertEquals(Delivery.DELIVERED, delivery)
            val expectedBody =
                """{"v":1,"document":"Notes.pdf","kind":"ask","timestamp":$ts,"about":$aboutJson,""" +
                    """"boxPt":[10.0,20.0,110.0,80.0],"pageSizePt":[400.0,300.0],"circled":true,"png":"AQID"}"""
            val body = bodies[index]
            assertEquals(expectedBody, body)
            assertFalse("questionId" in body)
            assertFalse("pageId" in body)
            assertFalse("pageNumber" in body)
        }
    }

    @Test
    fun `Asks reads markers with about, without about, and with an unknown kind`() {
        sent.mkdirs()
        File(sent, "ask-1000.json").writeText(
            """{"kind":"ask","timestamp":1000,"pageId":"page-1","pageNumber":2,""" +
                """"boxPt":[1.0,2.0,10.0,20.0],"pageSizePt":[400.0,600.0],"circled":true}""",
        )
        File(sent, "ask-1001.json").writeText(
            """{"kind":"ask","timestamp":1001,"about":{"kind":"lesson","id":"500"},""" +
                """"boxPt":[1.0,2.0,10.0,20.0],"pageSizePt":[400.0,300.0],"circled":true}""",
        )
        File(sent, "ask-1002.json").writeText(
            """{"kind":"ask","timestamp":1002,"about":{"kind":"reply","id":"3-1"},""" +
                """"boxPt":[1.0,2.0,10.0,20.0],"pageSizePt":[400.0,300.0],"circled":true}""",
        )
        File(sent, "ask-1003.json").writeText(
            """{"kind":"ask","timestamp":1003,"about":{"kind":"future_item","id":"abc"},""" +
                """"boxPt":[1.0,2.0,10.0,20.0],"pageSizePt":[400.0,300.0],"circled":true}""",
        )
        File(sent, "1-1004.json").writeText("""{"questionId":1,"heightPt":842.0,"timestamp":1004,"kind":"ask"}""")

        val found = Asks(pdf, pictures).look()
        assertEquals(
            listOf(
                Ask(1000, null, 2, null, null, about = null),
                Ask(1001, null, null, null, null, about = ItemAbout("lesson", "500")),
                Ask(1002, null, null, null, null, about = ItemAbout("reply", "3-1")),
                Ask(1003, null, null, null, null, about = ItemAbout("future_item", "abc")),
                Ask(1004, 1, null, null, null, about = null),
            ),
            found,
        )
    }

    @Test
    fun `two item Asks within a second both send with unique timestamps and Next names the latest`() {
        val pad = open()
        val ask = ItemAsk(ItemAbout(ItemAbout.LESSON, "1"), PageRect(0f, 0f, 20f, 20f), 100f, 100f)
        pad.askItem(ask, 1000L) {}
        clock.advance(200)
        pad.askItem(ask, 1200L) {}
        pad.askItem(ask, 1200L) {}
        var after: Long? = null
        pad.signal(NEXT, null, GoOn.DIRECTLY) { after = it.getOrThrow().after }
        clock.advance(0)
        assertEquals(
            listOf("ask-1000.json", "ask-1200.json", "ask-1201.json", "next-1202.json"),
            sent.list().orEmpty().sorted(),
        )
        assertEquals(1201L, after)
    }

    @Test
    fun `AwaitedAnswers keeps about on WaitingLine across restarts and clears it when a Lesson arrives`() {
        val received = ReceivedItems(receivedDir, pdf)
        val first = AwaitedAnswers(pdf, received, { 1_000L })
        val about = ItemAbout(ItemAbout.REPLY, "3-1")
        val sentAsk = SentItemAsk(ItemAsk(about, PageRect(0f, 0f, 20f, 20f), 100f, 100f), 1_000L)
        first.tapped(Awaited.of(sentAsk, SendWay.SENT))
        first.look()
        assertEquals(about, first.line()?.about)
        assertNull(first.line()?.pageNumber)
        assertNull(first.line()?.questionId)

        val reloaded = AwaitedAnswers(pdf, received, { 1_500L })
        reloaded.look()
        assertEquals(about, reloaded.line()?.about)

        val lessonsDir =
            pdf.parent
                .resolve("Notes.pdf.scratch/lessons")
                .toFile()
                .apply { mkdirs() }
        File(lessonsDir, "2000.md").writeText("Here is why.")
        reloaded.look()
        assertNull(reloaded.line())
    }

    @Test
    fun `AwaitedAnswers reads waiting records with unknown about kind`() {
        val received = ReceivedItems(receivedDir, pdf)
        received.waitingRecord.parent
            .toFile()
            .mkdirs()
        received.waitingRecord.toFile().writeText(
            """[{"kind":"ask","timestamp":1000,"questionId":null,"pageNumber":null,"way":"SENT",""" +
                """"about":{"kind":"diagram","id":"77"}}]""",
        )
        val answers = AwaitedAnswers(pdf, received, { 1_100L })
        answers.look()
        assertEquals(ItemAbout("diagram", "77"), answers.line()?.about)
        assertTrue(answers.line()?.says == Waiting.SENT)
    }
}
