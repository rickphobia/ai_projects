package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.PopupProperties
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.ink.pageAt
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.ink.DocumentInk
import com.rickphobia.ricknotes.ink.rect
import com.rickphobia.ricknotes.logging.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Pastes the picture in [clip] onto a page of [ink], selected so the pen can move and resize it
 * straight away ([pickLasso] picks the tool for that). [placements] gives where each page is now.
 * The clipboard itself is only read once Paste is tapped.
 */
internal class PicturePaste(
    private val ink: DocumentInk,
    private val placer: PicturePlacer,
    private val clip: PictureClip,
    private val placements: () -> List<PagePlacement>,
    private val pickLasso: () -> Unit,
) {
    private var pressed by mutableStateOf<ScreenPoint?>(null)

    val offered: Boolean get() = !ink.readOnly && clip.holdsPicture

    /** A finger was held at [point]: offers Paste there, on a page and not on one of its Pictures. */
    fun heldAt(point: ScreenPoint) {
        val page = pageAt(placements(), point) ?: return
        val onPage = page.toPage(point)
        if (ink.picturesOn(page.pageId).none { onPage in it.rect() } && offered) pressed = point
    }

    /** Pastes round [point] on the page there. */
    suspend fun at(point: ScreenPoint) {
        pageAt(placements(), point)?.let { paste(it, point) }
    }

    /** Pastes onto [pageId], in the middle of what shows of it in a view of [screen]. */
    suspend fun onto(
        pageId: PageId,
        screen: ViewportSize,
    ) {
        placements().firstOrNull { it.pageId == pageId }?.let { paste(it, middleShown(it, screen)) }
    }

    private suspend fun paste(
        page: PagePlacement,
        point: ScreenPoint,
    ) {
        val picture = clip.read()
        if (picture == null) {
            AppLog.w("nothing pasted: the clipboard holds no picture")
            placer.tell(R.string.paste_no_picture)
            return
        }
        placer.place(picture, page, point) { placed ->
            pickLasso()
            ink.lasso.clear(selecting = placed)
        }
    }

    /**
     * Paste where a finger was held. Touches beside it still reach the page, so a hand resting there
     * never costs the pen a stroke. Put it over the pages, filling the screen.
     */
    @Composable
    fun HeldMenu(scope: CoroutineScope) {
        val point = pressed ?: return
        Box(Modifier.offset { IntOffset(point.x.roundToInt(), point.y.roundToInt()) }) {
            DropdownMenu(
                expanded = true,
                onDismissRequest = { pressed = null },
                properties = PopupProperties(focusable = false),
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.paste)) },
                    onClick = {
                        pressed = null
                        scope.launch { at(point) }
                    },
                )
            }
        }
    }
}

/** The middle of the part of [page] that shows in a view of [screen]. */
internal fun middleShown(
    page: PagePlacement,
    screen: ViewportSize,
): ScreenPoint {
    val whole =
        PageRect(
            page.left,
            page.top,
            page.left + page.widthPt * page.pixelsPerPoint,
            page.top + page.heightPt * page.pixelsPerPoint,
        )
    return ScreenPoint(
        (maxOf(whole.left, 0f) + minOf(whole.right, screen.width.toFloat())) / 2,
        (maxOf(whole.top, 0f) + minOf(whole.bottom, screen.height.toFloat())) / 2,
    )
}
