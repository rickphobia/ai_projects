package com.rickphobia.ricknotes.core.session

import java.io.IOException
import java.io.UncheckedIOException
import java.nio.file.Files
import java.nio.file.Path

/**
 * Lists what is in a folder. A seam so tests can make the listing fail the way the disk can: a
 * removed SD card or a sync app holding the folder makes `Files.list` throw an `IOException`, or
 * its stream an `UncheckedIOException` partway through.
 */
internal fun interface FolderListing {
    fun list(folder: Path): List<Path>

    companion object {
        val DISK = FolderListing { folder -> Files.list(folder).use { it.iterator().asSequence().toList() } }
    }
}

/**
 * Lists [folder], throwing [failed]'s error for each way the listing is documented to fail:
 * `IOException` and `SecurityException` from `Files.list`, `UncheckedIOException` from its stream.
 */
internal inline fun <E : Exception> FolderListing.listOr(
    folder: Path,
    failed: (Exception) -> E,
): List<Path> {
    val cause: Exception =
        try {
            return list(folder)
        } catch (e: IOException) {
            e
        } catch (e: UncheckedIOException) {
            e
        } catch (e: SecurityException) {
            e
        }
    throw failed(cause)
}
