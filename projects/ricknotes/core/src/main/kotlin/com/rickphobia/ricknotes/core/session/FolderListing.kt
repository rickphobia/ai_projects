package com.rickphobia.ricknotes.core.session

import java.io.IOException
import java.io.UncheckedIOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.stream.Stream

/**
 * Lists what is in a folder, one entry at a time. A seam so tests can make the listing fail the
 * way the disk can: a removed SD card or a sync app holding the folder makes `Files.list` throw an
 * `IOException`, or its stream an `UncheckedIOException` partway through.
 */
internal fun interface FolderListing {
    /** [folder]'s entries, read as the stream is used. The caller closes it. */
    fun open(folder: Path): Stream<Path>

    companion object {
        val DISK = FolderListing { folder -> Files.list(folder) }
    }
}

/**
 * Runs [scan] over [folder]'s entries as they are read and closes the listing, throwing [failed]'s
 * error for each way the listing is documented to fail: `IOException` and `SecurityException` from
 * `Files.list`, `UncheckedIOException` from its stream. [scan] keeps only what it needs: a folder
 * of many thousand files must never be held in memory whole.
 */
internal inline fun <T, E : Exception> FolderListing.scanOr(
    folder: Path,
    failed: (Exception) -> E,
    scan: (Sequence<Path>) -> T,
): T {
    val cause: Exception =
        try {
            return open(folder).use { entries -> scan(entries.iterator().asSequence()) }
        } catch (e: IOException) {
            e
        } catch (e: UncheckedIOException) {
            e
        } catch (e: SecurityException) {
            e
        }
    throw failed(cause)
}
