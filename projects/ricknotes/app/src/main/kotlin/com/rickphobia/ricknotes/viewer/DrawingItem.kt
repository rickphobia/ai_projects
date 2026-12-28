package com.rickphobia.ricknotes.viewer

import android.util.AndroidRuntimeException
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.rickphobia.ricknotes.MainActivity
import com.rickphobia.ricknotes.core.scratch.Lesson
import com.rickphobia.ricknotes.core.scratch.ReplyFile
import com.rickphobia.ricknotes.logging.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.file.Files

// Many screens long. A page that never stops growing stops here.
private val MAX_HEIGHT = 8_000.dp
private const val PEN_LOOK_MS = 200L

// One that Android takes back again and again is too big for this tablet.
private const val MAX_LOADS = 3

/**
 * The [drawing] of [lesson], live, under the Lesson's words. [still], which has the words in it, is
 * there until the page is, and stays if the page can't be shown. The page waits while the pen is at
 * work in either Pane, to load and again to be drawn: the first of each holds up the main thread, and ink with it.
 */
@Composable
internal fun Drawing(
    lesson: Lesson,
    drawing: ReplyFile,
    still: @Composable () -> Unit,
) {
    val activity = LocalActivity.current as MainActivity
    // Not by the file: when the sync brings the same page, the one under the finger stays.
    val page = "${lesson.id}-${drawing.bytes}"
    var broken by rememberSaveable(page) { mutableStateOf(false) }
    if (broken) return still()
    var loads by remember(page) { mutableIntStateOf(1) }
    // The page is loaded anew after it was scrolled away. Its last height keeps the list from jumping.
    var heightPx by rememberSaveable(page) { mutableIntStateOf(0) }
    key(page, loads) {
        var shown by remember { mutableStateOf(false) }
        var loaded by remember { mutableStateOf<DrawingView?>(null) }
        val media = LocalItemMedia.current
        LaunchedEffect(media, shown) { media?.drawingShown = shown }
        DisposableEffect(media) { onDispose { media?.drawingShown = false } }
        val html by produceState<ByteArray?>(null) {
            val page = read(drawing)
            activity.awaitPenAway()
            value = page
            broken = page == null
        }
        LaunchedEffect(loaded) {
            val page = loaded ?: return@LaunchedEffect
            activity.awaitPenAway()
            page.reveal()
        }
        val events =
            remember {
                object : DrawingEvents {
                    override fun loaded(page: DrawingView) {
                        loaded = page
                    }

                    override fun shown() {
                        shown = true
                    }

                    override fun broken(why: String) {
                        AppLog.w("couldn't show the drawing of Lesson ${lesson.id}: $why")
                        broken = true
                    }

                    override fun lost() {
                        if (loads < MAX_LOADS) loads++ else broken("Android ended it $loads times")
                    }
                }
            }
        val least = with(LocalDensity.current) { if (shown) 0.dp else heightPx.toDp() }
        if (shown) lesson.words?.let { ArrivedWords(it) }
        Box(Modifier.fillMaxWidth().heightIn(min = least)) {
            html?.let { LivePage(it, events, { shown }) { height -> if (shown) heightPx = height } }
            if (!shown) {
                // The page shows its ground before what is on it. A finger here scrolls the panel.
                Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.surface))
                still()
            }
        }
    }
}

@Composable
private fun LivePage(
    html: ByteArray,
    events: DrawingEvents,
    isShown: () -> Boolean,
    measured: (Int) -> Unit,
) {
    var view by remember { mutableStateOf<DrawingView?>(null) }
    AndroidView(
        factory = { context ->
            // The page's height is its own to say, and only a child may say it.
            FrameLayout(context).apply {
                try {
                    val page = DrawingView(context, html, events).also { view = it }
                    addView(page, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
                } catch (e: AndroidRuntimeException) {
                    // A tablet can be without Android's web view, or be updating it.
                    post { events.broken("no web view, ${e.javaClass.simpleName}") }
                }
            }
        },
        modifier =
            Modifier
                .fingersOf { view?.takeIf { isShown() } }
                .fillMaxWidth()
                .heightIn(max = MAX_HEIGHT)
                .onSizeChanged { measured(it.height) },
        onRelease = {
            view?.destroy()
            view = null
        },
    )
}

private suspend fun MainActivity.awaitPenAway() {
    while (penIsNear) delay(PEN_LOOK_MS)
}

private suspend fun read(drawing: ReplyFile): ByteArray? =
    withContext(Dispatchers.IO) {
        try {
            Files.readAllBytes(drawing.path)
        } catch (e: IOException) {
            AppLog.w("couldn't read the drawing ${drawing.path.fileName}", e)
            null
        }
    }
