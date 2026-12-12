package com.rickphobia.ricknotes.core.session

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
) {
    val inkFile: Path = pdf.resolveSibling("${pdf.fileName}$INK_SUFFIX")
    val fileName: String = inkFile.fileName.toString()

    /** The Ink file's bytes, or null if this Document has none yet, and the file as they were read. */
    fun read(): FileContents = SeenFile.read(inkFile)

    /**
     * The Conflict copies of the Ink file, by name: the files beside it named exactly as a copy of
     * this Ink file in one of [ConflictCopyNames]' forms. FolderSync's naming is recorded in the
     * README. Another Document's Ink file or copy never counts, even when its name starts with this
     * Ink file's name.
     */
    fun conflictCopies(): List<Path> =
        Files.list(inkFile.parent).use { files ->
            files
                .iterator()
                .asSequence()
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
