package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.scratch.AiItem
import com.rickphobia.ricknotes.core.scratch.Ask
import com.rickphobia.ricknotes.core.scratch.CIRCLE
import com.rickphobia.ricknotes.core.scratch.ItemAbout
import com.rickphobia.ricknotes.core.scratch.Lesson
import com.rickphobia.ricknotes.core.scratch.Reply
import com.rickphobia.ricknotes.core.session.PageRect

/** Bounds of one visible item in the AI panel list, in list-local pixels. */
internal data class VisibleAiItem(
    val key: String,
    val about: ItemAbout,
    val topPx: Int,
    val heightPx: Int,
)

/**
 * The item holding the largest area of [loopBox] (clipped to a viewport of [viewportWidth] by
 * [viewportHeight]), or null if no item overlaps it. Ties go to the earlier item in [items].
 */
internal fun pickAiItem(
    loopBox: PageRect,
    items: List<VisibleAiItem>,
    viewportWidth: Float,
    viewportHeight: Float,
): VisibleAiItem? {
    val width = loopBox.right.coerceIn(0f, viewportWidth) - loopBox.left.coerceIn(0f, viewportWidth)
    val clippedTop = loopBox.top.coerceIn(0f, viewportHeight)
    val clippedBottom = loopBox.bottom.coerceIn(0f, viewportHeight)
    if (width <= 0f || clippedBottom <= clippedTop) return null
    var best: VisibleAiItem? = null
    var bestArea = 0f
    for (item in items) {
        val top = maxOf(clippedTop, item.topPx.toFloat())
        val bottom = minOf(clippedBottom, (item.topPx + item.heightPx).toFloat())
        val area = (bottom - top).coerceAtLeast(0f) * width
        if (area > bestArea) {
            bestArea = area
            best = item
        }
    }
    return best
}

/** Bounding box of [points], or null if empty or narrower/shorter than [minPx]. */
internal fun screenLoopBox(
    points: List<PagePoint>,
    minPx: Float,
): PageRect? {
    if (points.isEmpty()) return null
    val left = points.minOf { it.x }
    val top = points.minOf { it.y }
    val right = points.maxOf { it.x }
    val bottom = points.maxOf { it.y }
    return PageRect(left, top, right, bottom).takeIf { right - left >= minPx && bottom - top >= minPx }
}

/**
 * Maps [loopPx] onto a picture of [imageWidth] by [imageHeight] pixels drawn at [shownPx], cut to
 * the picture. Returns null if the loop does not meet the picture or maps to under 1 px either way.
 */
internal fun mapBoxToPicture(
    loopPx: PageRect,
    shownPx: PageRect,
    imageWidth: Int,
    imageHeight: Int,
): PageRect? {
    val shownW = shownPx.right - shownPx.left
    val shownH = shownPx.bottom - shownPx.top
    val shownEmpty = shownW <= 0f || shownH <= 0f
    val imageEmpty = imageWidth <= 0 || imageHeight <= 0
    if (shownEmpty || imageEmpty) return null
    val left = ((loopPx.left - shownPx.left) * imageWidth / shownW).coerceIn(0f, imageWidth.toFloat())
    val top = ((loopPx.top - shownPx.top) * imageHeight / shownH).coerceIn(0f, imageHeight.toFloat())
    val right = ((loopPx.right - shownPx.left) * imageWidth / shownW).coerceIn(0f, imageWidth.toFloat())
    val bottom = ((loopPx.bottom - shownPx.top) * imageHeight / shownH).coerceIn(0f, imageHeight.toFloat())
    return PageRect(left, top, right, bottom).takeIf { right - left >= 1f && bottom - top >= 1f }
}

/** Checks whether the receiver accepts circled AI panel items. */
internal fun circleProblem(hasReceiver: Boolean): Int? =
    receiverProblem(
        hasReceiver,
        CIRCLE,
        R.string.ask_item_unknown,
        R.string.ask_item_no_answer,
        R.string.ask_item_no_receiver,
    )

/** Converts an [AiItem]'s content to the contract's [ItemAbout] value. */
internal fun AiItem.toItemAbout(): ItemAbout =
    when (val c = content) {
        is Lesson -> ItemAbout(ItemAbout.LESSON, c.id.toString())
        is Reply -> ItemAbout(ItemAbout.REPLY, "${c.questionId}-${c.number}")
        is Ask -> ItemAbout(ItemAbout.ASK, c.timestamp.toString())
        else -> ItemAbout("other", key)
    }

/** Resource id and optional single format argument naming an item Ask. */
internal fun ItemAbout.labelResource(): Pair<Int, String?> =
    when (kind) {
        ItemAbout.LESSON -> R.string.ask_about_lesson to null
        ItemAbout.REPLY -> R.string.ask_about_reply to id.substringBefore('-')
        ItemAbout.ASK -> R.string.ask_about_ask to null
        else -> R.string.ask_about_other to null
    }
