@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.ink

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.mutableStateListOf
import androidx.ink.authoring.InProgressStrokeId
import androidx.ink.authoring.InProgressStrokesFinishedListener
import androidx.ink.authoring.InProgressStrokesView
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.touch.FingerGestures
import androidx.ink.strokes.Stroke as InkStroke

/**
 * The points kept at pen-up are those Jetpack Ink hands back later, to the last digit. CI runs this only at night,
 * so run this on the emulator with every Jetpack Ink update.
 */
internal class PenInputsTest : PenPageTest() {
    private data class Sample(
        val x: Float,
        val y: Float,
        val pressure: Float,
        val atMs: Long,
    )

    private val curve =
        listOf(Sample(300f, 500f, 0f, 0)) +
            (1..60).map { Sample(300f + it * 7.3f, 500f + (it % 9) * 11.7f, (it % 13) / 10f, it * 4L) }

    // What a real pen sends too: samples at one place, at one time, and both, and a lift where the last move was.
    private val repeats =
        listOf(
            Sample(300f, 500f, 0.5f, 0),
            Sample(300f, 500f, 0.5f, 0),
            Sample(300f, 500f, 0.6f, 4),
            Sample(310f, 500f, 0.6f, 4),
            Sample(310f, 500f, 0.7f, 4),
            Sample(310f, 500f, 0.7f, 4),
            Sample(350f, 520f, 0.8f, 9),
            Sample(350f, 520f, 0.8f, 9),
            Sample(350f, 520f, 0.8f, 9),
        )

    fun testDocumentKeepsWhatInkHandsBack() {
        ink = DocumentInk.open(documentFile(), pageCount = 1)
        val page = pageAt(left = 37.3f, top = -211.7f, pixelsPerPoint = 2.37f)
        show { InkLayer(ink, { listOf(page) }, scrolled, InkInput({ penMode }, FingerGestures())) }
        assertKeepsWhatInkHandsBack { ink.snapshot().strokes.map { it.points } }
        instrumentation.runOnMainSync(ink::close)
    }

    fun testRedoKeepsWhatInkHandsBack() {
        val strokes = mutableStateListOf<DrawnStroke>()
        show { RedoPad(strokes) }
        assertKeepsWhatInkHandsBack { strokes.map { it.stroke.points } }
    }

    private fun assertKeepsWhatInkHandsBack(kept: () -> List<List<StrokePoint>>) {
        val handedBack = mutableListOf<List<StrokePoint>>()
        instrumentation.runOnMainSync {
            activity.window.decorView.inkView()!!.addFinishedStrokesListener(
                object : InProgressStrokesFinishedListener {
                    override fun onStrokesFinished(strokes: Map<InProgressStrokeId, InkStroke>) {
                        handedBack += strokes.values.map { it.inputs.toPoints() }
                    }
                },
            )
        }
        val written = listOf(curve to 1, curve to 4, repeats to 1, repeats to 2, repeats to 3, repeats.take(1) to 1)
        for ((index, stroke) in written.withIndex()) {
            write(stroke.first, stroke.second)
            assertTrue("Ink handed stroke $index back", handsBack(index + 1) { handedBack.size })
        }
        var ours = emptyList<List<StrokePoint>>()
        instrumentation.runOnMainSync { ours = kept() }
        for ((index, points) in handedBack.withIndex()) assertEquals("stroke $index", points, ours[index])
        assertEquals(written.size, ours.size)
        assertTrue("the curve is all there: ${ours[0].size} points", ours[0].size >= curve.size)
    }

    private fun handsBack(
        count: Int,
        handedBack: () -> Int,
    ): Boolean {
        val deadline = SystemClock.uptimeMillis() + HANDED_BACK_MS
        var now = 0
        while (now < count && SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(FRAME_MS)
            instrumentation.runOnMainSync { now = handedBack() }
        }
        return now == count
    }

    /** Writes [samples] with [perEvent] of them batched into each move, as Android does between two frames. */
    private fun write(
        samples: List<Sample>,
        perEvent: Int,
    ) {
        val downMs = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, downMs, samples.take(1))
        samples.drop(1).chunked(perEvent).forEach { send(MotionEvent.ACTION_MOVE, downMs, it) }
        send(MotionEvent.ACTION_UP, downMs, samples.takeLast(1))
    }

    private fun send(
        action: Int,
        downMs: Long,
        samples: List<Sample>,
    ) {
        val pen =
            MotionEvent.PointerProperties().apply {
                id = 1
                toolType = MotionEvent.TOOL_TYPE_STYLUS
            }

        fun at(sample: Sample) =
            arrayOf(
                MotionEvent.PointerCoords().apply {
                    x = sample.x
                    y = sample.y
                    pressure = sample.pressure
                },
            )
        val first = samples.first()
        val source = InputDevice.SOURCE_TOUCHSCREEN or InputDevice.SOURCE_STYLUS
        val event =
            MotionEvent.obtain(
                downMs,
                downMs + first.atMs,
                action,
                1,
                arrayOf(pen),
                at(first),
                0,
                0,
                1f,
                1f,
                0,
                0,
                source,
                0,
            )
        samples.drop(1).forEach { event.addBatch(downMs + it.atMs, at(it), 0) }
        instrumentation.runOnMainSync { activity.window.decorView.dispatchTouchEvent(event) }
        event.recycle()
    }

    private fun View.inkView(): InProgressStrokesView? =
        this as? InProgressStrokesView
            ?: (this as? ViewGroup)?.let { group ->
                (0 until group.childCount).firstNotNullOfOrNull { group.getChildAt(it).inkView() }
            }

    private companion object {
        const val HANDED_BACK_MS = 5_000L
    }
}
