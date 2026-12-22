package com.rickphobia.ricknotes.core.scratch

import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.nio.file.Files

/** A PNG's size in pixels, as its header gives it. */
data class PngSize(
    val width: Int,
    val height: Int,
) {
    /**
     * Decode only every how many pixels each way, so it is no wider than the panel needs. Null when it
     * is too big to show even so: memory for it would run out, or a layout can't be that tall.
     */
    fun sampling(): Int? {
        var sample = 1
        while (width / sample > MAX_WIDTH_PX) sample *= 2
        val fits = pixels <= MAX_FILE_PIXELS && pixels / sample / sample <= MAX_DECODED_PIXELS
        return sample.takeIf { fits && height <= width.toLong() * MAX_TALLNESS }
    }

    private val pixels get() = width.toLong() * height

    private companion object {
        const val MAX_WIDTH_PX = 1600

        /** 64 MB in memory: about 10 screens of the panel. */
        const val MAX_DECODED_PIXELS = 16_000_000L

        /** More would keep a processor busy for seconds, whatever is kept of it. */
        const val MAX_FILE_PIXELS = 100_000_000L
        const val MAX_TALLNESS = 20
    }
}

/** The size in this PNG's header, or null if it has none yet or isn't a PNG. */
@Throws(IOException::class)
fun ReplyFile.pngSize(): PngSize? =
    DataInputStream(Files.newInputStream(path)).use { file ->
        try {
            if (file.readLong() != PNG_SIGNATURE) return null
            file.readInt() // The header chunk's length, always 13.
            if (file.readInt() != PNG_HEADER) return null
            PngSize(file.readInt(), file.readInt()).takeIf { it.width > 0 && it.height > 0 }
        } catch (_: EOFException) {
            null
        }
    }

private const val PNG_SIGNATURE = -0x76afb1b8f2f5e5f6L // The bytes 89 50 4E 47 0D 0A 1A 0A.
private const val PNG_HEADER = 0x49484452 // IHDR
