package com.rickphobia.ricknotes.core.scratch

import java.io.IOException
import java.nio.file.Files

/** The words in this file, cut at [MAX_REPLY_CHARS], or null if there are none yet. Odd bytes show as �. */
@Throws(IOException::class)
fun ReplyFile.words(): String? =
    Files.newInputStream(path).reader().use { file ->
        val start = CharArray(MAX_REPLY_CHARS + 1)
        var length = 0
        while (length < start.size) {
            val read = file.read(start, length, start.size - length)
            if (read < 0) break
            length += read
        }
        val text = String(start, 0, minOf(length, MAX_REPLY_CHARS)).trim()
        text.ifEmpty { null }?.let { if (length > MAX_REPLY_CHARS) "$it…" else it }
    }

/** About 10 pages: far more than an answer needs, and little enough to lay out at once. */
const val MAX_REPLY_CHARS = 20_000
