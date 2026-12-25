package com.rickphobia.ricknotes.core.session

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID

/**
 * An image that couldn't be put in [target], the Document's `.assets` folder or Ink file, so no Picture was placed.
 * [pageGone] when the page it was for was removed meanwhile, and not for a fault in saving it.
 */
class PictureNotPlaced(
    val target: String,
    cause: Exception,
    val pageGone: Boolean = false,
) : Exception("couldn't put the image in $target: ${cause.message}", cause) {
    companion object {
        fun pageGone(target: String) = PictureNotPlaced(target, IllegalStateException("page is gone"), pageGone = true)
    }
}

/**
 * The folder beside a Document that holds its Pictures' images: `<pdf name>.assets`. Images are
 * copied in under new names and never changed or removed, so undo and Versions always find them.
 */
internal class PictureAssets(
    pdf: Path,
) {
    val folder: Path = pdf.resolveSibling("${pdf.fileName}$ASSETS_SUFFIX")

    /**
     * Copies [image] in as [name] through [writeSafely], so a half-written image is never there
     * under its real name. [image] itself is only read.
     *
     * @throws PictureNotPlaced if reading [image] or writing the copy fails.
     */
    fun copyIn(
        image: Path,
        name: String,
    ) {
        try {
            val bytes = Files.readAllBytes(image)
            Files.createDirectories(folder)
            writeSafely(folder.resolve(name), bytes)
        } catch (e: IOException) {
            throw PictureNotPlaced(folder.fileName.toString(), e)
        } catch (e: SecurityException) {
            throw PictureNotPlaced(folder.fileName.toString(), e)
        }
    }

    /**
     * Copies [images], files of other `.assets` folders, in under new names, and gives each one's.
     *
     * @throws PictureNotPlaced as for [copyIn].
     */
    fun bringIn(images: Set<Path>): Map<Path, String> =
        images.associateWith { image ->
            "${UUID.randomUUID()}.${image.fileName.toString().substringAfterLast('.')}".also { copyIn(image, it) }
        }

    companion object {
        const val ASSETS_SUFFIX = ".assets"
    }
}
