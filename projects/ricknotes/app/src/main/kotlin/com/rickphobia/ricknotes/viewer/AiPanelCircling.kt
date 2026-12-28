package com.rickphobia.ricknotes.viewer

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Rect
import android.view.View
import android.view.Window
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.scratch.AiItem
import com.rickphobia.ricknotes.core.scratch.ItemAbout
import com.rickphobia.ricknotes.core.scratch.ItemAsk
import com.rickphobia.ricknotes.core.scratch.MIN_CIRCLE_PT
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.ink.pixelsPerMm
import com.rickphobia.ricknotes.logging.AppLog
import com.rickphobia.ricknotes.snip.toPng
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import kotlin.math.roundToInt

private const val DRAWING_KEY = ""
private const val MM_PER_INCH = 25.4f
private const val PT_PER_INCH = 72f

/** Dependencies the AI panel needs to circle items and send Asks. */
internal class AiCircleEnv(
    val circleAsk: CircleAsk,
    val hasReceiver: Boolean,
    val pad: () -> ScratchPad?,
    val sendItem: (ScratchPad, ItemAsk, Long, () -> ByteArray?) -> Unit,
    val tell: (Int) -> Unit,
) {
    val isActive: Boolean get() = circleAsk.isActive && pad() != null
}

/** What an item currently shows on screen so pen lift picks file bytes or a window copy. */
internal class ShownItemMedia {
    var pictureCoords: LayoutCoordinates? = null
    var pictureBroken: Boolean = false
    var drawingShown: Boolean = false
}

/** Holds live coordinates, media state, and loop hiding for circling in one AI panel. */
internal class AiPanelCircling(
    private val env: AiCircleEnv,
    private val list: LazyListState,
    private val items: () -> List<AiItem>,
    private val activity: Activity?,
    private val view: View,
) {
    private val media = mutableMapOf<String, ShownItemMedia>()
    var panelCoords: LayoutCoordinates? = null
    var loopHidden by mutableStateOf(false)
        private set

    fun mediaOf(key: String): ShownItemMedia = media.getOrPut(key) { ShownItemMedia() }

    fun removeMedia(key: String) {
        media.remove(key)
    }

    fun startPen(point: PagePoint): Boolean = env.circleAsk.down(AskTarget.Item(DRAWING_KEY, ItemAbout("", "")), point)

    fun movePen(
        point: PagePoint,
        passed: List<PagePoint>,
    ) = env.circleAsk.moveTo(AskTarget.Item(DRAWING_KEY, ItemAbout("", "")), point, passed)

    fun cancelPen() = env.circleAsk.cancel()

    fun finishPen(points: List<PagePoint>) {
        val target = resolveTarget(points) ?: return cancelPen()
        finishItemCircle(env, target.hit, points, ::cancelPen) { liftedMs ->
            prepareItemSend(CaptureRequest(env, view, activity?.window, target, media[target.hit.key], liftedMs)) {
                loopHidden = it
            }
        }
    }

    private fun resolveTarget(points: List<PagePoint>): ResolvedTarget? {
        val coords = panelCoords ?: return null
        val minPx = MIN_CIRCLE_PT * MM_PER_INCH / PT_PER_INCH * pixelsPerMm(view.context)
        val loopBox = screenLoopBox(points, minPx)
        val hit = loopBox?.let { findHit(it, coords) }
        val pad = env.pad()
        val item = hit?.let { target -> items().firstOrNull { it.key == target.key } }
        return when {
            loopBox == null || hit == null -> null
            pad == null || item == null -> null
            else -> ResolvedTarget(coords, loopBox, hit, pad, item)
        }
    }

    private fun findHit(
        loopBox: PageRect,
        coords: LayoutCoordinates,
    ): VisibleAiItem? {
        val byKey = items().associateBy { it.key }
        val visible =
            list.layoutInfo.visibleItemsInfo.mapNotNull { info ->
                val item = byKey[info.key] ?: return@mapNotNull null
                VisibleAiItem(item.key, item.toItemAbout(), info.offset, info.size)
            }
        return pickAiItem(loopBox, visible, coords.size.width.toFloat(), coords.size.height.toFloat())
    }
}

private class ResolvedTarget(
    val coords: LayoutCoordinates,
    val loopBox: PageRect,
    val hit: VisibleAiItem,
    val pad: ScratchPad,
    val item: AiItem,
)

/** Checks receiver capability before anchoring and holding a circled AI panel item Ask. */
internal fun finishItemCircle(
    env: AiCircleEnv,
    hit: VisibleAiItem,
    points: List<PagePoint>,
    cancel: () -> Unit,
    prepare: (Long) -> (() -> Unit)?,
) {
    val problem = circleProblem(env.hasReceiver)
    if (problem != null) {
        cancel()
        env.tell(problem)
        return
    }
    val anchored = points.map { PagePoint(it.x, it.y - hit.topPx) }
    env.circleAsk.upAnchored(AskTarget.Item(hit.key, hit.about), anchored, prepare)
}

private class CaptureRequest(
    val env: AiCircleEnv,
    val view: View,
    val window: Window?,
    val target: ResolvedTarget,
    val shown: ShownItemMedia?,
    val liftedMs: Long,
)

private fun prepareItemSend(
    req: CaptureRequest,
    setLoopHidden: (Boolean) -> Unit,
): (() -> Unit)? {
    val target = req.target
    val picAsk = pictureItemAsk(target.item, req.shown, target.hit.about, target.loopBox, target.coords)
    if (picAsk != null) {
        val bytes = readPictureLater(checkNotNull(target.item.content.picture).path)
        return { sendPrepared(req, picAsk, bytes) }
    }
    return prepareWindowCopy(req, setLoopHidden)
}

private fun prepareWindowCopy(
    req: CaptureRequest,
    setLoopHidden: (Boolean) -> Unit,
): (() -> Unit)? {
    val window = req.window
    val target = req.target
    val copy = window?.let { copyAreaAndBox(target.hit, target.loopBox, target.coords, it.decorView) }
    if (window == null || copy == null) {
        req.env.tell(R.string.ask_item_copy_failed)
        return null
    }
    val bytes = CompletableFuture<ByteArray?>()
    copyWindowWithoutLoop(window, req.view, copy.first, setLoopHidden) { bitmap ->
        if (bitmap == null) {
            bytes.complete(null)
            // Only tell if still pending; once settled, sendPrepared shows the failure.
            if (req.env.circleAsk.undo(logged = false)) req.env.tell(R.string.ask_item_copy_failed)
        } else {
            encodeCopied(req, bitmap, bytes)
        }
    }
    val ask = ItemAsk(target.hit.about, copy.second, copy.first.width().toFloat(), copy.first.height().toFloat())
    return { sendPrepared(req, ask, bytes) }
}

private fun encodeCopied(
    req: CaptureRequest,
    bitmap: Bitmap,
    bytes: CompletableFuture<ByteArray?>,
) = sendThreads.execute {
    val png = runCatching { bitmap.toPng() }.getOrNull()
    bitmap.recycle()
    bytes.complete(png)
    if (png == null) {
        req.view.post {
            if (req.env.circleAsk.undo(logged = false)) req.env.tell(R.string.ask_item_copy_failed)
        }
    }
}

private fun readPictureLater(path: Path): CompletableFuture<ByteArray?> =
    CompletableFuture<ByteArray?>().also { future ->
        sendThreads.execute {
            val read =
                try {
                    Files.readAllBytes(path)
                } catch (e: IOException) {
                    AppLog.w("couldn't read AI panel picture ${path.fileName}", e)
                    null
                }
            future.complete(read)
        }
    }

private fun sendPrepared(
    req: CaptureRequest,
    ask: ItemAsk,
    future: CompletableFuture<ByteArray?>,
) {
    val problem = circleProblem(req.env.hasReceiver)
    if (problem != null) {
        req.env.tell(problem)
        return
    }
    val deliver = { bytes: ByteArray? ->
        if (bytes == null) {
            req.env.tell(R.string.ask_item_copy_failed)
        } else {
            req.env.sendItem(req.target.pad, ask, req.liftedMs) { bytes }
        }
    }
    if (future.isDone) {
        deliver(future.getNow(null))
    } else {
        future.whenComplete { bytes, _ -> req.view.post { deliver(bytes) } }
    }
}

private fun pictureItemAsk(
    item: AiItem,
    shown: ShownItemMedia?,
    about: ItemAbout,
    loopBox: PageRect,
    panelCoords: LayoutCoordinates,
): ItemAsk? {
    val size = item.content.size
    val picCoords = shown?.pictureCoords?.takeIf { it.isAttached && !shown.pictureBroken && !shown.drawingShown }
    val ready = size != null && item.content.picture != null && picCoords != null
    if (!ready || !panelCoords.isAttached) return null
    val bounds = panelCoords.localBoundingBoxOf(checkNotNull(picCoords), clipBounds = false)
    val shownRect = PageRect(bounds.left, bounds.top, bounds.right, bounds.bottom)
    val mapped = mapBoxToPicture(loopBox, shownRect, checkNotNull(size).width, size.height)
    return mapped?.let { ItemAsk(about, it, size.width.toFloat(), size.height.toFloat()) }
}

private fun copyAreaAndBox(
    hit: VisibleAiItem,
    loopBox: PageRect,
    panelCoords: LayoutCoordinates,
    decorView: View,
): Pair<Rect, PageRect>? {
    if (!panelCoords.isAttached) return null
    val origin = panelCoords.positionInWindow()
    val visTop = maxOf(hit.topPx, 0)
    val visBottom = minOf(hit.topPx + hit.heightPx, panelCoords.size.height)
    val area =
        Rect(
            origin.x.roundToInt().coerceIn(0, decorView.width),
            (origin.y + visTop).roundToInt().coerceIn(0, decorView.height),
            (origin.x + panelCoords.size.width).roundToInt().coerceIn(0, decorView.width),
            (origin.y + visBottom).roundToInt().coerceIn(0, decorView.height),
        )
    val copyArea = area.takeIf { it.width() > 0 && it.height() > 0 }
    return copyArea?.let {
        val shiftX = it.left - origin.x
        val shiftY = it.top - origin.y
        val box =
            PageRect(
                (loopBox.left - shiftX).coerceIn(0f, it.width().toFloat()),
                (loopBox.top - shiftY).coerceIn(0f, it.height().toFloat()),
                (loopBox.right - shiftX).coerceIn(0f, it.width().toFloat()),
                (loopBox.bottom - shiftY).coerceIn(0f, it.height().toFloat()),
            )
        it to box
    }
}
