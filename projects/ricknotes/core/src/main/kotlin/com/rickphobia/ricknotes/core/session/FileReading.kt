package com.rickphobia.ricknotes.core.session

import java.io.IOException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path

/**
 * Reads a whole file of the student's notes, again if it can't be read: once after each of
 * [pausesMs]. Tests pass their own pauses, and an [attempt] that fails the way Android's storage can.
 */
internal class FileReading(
    private val pausesMs: List<Long> = PAUSES_MS,
    private val attempt: (Path) -> ByteArray = { Files.readAllBytes(it) },
) {
    /**
     * Reads [file], and tells [readAgain] the first error if only a later attempt worked. A missing
     * file is not read again. Call off the main thread: it may sleep.
     *
     * @throws IOException the last attempt's error, if none worked.
     */
    fun read(
        file: Path,
        readAgain: (IOException) -> Unit = {},
    ): ByteArray {
        var first: IOException? = null
        for (pauseMs in pausesMs) {
            try {
                return attempt(file).also { first?.let(readAgain) }
            } catch (e: NoSuchFileException) {
                throw e
            } catch (e: IOException) {
                first = first ?: e
                Thread.sleep(pauseMs)
            }
        }
        return attempt(file).also { first?.let(readAgain) }
    }

    companion object {
        // The first is no pause: after the app is killed in the middle of a save's rename, Android
        // fails one read of the file, however late it comes, and the next one works. The others are
        // for a fault that needs a moment. Short, because the student may be waiting for the page.
        private val PAUSES_MS = listOf(0L, 50L, 200L)

        val DISK = FileReading()
    }
}
