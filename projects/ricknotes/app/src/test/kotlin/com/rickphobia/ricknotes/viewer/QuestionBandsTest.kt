package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.Paper
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.scratch.AskedLink
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.session.Clock
import com.rickphobia.ricknotes.core.session.Scheduled
import com.rickphobia.ricknotes.core.touch.TouchAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class QuestionBandsTest {
    @get:Rule val temp = TemporaryFolder()
    private val clock =
        object : Clock {
            override fun nowMs() = 1L

            override fun schedule(
                delayMs: Long,
                task: () -> Unit,
            ) = Scheduled {}
        }
    private val pad by lazy { ScratchPad.open(temp.newFile("Week 1.pdf").toPath(), clock) }
    private val scrolls = QuestionScrolls()

    /** A view of a page that answers a question [headPt] tall, two pixels a point. */
    private fun answering(
        headPt: Float,
        place: QuestionPlace = QuestionPlace(),
    ): QuestionBands {
        val id = pad.ask(AskedLink(1000, headPt))
        scrolls[id] = place
        return QuestionBands(pad, id, scrolls).apply { resize(WIDTH_PX, HEIGHT_PX) }
    }

    private fun QuestionBands.ptAt(y: Float) = checkNotNull(pageUnder(ScreenPoint(10f, y))).toPage(at(y)).y

    private fun at(y: Float) = ScreenPoint(10f, y)

    @Test
    fun `without an asked question the working has the whole view`() {
        val bands = QuestionBands(pad, pad.newQuestion(), scrolls).apply { resize(WIDTH_PX, HEIGHT_PX) }
        assertEquals(0f, bands.working.topPx)
        assertEquals(HEIGHT_PX.toFloat(), bands.working.bottomPx)
        for (y in listOf(-5f, 0f, 599f)) assertSame(bands.working, bands.bandAt(at(y)))
        bands.working.by(100f)
        assertTrue(bands.joined)
    }

    @Test
    fun `a short question shows whole and stays while the working scrolls to its end`() {
        val bands = answering(headPt = 100f)
        assertTrue("it opens as one page", bands.joined)
        assertEquals(250f, bands.ptAt(500f), TOLERANCE)
        bands.working.by(300f)
        assertFalse(bands.joined)
        assertEquals("the question", 50f, bands.ptAt(100f), TOLERANCE)
        assertEquals("right below it", 250f, bands.ptAt(200f), TOLERANCE)
        bands.working.by(100_000f)
        assertEquals("the page's end", 100f + ScratchPad.START_HEIGHT_PT, bands.ptAt(600f), TOLERANCE)
        bands.working.by(-100_000f)
        assertTrue(bands.joined)
    }

    @Test
    fun `a question taller than its share scrolls by itself, from its top to its end`() {
        val bands = answering(headPt = 500f)
        val edge = HEIGHT_PX * ASKED_SHARE
        assertEquals(edge, bands.asked.bottomPx)
        assertEquals(0f, bands.ptAt(0f), TOLERANCE)
        assertEquals("the working begins below the question", 500f, bands.ptAt(edge), TOLERANCE)
        bands.asked.by(100f)
        assertEquals(50f, bands.ptAt(0f), TOLERANCE)
        assertEquals("the working stays", 500f, bands.ptAt(edge), TOLERANCE)
        bands.asked.by(100_000f)
        assertEquals("its end, and no working twice", 500f, bands.ptAt(edge - 0.01f), 0.1f)
        assertTrue("from there it goes on as one page", bands.joined)
    }

    @Test
    fun `a place kept by an older app shows the working from its top`() {
        val bands = answering(headPt = 200f, place = QuestionPlace(topPt = 50f))
        assertEquals(200f, bands.ptAt(bands.working.topPx), TOLERANCE)
        bands.working.by(20f)
        assertEquals(210f, bands.ptAt(bands.working.topPx), TOLERANCE)
    }

    @Test
    fun `each zooms by itself about the fingers, and the question never gets smaller than the view`() {
        val bands = answering(headPt = 100f)
        val fingers = at(400f)
        val before = bands.ptAt(400f)
        bands.working.pinch(TouchAction.Pinch(fingers.x, fingers.y, 2f, 0f, 0f), zoomLocked = false)
        assertEquals(before, bands.ptAt(400f), TOLERANCE)
        assertEquals("the question stays", 50f, bands.ptAt(100f), TOLERANCE)
        val working = bands.working.page
        bands.asked.pinch(TouchAction.Pinch(10f, 100f, 2f, 0f, 0f), zoomLocked = false)
        assertEquals(50f, bands.ptAt(100f), TOLERANCE)
        assertEquals(200f, bands.asked.bottomPx)
        assertEquals("the working stays", working, bands.working.page)
        bands.asked.pinch(TouchAction.Pinch(10f, 100f, 0.1f, 0f, 0f), zoomLocked = false)
        val asked = checkNotNull(bands.asked.page)
        assertEquals(2f, asked.pixelsPerPoint, TOLERANCE)
        assertEquals(0f, asked.left, TOLERANCE)
        assertEquals(0f, asked.top, TOLERANCE)
    }

    @Test
    fun `a pinch that would make a long question too small leaves it where it is`() {
        val bands = answering(headPt = 500f)
        bands.asked.by(400f)
        for (zoomChange in listOf(0.8f, 0.5f)) {
            bands.asked.pinch(TouchAction.Pinch(10f, 120f, zoomChange, 0f, 0f), zoomLocked = false)
            assertEquals("at $zoomChange", 200f, bands.ptAt(0f), TOLERANCE)
        }
    }

    @Test
    fun `ink just past the line doesn't show, unless the page goes on there`() {
        val bands = answering(headPt = 500f)
        val below = line(501f)
        assertTrue(bands.shows(bands.working, below))
        bands.asked.by(100_000f)
        assertTrue("one page", bands.shows(bands.asked, below))
        bands.working.by(300f)
        assertFalse("hidden above the working", bands.shows(bands.working, below))
        assertFalse(bands.shows(bands.asked, below))
        assertTrue("half of it shows", bands.shows(bands.asked, line(500.5f)))
        assertTrue(bands.shows(bands.asked, line(450f)))
    }

    private fun line(yPt: Float): Stroke {
        val points = listOf(StrokePoint(100f, yPt, 1f, 0), StrokePoint(200f, yPt, 1f, 10))
        return Stroke(StrokeId("a"), QUESTION_PAGE, Tool.PEN, 0, 1.5f, 1L, points)
    }

    @Test
    fun `a Lasso stays in its band, unless the page goes on in the other`() {
        val bands = answering(headPt = 100f)
        assertEquals(at(50f), bands.keptIn(bands.working, at(50f)))
        bands.working.by(300f)
        assertEquals(at(200f), bands.keptIn(bands.working, at(50f)))
        assertEquals(at(200f), bands.keptIn(bands.asked, at(450f)))
        assertEquals(at(450f), bands.keptIn(bands.working, at(450f)))
    }

    private companion object {
        const val TOLERANCE = 0.02f

        // Two pixels a point.
        const val WIDTH_PX = Paper.WIDTH_PT * 2
        const val HEIGHT_PX = 600
    }
}
