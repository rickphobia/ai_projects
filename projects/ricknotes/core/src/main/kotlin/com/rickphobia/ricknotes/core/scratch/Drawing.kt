package com.rickphobia.ricknotes.core.scratch

import java.io.IOException
import java.io.RandomAccessFile

/** The ending of a Lesson's moving drawing: one whole HTML page, which needs no other file. */
internal const val DRAWING = ".html"

/** A bigger page isn't shown: the Lesson's picture is. */
const val MAX_DRAWING_BYTES = 2_000_000L

private const val PAGE_END = "</html>"

// The closing tag and the few line ends an editor may put after it.
private const val TAIL_BYTES = 64

/** Whether all of this page is here, and it isn't too big. A sync still writing it hasn't written its end. */
@Throws(IOException::class)
internal fun ReplyFile.isDrawing(): Boolean {
    if (bytes > MAX_DRAWING_BYTES) return false
    val tail =
        RandomAccessFile(path.toFile(), "r").use { file ->
            val length = file.length()
            file.seek(maxOf(0, length - TAIL_BYTES))
            ByteArray(minOf(length, TAIL_BYTES.toLong()).toInt()).also(file::readFully)
        }
    return tail.decodeToString().endsAsPage()
}

/** The same for a page the receiver sent, before it is a file. */
internal fun String.isDrawing(): Boolean = endsAsPage() && encodeToByteArray().size <= MAX_DRAWING_BYTES

private fun String.endsAsPage() = trimEnd().endsWith(PAGE_END, ignoreCase = true)
