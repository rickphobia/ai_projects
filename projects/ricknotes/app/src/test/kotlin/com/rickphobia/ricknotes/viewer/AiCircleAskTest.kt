package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.scratch.ItemAbout
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import com.rickphobia.ricknotes.core.scratch.TapKey
import com.rickphobia.ricknotes.core.scratch.Waiting
import com.rickphobia.ricknotes.core.scratch.WaitingLine
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.session.Scheduled
import com.rickphobia.ricknotes.rest.ReceiverKinds
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

internal class AiCircleAskTest : AskedStateSetup() {
    @After
    fun clearKinds() {
        ReceiverKinds.known = null
    }

    @Test
    fun `pickAiItem selects the item holding most of the loop box`() {
        val items =
            listOf(
                VisibleAiItem("900", ItemAbout(ItemAbout.LESSON, "900"), topPx = 0, heightPx = 200),
                VisibleAiItem("3-1", ItemAbout(ItemAbout.REPLY, "3-1"), topPx = 200, heightPx = 200),
                VisibleAiItem("ask-1", ItemAbout(ItemAbout.ASK, "1"), topPx = 400, heightPx = 200),
            )
        // 60 px in 900, 140 px in 3-1 -> reply wins.
        val overTwo = PageRect(20f, 140f, 180f, 340f)
        assertEquals("3-1", pickAiItem(overTwo, items, viewportWidth = 400f, viewportHeight = 600f)?.key)
        // Exact tie: 50 px in 900, 50 px in 3-1 -> earlier item wins.
        val tie = PageRect(20f, 150f, 180f, 250f)
        assertEquals("900", pickAiItem(tie, items, viewportWidth = 400f, viewportHeight = 600f)?.key)
        // Empty space below items -> null.
        val below = PageRect(20f, 650f, 180f, 750f)
        assertNull(pickAiItem(below, items, viewportWidth = 400f, viewportHeight = 900f))
        // Clipped past viewport bottom -> counts only visible area.
        val clipped = PageRect(20f, 180f, 180f, 500f)
        assertEquals("900", pickAiItem(clipped, items, viewportWidth = 400f, viewportHeight = 205f)?.key)
    }

    @Test
    fun `screenLoopBox rejects empty and slips under minPx`() {
        assertNull(screenLoopBox(emptyList(), minPx = 10f))
        assertNull(screenLoopBox(listOf(PagePoint(10f, 10f), PagePoint(19.9f, 50f)), minPx = 10f))
        assertNull(screenLoopBox(listOf(PagePoint(10f, 10f), PagePoint(50f, 19.9f)), minPx = 10f))
        assertEquals(
            PageRect(10f, 10f, 20f, 20f),
            screenLoopBox(listOf(PagePoint(10f, 10f), PagePoint(20f, 20f)), minPx = 10f),
        )
    }

    @Test
    fun `mapBoxToPicture scales onto a picture shown smaller and cuts to its edges`() {
        // 1200x900 image drawn at 400x300 starting at y=50 (3x scale).
        val shown = PageRect(0f, 50f, 400f, 350f)
        val loop = PageRect(100f, 100f, 200f, 250f)
        assertEquals(
            PageRect(300f, 150f, 600f, 600f),
            mapBoxToPicture(loop, shown, imageWidth = 1200, imageHeight = 900),
        )
        // Loop extends above and right of the picture -> cut to picture bounds.
        val overhanging = PageRect(350f, 10f, 450f, 100f)
        assertEquals(
            PageRect(1050f, 0f, 1200f, 150f),
            mapBoxToPicture(overhanging, shown, imageWidth = 1200, imageHeight = 900),
        )
        // Loop only over the heading above the picture -> null.
        val headingOnly = PageRect(20f, 0f, 200f, 40f)
        assertNull(mapBoxToPicture(headingOnly, shown, imageWidth = 1200, imageHeight = 900))
    }

    @Test
    fun `circleProblem returns the three distinct messages and allows when circle is known`() {
        ReceiverKinds.known = null
        assertEquals(R.string.ask_item_no_receiver, circleProblem(hasReceiver = false))
        assertEquals(R.string.ask_item_no_answer, circleProblem(hasReceiver = true))
        ReceiverKinds.known = setOf("stop", "rest", "back")
        assertEquals(R.string.ask_item_unknown, circleProblem(hasReceiver = true))
        ReceiverKinds.known = setOf("stop", "circle")
        assertNull(circleProblem(hasReceiver = true))
    }

    @Test
    fun `without circle capability nothing is written or sent`() =
        open {
            val sentDir = File(temp.root, "Week 1.pdf.scratch/sent")
            val told = mutableListOf<Int>()
            var sentCalls = 0
            var prepareCalls = 0
            var cancelCalls = 0
            val circleAsk = CircleAsk(log = {}, later = { _, _ -> Scheduled {} }, nowMs = { NOW })
            val hit = VisibleAiItem("900", ItemAbout(ItemAbout.LESSON, "900"), topPx = 0, heightPx = 200)
            val loop = listOf(PagePoint(10f, 10f), PagePoint(80f, 80f))
            val cases = listOf(false to null, true to null, true to setOf("stop", "rest"))
            for ((hasReceiver, known) in cases) {
                ReceiverKinds.known = known
                val env = AiCircleEnv(circleAsk, hasReceiver, { pad }, { _, _, _, _ -> sentCalls++ }, told::add)
                circleAsk.toggle()
                circleAsk.down(AskTarget.Item("", ItemAbout("", "")), loop.first())
                finishItemCircle(
                    env,
                    hit,
                    loop,
                    cancel = {
                        cancelCalls++
                        circleAsk.cancel()
                    },
                ) {
                    prepareCalls++
                    { sentCalls++ }
                }
                assertTrue("circling stays on after blocked item circle", circleAsk.isActive)
                assertFalse("no Undo window opens", circleAsk.isPending)
                circleAsk.turnOff()
            }
            val expected = listOf(R.string.ask_item_no_receiver, R.string.ask_item_no_answer, R.string.ask_item_unknown)
            assertEquals(expected, told)
            assertEquals(3, cancelCalls)
            assertEquals(0, prepareCalls)
            assertEquals(0, sentCalls)
            assertTrue(sentDir.list().isNullOrEmpty())
        }

    @Test
    fun `waiting line names item Asks for all three kinds and unknown, never page 0`() {
        val text: (Int, Array<Any>) -> String = { id, args ->
            when (id) {
                R.string.ask_about_lesson -> "lesson"
                R.string.ask_about_reply -> "reply on Q${args[0]}"
                R.string.ask_about_ask -> "your own question"
                R.string.ask_about_other -> "item"
                R.string.waiting_ask -> "Ask on ${args[0]}"
                R.string.waiting_sent -> "${args[0]} sent"
                else -> "page ${args[0]}"
            }
        }
        val cases =
            listOf(
                ItemAbout(ItemAbout.LESSON, "900") to "Ask on lesson sent",
                ItemAbout(ItemAbout.REPLY, "3-1") to "Ask on reply on Q3 sent",
                ItemAbout(ItemAbout.ASK, "1500") to "Ask on your own question sent",
                ItemAbout("future", "9") to "Ask on item sent",
            )
        for ((about, expected) in cases) {
            val line = WaitingLine(TapKey(ScratchSend.ASK.kind, 1_000L), null, null, Waiting.SENT, 0, 0, about)
            assertEquals(expected, line.words(text))
        }
    }
}
