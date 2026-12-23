package com.rickphobia.ricknotes.core.session

import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.FileTime
import java.security.MessageDigest

/** A file's bytes, or null when there was no file, and the file as they were read from it. */
internal class FileContents(
    val bytes: ByteArray?,
    val seen: SeenFile,
) {
    /**
     * The bytes of a file that must be there, named [fileName] in the error.
     *
     * @throws NoSuchFileException if there was no file.
     */
    fun existing(fileName: String): ByteArray = bytes ?: throw NoSuchFileException(fileName)
}

/**
 * A file as the app last read it or wrote it: its size and modified time, and a digest of its
 * bytes. A save compares it with the file on disk, so a file the sync app replaced since is kept as
 * a Conflict copy instead of being written over.
 */
internal class SeenFile private constructor(
    // Null when there was no file.
    private val stamp: Stamp?,
    private val digest: ByteArray?,
) {
    // The modified time at the filesystem's own precision (nanoseconds on the tablet's ext4 and
    // f2fs), not cut to milliseconds: a same-size file written in the same millisecond as the
    // app's save would otherwise look unchanged.
    private data class Stamp(
        val size: Long,
        val modified: FileTime,
    )

    /**
     * True if [file] on disk is no longer what the app last read or wrote: it appeared, vanished,
     * or has other bytes. A file whose size and time are the same counts as unchanged without being
     * read; one whose size or time changed is read and counts as changed only if its bytes did, so
     * a sync app that only touches the time makes no Conflict copy.
     *
     * @throws java.io.IOException if the file can't be checked: then nothing should be written.
     */
    fun changedOn(file: Path): Boolean {
        val now = stampOf(file)
        return when {
            now == stamp -> false
            now == null || stamp == null || digest == null -> true
            else -> !digestOf(readOrNull(file) ?: return true).contentEquals(digest)
        }
    }

    companion object {
        private const val DIGEST = "SHA-256"

        /**
         * Reads [file], or finds there is none. Its size and time are taken before its bytes, so a
         * change made while reading shows as a different time and is then settled by the bytes.
         * Bytes that can't be read are read again (see [FileReading]); [readAgain] gets the first
         * error if that worked.
         *
         * @throws java.io.IOException if the file is there but can't be read.
         */
        fun read(
            file: Path,
            reading: FileReading = FileReading.DISK,
            readAgain: (IOException) -> Unit = {},
        ): FileContents {
            val stamp = stampOf(file)
            val bytes = stamp?.let { readOrNull(file, reading, readAgain) }
            return FileContents(bytes, SeenFile(stamp.takeIf { bytes != null }, bytes?.let(::digestOf)))
        }

        /**
         * The file as the app has just written [bytes] to it. If its size and time can't be read,
         * the next check reads its bytes instead: the write itself worked, so it must not fail.
         */
        fun written(
            file: Path,
            bytes: ByteArray,
        ): SeenFile {
            val stamp =
                try {
                    stampOf(file)
                } catch (_: IOException) {
                    null
                }
            return SeenFile(stamp ?: UNKNOWN, digestOf(bytes))
        }

        // Matches no file's size and time, so the bytes decide.
        private val UNKNOWN = Stamp(-1, FileTime.fromMillis(Long.MIN_VALUE))

        private fun stampOf(file: Path): Stamp? =
            try {
                val attributes = Files.readAttributes(file, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
                Stamp(attributes.size(), attributes.lastModifiedTime())
            } catch (_: NoSuchFileException) {
                null
            }

        private fun readOrNull(
            file: Path,
            reading: FileReading = FileReading.DISK,
            readAgain: (IOException) -> Unit = {},
        ): ByteArray? =
            try {
                reading.read(file, readAgain)
            } catch (_: NoSuchFileException) {
                null
            }

        private fun digestOf(bytes: ByteArray): ByteArray = MessageDigest.getInstance(DIGEST).digest(bytes)
    }
}
