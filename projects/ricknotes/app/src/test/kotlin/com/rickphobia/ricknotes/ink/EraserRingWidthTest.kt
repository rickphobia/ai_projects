package com.rickphobia.ricknotes.ink

import com.rickphobia.ricknotes.core.ink.InkTool
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.core.session.ERASER_RADIUS_PT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EraserRingWidthTest {
    private fun PenMode.at(pixelsPerPoint: Float) =
        ringWidthPx(PagePlacement(PageId.ofPdfPage(0), 0f, 0f, pixelsPerPoint, 595f, 842f))

    @Test
    fun `the Eraser shows its true reach, however small`() {
        assertEquals(ERASER_RADIUS_PT * 8f, PenMode.Erase.at(4f))
        assertEquals(ERASER_RADIUS_PT, PenMode.Erase.at(0.5f))
    }

    @Test
    fun `nothing shows under a pen, the Highlighter or the Lasso`() {
        assertNull(PenMode.Draw(InkTool.Pen(PenColour.BLACK)).at(4f))
        assertNull(PenMode.Draw(InkTool.Highlighter).at(4f))
        assertNull(PenMode.Lasso.at(4f))
    }
}
