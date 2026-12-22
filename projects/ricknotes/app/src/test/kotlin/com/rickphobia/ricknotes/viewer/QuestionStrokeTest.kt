package com.rickphobia.ricknotes.viewer

import android.view.MotionEvent
import com.rickphobia.ricknotes.core.touch.FingerGestures
import com.rickphobia.ricknotes.core.touch.PointerKind
import com.rickphobia.ricknotes.core.touch.TouchAction
import com.rickphobia.ricknotes.core.touch.TouchEvent
import com.rickphobia.ricknotes.core.touch.TouchInterpreter
import com.rickphobia.ricknotes.core.touch.TouchPhase
import com.rickphobia.ricknotes.core.touch.TouchThresholds
import org.junit.Assert.assertEquals
import org.junit.Test

class QuestionStrokeTest {
    private fun touch(
        id: Int,
        kind: PointerKind,
        phase: TouchPhase,
        x: Float,
        timeMs: Long,
    ) = TouchEvent(id, kind, phase, x, x, 1f, 0f, timeMs)

    @Test
    fun `the bare cancel Compose sends ends the pen's stroke, so the next one starts afresh`() {
        val touches = TouchInterpreter(FingerGestures(), TouchThresholds(), pixelsPerMm = 10f)
        touches.handle(touch(3, PointerKind.PEN, TouchPhase.DOWN, 50f, 0))
        val bare = listOf(touch(0, PointerKind.FINGER, TouchPhase.CANCEL, 0f, 10))
        val cancelled = endingPen(bare, MotionEvent.ACTION_CANCEL, pen = 3).map(touches::handle)
        assertEquals(TouchAction.CancelStroke(3), cancelled.last())
        val next = touches.handle(touch(3, PointerKind.PEN, TouchPhase.DOWN, 90f, 20))
        assertEquals(TouchAction.StartStroke(3, 90f, 90f), next)
    }

    @Test
    fun `a palm cancelled on its own leaves the pen writing`() {
        val palm = listOf(touch(1, PointerKind.FINGER, TouchPhase.CANCEL, 5f, 10))
        assertEquals(palm, endingPen(palm, MotionEvent.ACTION_POINTER_UP, pen = 3))
        assertEquals(palm, endingPen(palm, MotionEvent.ACTION_CANCEL, pen = null))
    }
}
