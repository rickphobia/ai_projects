package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.scratch.AiItems
import com.rickphobia.ricknotes.core.scratch.Asks
import com.rickphobia.ricknotes.core.scratch.Lesson
import com.rickphobia.ricknotes.core.scratch.LessonTopic
import com.rickphobia.ricknotes.core.scratch.Lessons
import com.rickphobia.ricknotes.core.scratch.SideTurns
import com.rickphobia.ricknotes.core.scratch.WritingSide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

internal class AiStateTest : AskedStateSetup() {
    private val turns = SideTurns()
    private val pad get() = File(temp.root, "Week 1.pdf.scratch")
    private val asks by lazy {
        Asks(File(temp.root, "Week 1.pdf").toPath(), File(temp.root, "private/you-asked").toPath())
    }

    private fun Opened.ai(busy: () -> Boolean = { penIsBusy }): AiState {
        val pdf = File(temp.root, "Week 1.pdf")
        val source = AiSource(Lessons(pdf.toPath()), asks, AiItems(File(temp.root, "private/ai.json").toPath()))
        return AiState(panel, ReplyShelfState(pdf.path) { _, _ -> }, source, turns, busy) { _, _ -> }
    }

    /** As the panel does every 2 seconds. */
    private suspend fun Opened.look(ai: AiState) = ai.look(state.look())

    private fun teach(id: Long) = put("lessons/$id.md")

    private fun put(
        name: String,
        text: String = "Z = R",
    ) = File(pad, name).apply { parentFile?.mkdirs() }.writeText(text)

    @Test
    fun `a Lesson turns to the page and a question to the pad, on a page of its own`() =
        open {
            panel.toggleAi()
            val ai = ai()
            look(ai)
            assertEquals(WritingSide.PAGE, panel.side)
            arrive(FIRST)
            look(ai)
            assertEquals(WritingSide.SCRATCH_PAD, panel.side)
            assertEquals(FIRST, askedOn(panel.selected))
            teach(SECOND)
            look(ai)
            assertEquals(WritingSide.PAGE, panel.side)
        }

    @Test
    fun `in the middle of an answer it stays, with a dot, until the next send`() =
        open {
            panel.toggleAi()
            panel.open()
            val ai = ai()
            look(ai)
            pad.write(panel.selected)
            turns.wrote()
            teach(FIRST)
            put("replies/1-1.md")
            look(ai)
            assertEquals(WritingSide.SCRATCH_PAD, panel.side)
            assertEquals(setOf(WritingSide.PAGE), ai.dots)
            turns.sent()
            teach(SECOND)
            look(ai)
            assertEquals(WritingSide.PAGE, panel.side)
        }

    @Test
    fun `nothing opens or turns while a stroke waits for its page in either Pane, but at a later look`() =
        open {
            panel.toggleAi()
            val ai = ai(pen::keepsWhatShows)
            look(ai)
            holdsStroke = true
            arrive(FIRST)
            look(ai)
            assertEquals(WritingSide.PAGE to null, panel.side to askedOn(1))
            holdsStroke = false
            look(ai)
            assertEquals(WritingSide.SCRATCH_PAD to FIRST, panel.side to askedOn(1))
        }

    @Test
    fun `it turns only once the pen has been away for 2 seconds, and not if it wrote`() =
        open {
            var now = 0L
            val pen = PenNearby { now }
            panel.toggleAi()
            val ai = ai(pen::isBusy)
            look(ai)
            pen.seen(isDown = false)
            arrive(FIRST)
            now = PenNearby.LIFTED_FOR_MS - 1
            look(ai)
            assertEquals(WritingSide.PAGE, panel.side)
            now = PenNearby.LIFTED_FOR_MS
            look(ai)
            assertEquals(WritingSide.SCRATCH_PAD, panel.side)
            teach(SECOND)
            pen.seen(isDown = true)
            turns.wrote()
            look(ai)
            now *= 2
            pen.seen(isDown = false)
            now *= 2
            look(ai)
            assertEquals(WritingSide.SCRATCH_PAD, panel.side)
            assertEquals(setOf(WritingSide.PAGE), ai.dots)
        }

    @Test
    fun `a Reply turns nothing, and leads to its Question while that is there`() =
        open {
            panel.toggleAi()
            val ai = ai()
            look(ai)
            pad.write(1)
            put("replies/1-1.md")
            put("replies/7-1.md")
            look(ai)
            assertEquals(WritingSide.PAGE, panel.side)
            assertEquals(emptySet<WritingSide>(), ai.dots)
            val replies = checkNotNull(ai.seen).items.mapNotNull { it.reply }
            assertEquals(mapOf(1 to true, 7 to false), replies.associate { it.questionId to ai.hasQuestion(it) })
        }

    @Test
    fun `what was there before, or is over a day old, turns nothing`() =
        open {
            teach(FIRST)
            panel.toggleAi()
            panel.open()
            val ai = ai()
            look(ai)
            teach(NOW - DAY_MS)
            look(ai)
            assertEquals(WritingSide.SCRATCH_PAD, panel.side)
        }

    @Test
    fun `with the panel off nothing is listed and nothing turns`() =
        open {
            val ai = ai()
            teach(FIRST)
            arrive(SECOND)
            look(ai)
            assertNull(ai.seen)
            assertFalse(panel.expanded)
        }

    @Test
    fun `what was read stays read after a restart`() {
        teachBoth()
        open {
            panel.toggleAi()
            val ai = ai()
            look(ai)
            assertEquals(2, ai.seen?.unread?.size)
            ai.passed(setOf("$FIRST"))
            assertEquals(setOf("$SECOND"), ai.seen?.unread)
            look(ai)
        }
        open {
            panel.toggleAi()
            val ai = ai()
            look(ai)
            assertTrue(ai.seen?.unread == setOf("$SECOND"))
            assertEquals(1, ai.seen?.opensAt)
        }
    }

    @Test
    fun `a look tells of a Lesson that arrived, once`() =
        open {
            panel.toggleAi()
            val ai = ai()
            assertFalse(ai.look(null))
            teach(FIRST)
            assertTrue(ai.look(null))
            put("replies/1-1.md")
            assertFalse("a Reply is no reason to go on", ai.look(null))
        }

    @Test
    fun `an own question shows once its picture is there, or late without one, and turns nothing`() =
        open {
            panel.toggleAi()
            panel.open()
            val ai = ai()
            look(ai)
            put("sent/ask-$NOW.json", ASK_MARKER)
            look(ai)
            assertEquals(emptyList<String>(), ai.seen?.items?.map { it.key })
            assertEquals("the next box starts after it all the same", NOW, ai.seen?.latestMs)
            asks.keep(NOW, byteArrayOf(1))
            put("sent/1-$FIRST.json", ASK_MARKER)
            assertFalse(ai.look(null))
            assertEquals(listOf("ask-$FIRST", "ask-$NOW"), ai.seen?.items?.map { it.key })
            assertEquals(emptySet<String>(), ai.seen?.unread)
            assertEquals(NOW, ai.seen?.latestMs)
            assertEquals(WritingSide.SCRATCH_PAD, panel.side)
        }

    @Test
    fun `what comes while the list still has to scroll to something new doesn't lose that`() =
        open {
            teach(FIRST - 1)
            panel.toggleAi()
            val ai = ai()
            look(ai)
            assertEquals("it opens there", null, ai.bringing)
            teach(FIRST)
            look(ai)
            assertEquals("$FIRST", ai.bringing)
            teach(SECOND)
            look(ai)
            assertEquals("the older one first", "$FIRST", ai.bringing)
        }

    @Test
    fun `further up in the list only an own question is scrolled to`() =
        open {
            teach(FIRST)
            panel.toggleAi()
            val ai = ai()
            look(ai)
            val before = ai.seen?.items.orEmpty()
            teach(SECOND)
            look(ai)
            val lesson = ai.seen?.items.orEmpty()
            assertEquals("New shows instead", null, itemToBring(before, lesson, atEnd = false))
            assertEquals("$SECOND", itemToBring(before, lesson, atEnd = true))
            asks.keep(NOW, byteArrayOf(1))
            put("sent/ask-$NOW.json", ASK_MARKER)
            look(ai)
            val asked = ai.seen?.items.orEmpty()
            assertEquals("ask-$NOW", itemToBring(lesson, asked, atEnd = false))
            assertEquals("not again", null, itemToBring(asked, asked, atEnd = false))
            assertTrue("the Lesson passed over stays unread", "$SECOND" in ai.seen?.unread.orEmpty())
        }

    @Test
    fun `an own question is not scrolled to when the panel opens, nor when its picture comes later`() =
        open {
            put("sent/ask-$FIRST.json", ASK_MARKER)
            panel.toggleAi()
            val ai = ai()
            look(ai)
            assertEquals(listOf("ask-$FIRST"), ai.seen?.items?.map { it.key })
            assertNull("there when it opened", ai.bringing)
            val without = ai.seen?.items.orEmpty()
            asks.keep(FIRST, byteArrayOf(1))
            look(ai)
            val with = ai.seen?.items.orEmpty()
            assertFalse("it has its picture now", without == with)
            assertNull(itemToBring(without, with, atEnd = false))
            assertNull(ai.bringing)
        }

    @Test
    fun `a topic arriving after its Lesson was read shows in seen and stays read`() =
        open {
            teach(FIRST)
            panel.toggleAi()
            panel.open()
            val ai = ai()
            look(ai)
            ai.passed(setOf("$FIRST"))
            assertEquals(emptySet<String>(), ai.seen?.unread)
            assertNull(ai.singleLesson()?.topic)
            put("lessons/$FIRST.json", """{"topic":{"number":"7.1","at":1,"of":6}}""")
            assertFalse(ai.look(null))
            assertEquals(LessonTopic("7.1", 1, 6), ai.singleLesson()?.topic)
            assertEquals(emptySet<String>(), ai.seen?.unread)
            assertEquals(WritingSide.SCRATCH_PAD, panel.side)
        }

    private fun teachBoth() {
        teach(FIRST)
        teach(SECOND)
    }

    private fun AiState.singleLesson(): Lesson? {
        val items = seen?.items ?: return null
        return items.single().content as? Lesson
    }

    private companion object {
        const val ASK_MARKER = """{"kind":"ask","pageNumber":3}"""
        const val DAY_MS = 24 * 60 * 60 * 1000L
    }
}
