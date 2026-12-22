package com.rickphobia.ricknotes.viewer

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.util.LruCache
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.scratch.PngSize
import com.rickphobia.ricknotes.core.scratch.Reply
import com.rickphobia.ricknotes.core.scratch.ReplyFile
import com.rickphobia.ricknotes.core.scratch.pngSize
import com.rickphobia.ricknotes.core.scratch.words
import com.rickphobia.ricknotes.logging.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

private const val CACHE_BYTES = 64 * 1024 * 1024

/** What a Reply can show: its picture, or else its words, or else why neither. */
internal sealed interface ReplyContent {
    data class Picture(
        val size: PngSize,
        val bitmap: Bitmap?,
    ) : ReplyContent

    data class Words(
        val text: String,
    ) : ReplyContent

    data object TooBig : ReplyContent

    /** Broken, or the sync is still writing it. */
    data object Unreadable : ReplyContent
}

/** [reply], read only while it is in view, and again when the sync changes its files. */
@Composable
internal fun ReplyItem(reply: Reply) {
    val content by produceState(ReplyPictures.cached(reply), reply) {
        // The picture's shape first, so the rows don't jump once it is decoded.
        value = ReplyPictures.cached(reply) ?: withContext(Dispatchers.IO) { ReplyPictures.shape(reply) }
        value = withContext(Dispatchers.IO) { ReplyPictures.load(reply) }
    }
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        val name = stringResource(R.string.reply, reply.questionId, reply.number)
        Text(name, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.labelMedium)
        when (val shown = content) {
            null -> Words(stringResource(R.string.reply_loading))
            is ReplyContent.Picture -> Picture(shown, name)
            is ReplyContent.Words -> Words(shown.text)
            ReplyContent.TooBig -> Words(stringResource(R.string.reply_too_big))
            ReplyContent.Unreadable -> Words(stringResource(R.string.reply_unreadable))
        }
    }
}

@Composable
private fun Words(text: String) =
    Text(text, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium)

@Composable
private fun Picture(
    picture: ReplyContent.Picture,
    name: String,
) {
    val shape = picture.size.width.toFloat() / picture.size.height
    // White like a page: a picture with a clear background would be dark on dark at night.
    Box(Modifier.fillMaxWidth().aspectRatio(shape).background(Color.White)) {
        picture.bitmap?.let {
            Image(it.asImageBitmap(), name, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        }
    }
}

/** Decoded pictures of Replies. Reads the files and never writes them. */
internal object ReplyPictures {
    private val decoded =
        object : LruCache<ReplyFile, ReplyContent.Picture>(CACHE_BYTES) {
            override fun sizeOf(
                key: ReplyFile,
                value: ReplyContent.Picture,
            ) = value.bitmap?.allocationByteCount ?: 0
        }

    // One at a time: several big ones at once could run out of memory.
    private val decoding = Mutex()

    fun cached(reply: Reply): ReplyContent? = reply.picture?.let(decoded::get)

    /** Quick: what [load] will show, without decoding the picture. */
    fun shape(reply: Reply): ReplyContent = read(reply) { _, size, _ -> ReplyContent.Picture(size, null) }

    /** Slow. */
    suspend fun load(reply: Reply): ReplyContent =
        decoding.withLock {
            cached(reply) ?: read(reply) { file, size, sample ->
                ReplyContent.Picture(size, decode(file, sample)).also { decoded.put(file, it) }
            }
        }

    private inline fun read(
        reply: Reply,
        picture: (ReplyFile, PngSize, Int) -> ReplyContent,
    ): ReplyContent {
        val problem =
            reply.picture?.let { file ->
                orUnreadable(file) {
                    val size = file.pngSize() ?: return@orUnreadable ReplyContent.Unreadable
                    val sample = size.sampling() ?: return@orUnreadable ReplyContent.TooBig
                    picture(file, size, sample)
                }
            }
        if (problem is ReplyContent.Picture) return problem
        val words = reply.text?.let { file -> orUnreadable(file) { file.words()?.let(ReplyContent::Words) } }
        return words ?: problem ?: ReplyContent.Unreadable
    }

    private inline fun <T : ReplyContent?> orUnreadable(
        file: ReplyFile,
        read: () -> T,
    ): ReplyContent? =
        try {
            read()
        } catch (e: IOException) {
            AppLog.w("couldn't read Reply ${file.path.fileName} (${file.bytes} bytes)", e)
            ReplyContent.Unreadable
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
