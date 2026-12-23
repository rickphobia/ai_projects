package com.rickphobia.ricknotes.viewer

import android.content.Context
import android.widget.Toast
import androidx.annotation.StringRes
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.Paper
import com.rickphobia.ricknotes.core.ink.Picture
import com.rickphobia.ricknotes.core.ink.PictureSize
import com.rickphobia.ricknotes.core.ink.PictureSpot
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.ink.fitPicture
import com.rickphobia.ricknotes.core.ink.topOfPage
import com.rickphobia.ricknotes.core.session.PictureNotPlaced
import com.rickphobia.ricknotes.imports.ImageNotReceived
import com.rickphobia.ricknotes.imports.ImageProblem
import com.rickphobia.ricknotes.imports.ReceivedImage
import com.rickphobia.ricknotes.imports.receiveImage
import com.rickphobia.ricknotes.ink.DocumentInk
import com.rickphobia.ricknotes.logging.AppLog
import com.rickphobia.ricknotes.snip.AreaPicture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

// An image is read into here, then copied into the Document's `.assets` and deleted.
private const val DROPS_FOLDER = "drops"

/**
 * Places dropped, shared, pasted and copied images on the pages of [ink] as Pictures, each one undo
 * step, saved straight away. One that can't be placed changes nothing and shows a message.
 */
internal class PicturePlacer(
    private val context: Context,
    private val ink: DocumentInk,
) {
    /**
     * Places [picture] round [point] on [page]. False after telling the student why it wasn't
     * placed. [placing] runs once the image is read.
     */
    suspend fun place(
        picture: PictureToPaste,
        page: PagePlacement,
        point: ScreenPoint,
        placing: () -> Unit = {},
        placed: (Picture) -> Unit = {},
    ): Boolean =
        withTempFile { target ->
            val image = withContext(Dispatchers.IO) { receiveImage(context.contentResolver, picture.uri, target) }
            val size = PictureSize(image.widthPx * picture.pointsPerPixel, image.heightPx * picture.pointsPerPixel)
            val frame = fitPicture(size, page.toPage(point), page.widthPt, page.heightPt)
            placing()
            finish(image, PictureSpot(page.pageId, frame), placed)
        }

    /** Adds a blank page after [after] with [area] at its top, as one undo step; false after saying why not. */
    suspend fun placeOnNewPage(
        area: AreaPicture,
        after: PageId,
        placed: (Picture) -> Unit,
    ): Boolean =
        withTempFile { target ->
            val image =
                withContext(Dispatchers.IO) {
                    target.parentFile?.mkdirs()
                    target.writeBytes(area.png)
                    ReceivedImage(target, "png", area.widthPx, area.heightPx)
                }
            val frame = topOfPage(area.widthPt, area.heightPt, Paper.WIDTH_PT.toFloat(), Paper.HEIGHT_PT.toFloat())
            finish(image, PictureSpot(after, frame, PageBackground.BLANK), placed)
        }

    fun tell(
        @StringRes message: Int,
    ) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()

    // Finished even if the Tab goes now: stopped halfway, a shared image could be placed twice.
    private suspend fun finish(
        image: ReceivedImage,
        spot: PictureSpot,
        placed: (Picture) -> Unit,
    ) = withContext(NonCancellable) {
        val picture = ink.place(image.file, image.extension, spot)
        AppLog.i("placed Picture ${picture.id.value} on ${picture.pageId.value}")
        // Not left to the save delay: the app may be closed straight after a paste.
        ink.saveInBackground()
        placed(picture)
    }

    private suspend fun withTempFile(place: suspend (File) -> Unit): Boolean {
        val target = File(File(context.cacheDir, DROPS_FOLDER), UUID.randomUUID().toString())
        return try {
            place(target)
            true
        } catch (e: ImageNotReceived) {
            AppLog.w("image not placed: ${e.message}", e)
            tell(e.problem.message)
            false
        } catch (e: PictureNotPlaced) {
            AppLog.e("image not placed", e)
            tell(e.reason)
            false
        } catch (e: IOException) {
            AppLog.e("image not placed: no room for it in the cache", e)
            tell(R.string.picture_drop_not_saved)
            false
        } finally {
            // Not on the IO dispatcher: this also runs when the Document closes mid-drop, and
            // deleting one small file is quick.
            target.delete()
        }
    }
}

@get:StringRes
internal val PictureNotPlaced.reason: Int
    get() = if (pageGone) R.string.picture_drop_page_gone else R.string.picture_drop_not_saved

@get:StringRes
private val ImageProblem.message: Int
    get() =
        when (this) {
            ImageProblem.UNREADABLE -> R.string.picture_drop_unreadable
            ImageProblem.NOT_AN_IMAGE -> R.string.picture_drop_not_image
            ImageProblem.TOO_BIG -> R.string.picture_drop_too_big
        }
