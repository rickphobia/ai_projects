package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.Picture
import com.rickphobia.ricknotes.core.ink.Stroke

/**
 * Where ink and Pictures land on page [pageId]: optionally shrunk with [resize], then moved by
 * [offset]. Applying it keeps each stroke's and Picture's ID and time.
 */
data class InkLanding(
    val pageId: PageId,
    val resize: StrokeEdit.Resize?,
    val offset: PageOffset,
) {
    fun applyTo(box: PageRect): PageRect = (resize?.applyTo(box) ?: box).movedBy(offset)

    fun applyTo(stroke: Stroke): Stroke = (resize?.applyTo(stroke) ?: stroke).movedBy(offset).copy(pageId = pageId)

    fun applyTo(picture: Picture): Picture = picture.filling(applyTo(picture.box)).copy(pageId = pageId)

    companion object {
        /** The scale that fits [box] onto a [widthPt] x [heightPt] page (null height grows), at most 1. */
        fun fitScale(
            box: PageRect,
            widthPt: Float,
            heightPt: Float?,
        ): Float {
            val height = heightPt ?: Float.MAX_VALUE
            return minOf(1f, widthPt / (box.right - box.left), height / (box.bottom - box.top))
        }

        /**
         * Works out where [box] lands on [pageId] of [widthPt] x [heightPt] (a null [heightPt] grows
         * downwards, like a Question), with its middle at [at], wholly on the page. Only content too
         * big for the page gets smaller.
         */
        fun of(
            pageId: PageId,
            box: PageRect,
            at: PagePoint,
            widthPt: Float,
            heightPt: Float?,
        ): InkLanding {
            val height = heightPt ?: Float.MAX_VALUE
            val scale = fitScale(box, widthPt, heightPt)
            val fitting = StrokeEdit.Resize(PagePoint(box.left, box.top), scale).takeIf { scale < 1f }
            val size = fitting?.applyTo(box) ?: box
            // From the page's own corner, where it fits, it can only move to where it fits too.
            val atCorner = PageRect(0f, 0f, size.right - size.left, size.bottom - size.top)
            val wanted = PageOffset(at.x - atCorner.right / 2, at.y - atCorner.bottom / 2)
            val moved = atCorner.keepOnPage(wanted, widthPt, height)
            return InkLanding(pageId, fitting, PageOffset(moved.dx - box.left, moved.dy - box.top))
        }
    }
}
