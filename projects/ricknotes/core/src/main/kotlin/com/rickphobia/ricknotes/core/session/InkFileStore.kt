package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.inkfile.InkFile
import com.rickphobia.ricknotes.core.inkfile.InkFileCodec
import com.rickphobia.ricknotes.core.inkfile.InkFileDamaged
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

/**
 * Where a Document's Ink file lives, and how it is read. The Ink file is `<pdf name>.ink.json`
 * beside the PDF. [AutoSave] writes it through [writeSafely], via the hidden
 * `.<pdf name>.ink.json.tmp`, so a crash mid-save leaves the old Ink file whole.
 */
internal class InkFileStore(
    val pdf: Path,
    private val listing: FolderListing = FolderListing.DISK,
    private val reading: FileReading = FileReading.DISK,
) {
    val inkFile: Path = pdf.resolveSibling("${pdf.fileName}$INK_SUFFIX")
    val fileName: String = inkFile.fileName.toString()

    /**
     * The Ink file as read, and its ink, or null if this Document has none yet. [readAgain] gets the
     * first error when only a later read worked.
     *
     * @throws InkFileDamaged if it is there but can't be read.
     */
    fun load(readAgain: (IOException) -> Unit = {}): Pair<FileContents, InkFile?> {
        val contents =
            try {
                SeenFile.read(inkFile, reading, readAgain)
            } catch (e: IOException) {
                throw InkFileDamaged(fileName, "can't read it", e)
            }
        return contents to contents.bytes?.let { InkFileCodec.decode(String(it, Charsets.UTF_8), fileName) }
    }

    /**
     * The Conflict copies of the Ink file, by name: the files beside it named exactly as a copy of
     * this Ink file in one of [ConflictCopyNames]' forms. FolderSync's naming is recorded in the
     * README. Another Document's Ink file or copy never counts, even when its name starts with this
     * Ink file's name.
     */
    fun conflictCopies(): List<Path> = conflictCopies { throw it }

    /** [conflictCopies], with a listing that fails thrown as [failed]'s error (see [scanOr]). */
    fun <E : Exception> conflictCopies(failed: (Exception) -> E): List<Path> =
        listing.scanOr(inkFile.parent, failed) { files ->
            files
                .filter { file ->
                    ConflictCopyNames.isCopyOf(fileName, file.fileName.toString()) &&
                        Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
                }.sortedBy { it.fileName.toString() }
                .toList()
        }

    companion object {
        const val INK_SUFFIX = ".ink.json"
    }
}
