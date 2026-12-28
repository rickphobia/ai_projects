@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.ink

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.MotionEvent
import com.rickphobia.ricknotes.core.ink.InkTool
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.core.ink.Picture
import com.rickphobia.ricknotes.core.ink.PictureFrame
import com.rickphobia.ricknotes.core.ink.PictureId
import com.rickphobia.ricknotes.core.ink.PictureSpot
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.touch.TouchAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.io.File

/**
 * Cross-page Lasso moves on two pages of different size: drag across and undo, drag back,
 * edge scrolling while still (stopping at lift), Move chip (including with the source page off
 * screen), finger-tap and pen cancellations, loop/resize pinning, and Pictures inside the loop.
 */
internal class LassoMoveTest : PenPageTest() {
    fun testDragAcrossPagesAndUndo() =
        onTwoPages { _, _ ->
            val before = writeAndSelect()
            drag(200f, STROKE_Y, 200f, SECOND_Y)

            val moved = strokes().single()
            assertEquals("same ID", before.id, moved.id)
            assertEquals("moved to second page", SECOND.pageId, moved.pageId)
            assertEquals("stays selected on new page", SECOND.pageId, selectionPage())

            instrumentation.runOnMainSync { ink.undo() }
            val undone = strokes().single()
            assertEquals("same ID after undo", before.id, undone.id)
            assertEquals("back on first page", FIRST.pageId, undone.pageId)
        }

    fun testDragBackToOwnPage() =
        onTwoPages { _, _ ->
            val before = writeAndSelect()
            window.send(MotionEvent.ACTION_DOWN, pen(200f, STROKE_Y))
            window.send(MotionEvent.ACTION_MOVE, pen(200f, SECOND_Y))
            window.send(MotionEvent.ACTION_MOVE, pen(250f, STROKE_Y + 40f))
            window.send(MotionEvent.ACTION_UP, pen(250f, STROKE_Y + 40f))

            val after = strokes().single()
            assertEquals("back on own page", FIRST.pageId, after.pageId)
            assertEquals("moved right", before.points.first().x + 50f, after.points.first().x, TOLERANCE_PX)
            assertEquals("moved down", before.points.first().y + 40f, after.points.first().y, TOLERANCE_PX)
        }

    fun testHeldAtEdgeScrollsWhileStillAndStopsAtLift() =
        onTwoPages { nav, _ ->
            writeAndSelect()
            val edgeY = activity.window.decorView.height - EDGE_INSET_PX
            window.send(MotionEvent.ACTION_DOWN, pen(200f, STROKE_Y))
            window.send(MotionEvent.ACTION_MOVE, pen(200f, edgeY))
            SystemClock.sleep(HOLD_MS)

            assertTrue("scrolled while held still: ${nav.nudges}", nav.nudges > 0)
            assertTrue("scrolled forward: ${nav.totalDy}", nav.totalDy > 0f)

            window.send(MotionEvent.ACTION_UP, pen(200f, edgeY))
            val atLift = nav.nudges
            SystemClock.sleep(AFTER_LIFT_MS)
            assertEquals("stopped scrolling at lift", atLift, nav.nudges)
        }

    fun testMoveThenPenDownOnAnotherPage() =
        onTwoPages { _, _ ->
            writeAndSelect()
            instrumentation.runOnMainSync { ink.lasso.placing = true }

            window.send(MotionEvent.ACTION_DOWN, pen(200f, SECOND_Y))
            window.send(MotionEvent.ACTION_UP, pen(200f, SECOND_Y))

            assertEquals("moved to second page", SECOND.pageId, strokes().single().pageId)
            assertEquals("stays selected on new page", SECOND.pageId, selectionPage())
            assertFalse("Move turns off after drop", isPlacing())
        }

    fun testMoveWithSourcePageNoLongerInPlacements() =
        onTwoPages { _, setShown ->
            writeAndSelect()
            instrumentation.runOnMainSync {
                ink.lasso.placing = true
                setShown(listOf(SECOND))
            }

            window.send(MotionEvent.ACTION_DOWN, pen(200f, SECOND_Y))
            window.send(MotionEvent.ACTION_UP, pen(200f, SECOND_Y))

            assertEquals("moved with source page gone", SECOND.pageId, strokes().single().pageId)
            assertEquals("selected on new page", SECOND.pageId, selectionPage())
            assertFalse("Move turns off", isPlacing())
        }

    fun testMoveCancelledByFingerTap() =
        onTwoPages { _, _ ->
            writeAndSelect()
            instrumentation.runOnMainSync { ink.lasso.placing = true }
            SystemClock.sleep(PEN_GONE_MS)

            val tap = Touch(0, MotionEvent.TOOL_TYPE_FINGER, 500f, SECOND_Y)
            window.send(MotionEvent.ACTION_DOWN, tap)
            window.send(MotionEvent.ACTION_UP, tap)

            assertNull("selection cleared", selectionPage())
            assertFalse("Move turned off", isPlacing())
        }

    fun testCancelledPenPutsBackAndRestoresMove() =
        onTwoPages { _, _ ->
            val before = writeAndSelect()
            window.send(MotionEvent.ACTION_DOWN, pen(200f, STROKE_Y))
            window.send(MotionEvent.ACTION_MOVE, pen(200f, SECOND_Y))
            window.send(MotionEvent.ACTION_CANCEL, pen(200f, SECOND_Y), flags = MotionEvent.FLAG_CANCELED)
            val stayed = strokes().single()
            assertEquals("normal cancel stays on first page", FIRST.pageId, stayed.pageId)
            assertEquals("original spot kept", before.points.first().y, stayed.points.first().y, TOLERANCE_PX)

            instrumentation.runOnMainSync { ink.lasso.placing = true }
            window.send(MotionEvent.ACTION_DOWN, pen(200f, SECOND_Y))
            window.send(MotionEvent.ACTION_CANCEL, pen(200f, SECOND_Y), flags = MotionEvent.FLAG_CANCELED)
            assertEquals("Move cancel stays on first page", FIRST.pageId, strokes().single().pageId)
            assertTrue("Move is on again after cancel", isPlacing())
        }

    fun testLoopAndResizeStayOnTheirPageAndDoNotScroll() =
        onTwoPages { nav, _ ->
            val edgeY = activity.window.decorView.height - EDGE_INSET_PX
            penMode = PenMode.Lasso
            window.send(MotionEvent.ACTION_DOWN, pen(50f, 250f))
            window.send(MotionEvent.ACTION_MOVE, pen(50f, edgeY))
            SystemClock.sleep(HOLD_MS)
            window.send(MotionEvent.ACTION_UP, pen(50f, edgeY))
            assertEquals("loop never edge scrolls", 0, nav.nudges)

            penMode = PenMode.Draw(InkTool.Pen(PenColour.BLACK))
            writeAndSelect()
            val cornerX = 300f + SELECTION_MARGIN_PT
            val cornerY = STROKE_Y + SELECTION_MARGIN_PT
            window.send(MotionEvent.ACTION_DOWN, pen(cornerX, cornerY))
            window.send(MotionEvent.ACTION_MOVE, pen(cornerX, edgeY))
            SystemClock.sleep(HOLD_MS)
            window.send(MotionEvent.ACTION_UP, pen(cornerX, edgeY))

            assertEquals("resize never edge scrolls", 0, nav.nudges)
            assertEquals("resize stays on first page", FIRST.pageId, strokes().single().pageId)
        }

    fun testPictureInsideLoopGoesAlong() =
        onTwoPages { _, _ ->
            val picture = placePictureOnFirst()
            val stroke = writeAndSelect()
            assertTrue("Picture selected with loop", picture.id in selectionPictures())

            drag(200f, STROKE_Y, 200f, SECOND_Y)

            val movedStroke = strokes().single()
            val movedPicture = pictures().single()
            assertEquals(stroke.id, movedStroke.id)
            assertEquals(SECOND.pageId, movedStroke.pageId)
            assertEquals(picture.id, movedPicture.id)
            assertEquals(SECOND.pageId, movedPicture.pageId)

            instrumentation.runOnMainSync { ink.undo() }
            assertEquals(FIRST.pageId, strokes().single().pageId)
            assertEquals(FIRST.pageId, pictures().single().pageId)
        }

    private fun onTwoPages(check: (MovingNavigation, (List<PagePlacement>) -> Unit) -> Unit) {
        val pdf = documentFile()
        ink = DocumentInk.open(pdf, pageCount = 2)
        var shown = listOf(FIRST, SECOND)
        val nav = MovingNavigation { dy -> shown = shown.map { it.copy(top = it.top - dy) } }
        show { InkLayer(ink, { shown }, nav, InkInput({ penMode }, gestures)) }
        check(nav) { shown = it }
        instrumentation.runOnMainSync(ink::close)
        waitUntil { !InkSessions.isOpen(pdf) }
    }

    private fun writeAndSelect(): Stroke {
        window.send(MotionEvent.ACTION_DOWN, pen(100f, STROKE_Y))
        window.send(MotionEvent.ACTION_MOVE, pen(200f, STROKE_Y))
        window.send(MotionEvent.ACTION_UP, pen(300f, STROKE_Y))
        waitUntil { strokes().isNotEmpty() }
        val written = strokes().single()
        penMode = PenMode.Lasso
        window.sendFast(
            listOf(
                pen(80f, 100f),
                pen(320f, 100f),
                pen(320f, 200f),
                pen(80f, 200f),
            ),
        )
        return written
    }

    private fun placePictureOnFirst(): Picture {
        val file = File(activity.cacheDir, "dot.png")
        val bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return runBlocking(Dispatchers.Main) {
            ink.place(file, "png", PictureSpot(FIRST.pageId, PictureFrame(120f, 120f, 80f, 60f)))
        }
    }

    private fun drag(
        fromX: Float,
        fromY: Float,
        toX: Float,
        toY: Float,
    ) {
        window.send(MotionEvent.ACTION_DOWN, pen(fromX, fromY))
        window.send(MotionEvent.ACTION_MOVE, pen(toX, toY))
        window.send(MotionEvent.ACTION_UP, pen(toX, toY))
    }

    private fun strokes(): List<Stroke> {
        var result = emptyList<Stroke>()
        instrumentation.runOnMainSync { result = ink.snapshot().strokes }
        return result
    }

    private fun pictures(): List<Picture> {
        var result = emptyList<Picture>()
        instrumentation.runOnMainSync { result = ink.snapshot().pictures }
        return result
    }

    private fun selectionPage(): PageId? {
        var result: PageId? = null
        instrumentation.runOnMainSync { result = ink.lasso.selection?.pageId }
        return result
    }

    private fun selectionPictures(): Set<PictureId> {
        var result = emptySet<PictureId>()
        instrumentation.runOnMainSync {
            val selected = ink.lasso.selection
            result = selected?.pictures.orEmpty()
        }
        return result
    }

    private fun isPlacing(): Boolean {
        var result = false
        instrumentation.runOnMainSync { result = ink.lasso.placing }
        return result
    }

    private class MovingNavigation(
        private val shift: (Float) -> Unit,
    ) : TouchNavigation {
        @Volatile
        var nudges = 0
            private set

        @Volatile
        var totalDy = 0f
            private set

        override fun stop() = Unit

        override fun scroll(action: TouchAction.Scroll) = Unit

        override fun pinch(action: TouchAction.Pinch) = Unit

        override fun scrollEnd() = Unit

        override fun nudge(dy: Float) {
            nudges++
            totalDy += dy
            shift(dy)
        }
    }

    private companion object {
        val FIRST = PagePlacement(PageId.ofPdfPage(0), 0f, 0f, 1f, widthPt = 600f, heightPt = 400f)
        val SECOND = PagePlacement(PageId.ofPdfPage(1), 0f, 420f, 1f, widthPt = 400f, heightPt = 300f)
        const val STROKE_Y = 150f
        const val SECOND_Y = 550f
        const val EDGE_INSET_PX = 8f
        const val HOLD_MS = 250L
        const val AFTER_LIFT_MS = 150L
        const val PEN_GONE_MS = 700L
    }
}
