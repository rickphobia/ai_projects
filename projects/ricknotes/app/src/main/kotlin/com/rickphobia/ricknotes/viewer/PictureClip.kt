package com.rickphobia.ricknotes.viewer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.logging.AppLog
import com.rickphobia.ricknotes.snip.SNIP_PIXELS_PER_PT
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

// Must match res/xml/shared_files.xml.
private const val COPIED_FOLDER = "copied"

/** A picture to paste: where it is, and how big its pixels may be on a page. */
internal class PictureToPaste(
    val uri: Uri,
    val pointsPerPixel: Float = 1f,
)

/** The picture on Android's clipboard, if there is one. */
internal interface PictureClip {
    /** Whether there is one to paste, from the clip's description: asking shows no Android notice. */
    val holdsPicture: Boolean

    /** When what it holds was copied, in this app or another; asking shows no notice either. */
    val copiedMs: Long

    /** The picture, or null if there is none. Android tells the student the app read the clipboard. */
    fun read(): PictureToPaste?

    /**
     * Puts [png] on the clipboard, for this app and others to paste.
     *
     * @throws IOException if it can't be written; the clipboard stays as it was then.
     */
    suspend fun put(png: ByteArray)
}

internal class AndroidPictureClip(
    private val context: Context,
) : PictureClip {
    private val clipboard = context.getSystemService(ClipboardManager::class.java)

    override val holdsPicture: Boolean get() = clipboard.primaryClipDescription?.hasMimeType("image/*") == true

    override val copiedMs: Long get() = clipboard.primaryClipDescription?.timestamp ?: 0

    override fun read(): PictureToPaste? {
        val clip = clipboard.primaryClip ?: return null
        val uri = (0 until clip.itemCount).firstNotNullOfOrNull { clip.getItemAt(it).uri }
        // Only a copied area is ever put on the clipboard under this app's own links.
        val ours = uri?.authority == "${context.packageName}.files"
        return uri?.let { if (ours) PictureToPaste(it, 1 / SNIP_PIXELS_PER_PT) else PictureToPaste(it) }
    }

    // The clipboard holds only a link, so the file stays until the next copy takes its place.
    override suspend fun put(png: ByteArray) =
        withContext(Dispatchers.IO) {
            val folder = File(context.cacheDir, COPIED_FOLDER)
            val file = File(folder, "${UUID.randomUUID()}.png")
            folder.mkdirs()
            file.writeBytes(png)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            val label = context.getString(R.string.app_name)
            clipboard.setPrimaryClip(ClipData.newUri(context.contentResolver, label, uri))
            folder.listFiles()?.filter { it != file }?.forEach { it.delete() }
            AppLog.i("copied a picture: ${png.size} bytes")
        }
}
