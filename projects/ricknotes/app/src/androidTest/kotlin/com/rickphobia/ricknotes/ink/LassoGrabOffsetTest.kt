@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.ink

import android.view.MotionEvent
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.session.InkLanding
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.session.boundsOf

/**
 * Verifies with the real [LassoTool] that when ink too wide for the second page is grabbed off its
 * middle and dragged there, the preview and dropped ink both keep the grabbed spot under the pen.
 */
internal class LassoGrabOffsetTest : PenPageTest() {
    fun testGrabbedSpotStaysUnderPenWhenInkShrinksForSecondPage() {
        val pdf = documentFile()
        ink = DocumentInk.open(pdf, pageCount = 2)
        show { InkLayer(ink, { listOf(FIRST, SECOND) }, scrolled, InkInput({ penMode }, gestures)) }

        // Wide enough that SECOND (300 pt wide) shrinks it to ~0.5x, tall enough to grab off-middle vertically.
        window.send(MotionEvent.ACTION_DOWN, pen(10f, 20f))
        window.send(MotionEvent.ACTION_MOVE, pen(590f, 20f))
        window.send(MotionEvent.ACTION_MOVE, pen(590f, 180f))
        window.send(MotionEvent.ACTION_UP, pen(10f, 180f))
        waitUntil { snapshotStrokes().isNotEmpty() }
        val before = checkNotNull(boundsOf(snapshotStrokes()))

        penMode = PenMode.Lasso
        window.sendFast(
            listOf(
                pen(0f, 0f),
                pen(599f, 0f),
                pen(599f, 240f),
                pen(0f, 240f),
            ),
        )

        val grab = ScreenPoint(300f, 170f)
        val drop = ScreenPoint(150f, SECOND.top + 200f)
        val grabFractionY = (grab.y - before.top) / (before.bottom - before.top)
        val expectedScale = InkLanding.fitScale(before, SECOND.widthPt, SECOND.heightPt)
        assertTrue("expected shrink for second page: $expectedScale", expectedScale < 0.7f)

        window.send(MotionEvent.ACTION_DOWN, pen(grab.x, grab.y))
        window.send(MotionEvent.ACTION_MOVE, pen(drop.x, drop.y))
        var preview: PageRect? = null
        instrumentation.runOnMainSync {
            val selection = ink.lasso.selection
            val landing = selection?.landing
            preview = landing?.applyTo(before)
        }
        window.send(MotionEvent.ACTION_UP, pen(drop.x, drop.y))

        val after = checkNotNull(boundsOf(snapshotStrokes()))
        val shown = checkNotNull(preview) { "expected preview landing before lift" }
        assertEquals("preview matches drop top", shown.top, after.top, TOLERANCE_PX)
        assertEquals("preview matches drop bottom", shown.bottom, after.bottom, TOLERANCE_PX)

        val targetY = SECOND.toPage(drop).y
        val grabbedSpotY = after.top + (after.bottom - after.top) * grabFractionY
        assertEquals("grabbed spot stays under pen", targetY, grabbedSpotY, TOLERANCE_PX)

        instrumentation.runOnMainSync(ink::close)
        waitUntil { !InkSessions.isOpen(pdf) }
    }

    private fun snapshotStrokes(): List<Stroke> {
        var strokes = emptyList<Stroke>()
        instrumentation.runOnMainSync { strokes = ink.snapshot().strokes }
        return strokes
    }

    private companion object {
        val FIRST = PagePlacement(PageId.ofPdfPage(0), 0f, 0f, 1f, widthPt = 600f, heightPt = 250f)
        val SECOND = PagePlacement(PageId.ofPdfPage(1), 0f, 270f, 1f, widthPt = 300f, heightPt = 400f)
    }
}
