package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.Paper
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.session.Clock
import com.rickphobia.ricknotes.core.session.Scheduled
import com.rickphobia.ricknotes.core.touch.TouchAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class QuestionScrollTest {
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
    private var moves = 0

    private fun scroll(number: Int) = QuestionScroll(pad, number, scrolls).apply { moved = { moves++ } }

    @Test
    fun `a view with no width is skipped`() {
        val id = pad.newQuestion()
        val scroll = scroll(id)
        scroll.by(100f)
        scroll.resize(0, 0)
        scroll.by(100f)
        assertEquals(0f, scrolls[id].topPt)
        assertEquals(0, moves)
    }

    @Test
    fun `a Question the pad doesn't have is skipped`() {
        val scroll = scroll(7)
        scroll.resize(WIDTH_PX, HEIGHT_PX)
        scroll.by(100f)
        assertEquals(0f, scrolls[7].topPt)
        assertEquals(0, moves)
    }

    @Test
    fun `pixels move the Question by points, down for positive, and stop at both ends`() {
        val id = pad.newQuestion()
        val scroll = scroll(id)
        scroll.resize(WIDTH_PX, HEIGHT_PX)
        scroll.by(100f)
        assertEquals(50f, scrolls[id].topPt)
        scroll.by(-40f)
        assertEquals(30f, scrolls[id].topPt)
        scroll.by(-1_000f)
        assertEquals(0f, scrolls[id].topPt)
        scroll.by(100_000f)
        assertEquals(ScratchPad.START_HEIGHT_PT - HEIGHT_PX / 2f, scrolls[id].topPt)
        assertEquals(4, moves)
    }

    @Test
    fun `a pinch keeps the point between the fingers under them, at every zoom`() {
        val id = pad.newQuestion()
        val scroll = scroll(id)
        scroll.resize(WIDTH_PX, HEIGHT_PX)
        scroll.by(200f)
        val between = ScreenPoint(700f, 300f)
        val before = checkNotNull(scroll.page).toPage(between)
        for (zoomChange in listOf(2f, 1.5f, 0.5f)) {
            scroll.pinch(pinchAt(between, zoomChange), zoomLocked = false)
            val now = checkNotNull(scroll.page).toPage(between)
            assertEquals(before.x, now.x, TOLERANCE)
            assertEquals(before.y, now.y, TOLERANCE)
        }
        assertEquals(1.5f, scrolls[id].zoom, TOLERANCE)
        assertTrue(scroll.isWide)
    }

    @Test
    fun `zoomed out the page is centred, and the zoom stops at the page's limits`() {
        val id = pad.newQuestion()
        val scroll = scroll(id)
        scroll.resize(WIDTH_PX, HEIGHT_PX)
        scroll.pinch(pinchAt(ScreenPoint(0f, 0f), 0.1f), zoomLocked = false)
        val page = checkNotNull(scroll.page)
        assertEquals(ZoomLimits.MIN, scrolls[id].zoom)
        assertEquals(WIDTH_PX / 4f, page.left, TOLERANCE)
        assertEquals(0f, page.top, TOLERANCE)
        assertFalse(scroll.isWide)
        scroll.pinch(pinchAt(ScreenPoint(0f, 0f), 100f), zoomLocked = false)
        assertEquals(ZoomLimits.MAX, scrolls[id].zoom)
    }

    @Test
    fun `with the zoom locked a pinch only moves the page`() {
        val id = pad.newQuestion()
        val scroll = scroll(id)
        scroll.resize(WIDTH_PX, HEIGHT_PX)
        scroll.pinch(pinchAt(ScreenPoint(5f, 5f), 2f).copy(moveY = -100f), zoomLocked = true)
        assertEquals(QuestionPlace(topPt = 50f), scrolls[id])
    }

    @Test
    fun `a wide page moves sideways to its edges and keeps its place when the panel gets another width`() {
        val id = pad.newQuestion()
        val scroll = scroll(id)
        scroll.resize(WIDTH_PX, HEIGHT_PX)
        scroll.pinch(pinchAt(ScreenPoint(0f, 0f), 2f), zoomLocked = false)
        scroll.by(down = 0f, right = 400f)
        assertEquals(100f, scrolls[id].leftPt, TOLERANCE)
        scroll.resize(WIDTH_PX / 2, HEIGHT_PX)
        assertEquals(100f, checkNotNull(scroll.page).toPage(ScreenPoint(0f, 0f)).x, TOLERANCE)
        scroll.by(down = 0f, right = 100_000f)
        val right = checkNotNull(scroll.page).toPage(ScreenPoint(WIDTH_PX / 2f, 0f))
        assertEquals(Paper.WIDTH_PT.toFloat(), right.x, TOLERANCE)
        scroll.by(down = 0f, right = -100_000f)
        assertEquals(0f, scrolls[id].leftPt, TOLERANCE)
    }

    private fun pinchAt(
        between: ScreenPoint,
        zoomChange: Float,
    ) = TouchAction.Pinch(between.x, between.y, zoomChange, moveX = 0f, moveY = 0f)

    private companion object {
        const val TOLERANCE = 0.01f

        // Two pixels a point.
        const val WIDTH_PX = Paper.WIDTH_PT * 2
        const val HEIGHT_PX = 600
    }
}
