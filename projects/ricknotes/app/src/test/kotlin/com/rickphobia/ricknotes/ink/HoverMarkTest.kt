package com.rickphobia.ricknotes.ink

import android.graphics.Color
import com.rickphobia.ricknotes.core.ink.InkTool
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.core.session.ERASER_RADIUS_PT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HoverMarkTest {
    private fun PenMode.at(pixelsPerPoint: Float) =
        hoverMark(PagePlacement(PageId.ofPdfPage(0), 0f, 0f, pixelsPerPoint, 595f, 842f), smallestPx = 6f)

    @Test
    fun `a pen's dot has its colour and its width at that zoom`() {
        for (colour in PenColour.entries) {
            val pen = InkTool.Pen(colour)
            assertEquals(HoverMark(colour.argb, pen.widthPt * 8f, Color.WHITE), PenMode.Draw(pen).at(8f))
        }
    }

    @Test
    fun `a dot too fine to see is shown bigger`() {
        assertEquals(6f, PenMode.Draw(InkTool.Pen(PenColour.BLACK)).at(1f)?.widthPx)
    }

    @Test
    fun `the Highlighter's light dot has a grey ring`() {
        val expected = HoverMark(InkTool.Highlighter.colourArgb, InkTool.Highlighter.widthPt * 4f, Color.GRAY)
        assertEquals(expected, PenMode.Draw(InkTool.Highlighter).at(4f))
    }

    @Test
    fun `the Eraser shows its true reach, however small`() {
        assertEquals(HoverMark(Color.TRANSPARENT, ERASER_RADIUS_PT * 8f, Color.GRAY), PenMode.Erase.at(4f))
        assertEquals(ERASER_RADIUS_PT, PenMode.Erase.at(0.5f)?.widthPx)
    }

    @Test
    fun `the Lasso has no dot`() {
        assertNull(PenMode.Lasso.at(4f))
    }
}
