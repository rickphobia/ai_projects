package com.rickphobia.ricknotes.viewer

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.util.LruCache
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.scratch.Arrived
import com.rickphobia.ricknotes.core.scratch.Reply
import com.rickphobia.ricknotes.core.scratch.ReplyFile
import com.rickphobia.ricknotes.logging.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

private const val CACHE_BYTES = 64 * 1024 * 1024

/** Optional handle so the AI panel knows whether each item shows a picture or live drawing. */
internal val LocalItemMedia = compositionLocalOf<ShownItemMedia?> { null }

@Composable
internal fun ReplyItem(reply: Reply) =
    ArrivedItem(stringResource(R.string.reply, reply.questionId, reply.number), reply, R.string.reply_unreadable)

/**
 * [item] under its [name]: its picture, or else its words, or else that it is [unreadable]. The
 * picture is decoded only while in view. [live] takes that as a stand-in for what it shows itself.
 */
@Composable
internal fun ArrivedItem(
    name: String,
    item: Arrived,
    @StringRes unreadable: Int,
    modifier: Modifier = Modifier,
    belowHeading: @Composable () -> Unit = {},
    live: @Composable (still: @Composable () -> Unit) -> Unit = { still -> still() },
) {
    Column(modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Text(name, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.labelMedium)
        belowHeading()
        val file = item.picture
        val sample = item.size?.sampling()
        live {
            if (file != null && sample != null) {
                Picture(item, file, sample, name, unreadable)
            } else {
                Words(item, unreadable)
            }
        }
    }
}

@Composable
private fun Words(
    item: Arrived,
    @StringRes unreadable: Int,
) {
    // Broken, still being written by the sync, or too big.
    val tooBig = item.size != null && item.size?.sampling() == null
    val problem = if (tooBig) R.string.reply_too_big else unreadable
    ArrivedWords(item.words ?: stringResource(problem))
}

@Composable
internal fun ArrivedWords(words: String) =
    Text(words, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium)

@Composable
private fun Picture(
    item: Arrived,
    file: ReplyFile,
    sample: Int,
    name: String,
    @StringRes unreadable: Int,
) {
    val media = LocalItemMedia.current
    var broken by remember(file) { mutableStateOf(false) }
    val bitmap by produceState(ReplyPictures.cached(file), file) {
        value = withContext(Dispatchers.IO) { ReplyPictures.load(file, sample) }
        broken = value == null
        media?.pictureBroken = broken
    }
    DisposableEffect(media, file) {
        media?.pictureBroken = broken
        onDispose {
            media?.pictureCoords = null
            media?.pictureBroken = false
        }
    }
    if (broken) return Words(item, unreadable)
    val size = checkNotNull(item.size)
    // The picture's shape from the start, so the rows never jump as it arrives. White like a page: one
    // with a clear background would be dark on dark at night.
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(size.width.toFloat() / size.height)
            .background(Color.White)
            .onGloballyPositioned { media?.pictureCoords = it },
    ) {
        bitmap?.let { Image(it.asImageBitmap(), name, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
    }
}

/** Decoded pictures of Replies. Reads the files and never writes them. */
internal object ReplyPictures {
    private val decoded =
        object : LruCache<ReplyFile, Bitmap>(CACHE_BYTES) {
            override fun sizeOf(
                key: ReplyFile,
                value: Bitmap,
            ) = value.allocationByteCount
        }

    // One at a time: several big ones at once could run out of memory.
    private val decoding = Mutex()

    fun cached(file: ReplyFile): Bitmap? = decoded.get(file)

    /** The picture in [file] at one pixel in [sample] each way, or null if it is broken or not all there. Slow. */
    suspend fun load(
        file: ReplyFile,
        sample: Int,
    ): Bitmap? =
        decoding.withLock {
            try {
                cached(file) ?: decode(file, sample).also { decoded.put(file, it) }
            } catch (e: IOException) {
                AppLog.w("couldn't show Reply ${file.path.fileName} (${file.bytes} bytes)", e)
                null
            }
        }

    // Unlike BitmapFactory it fails on half a picture instead of leaving the rest black.
    private fun decode(
        file: ReplyFile,
        sample: Int,
    ): Bitmap {
        val bitmap =
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(file.path.toFile())) { decoder, _, _ ->
                decoder.setTargetSampleSize(sample)
                // A graphics card has a size limit for pictures kept in its memory.
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        // 16-bit colour takes twice the memory, and Android stops the app for drawing over 100 MB.
        return if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap else bitmap.copy(Bitmap.Config.ARGB_8888, false)
    }
}
