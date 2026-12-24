package com.rickphobia.ricknotes.core.scratch

import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path

/**
 * The Questions whose answer was sent as it is on disk. A marker is written right after its Question,
 * so ink saved since then is newer than every marker the Question has. The marker of an Ask, or of what a Stop
 * sent along, is no answer.
 */
internal fun ScratchStore.sentAsSaved(): Set<Int> {
    val folder = folder.resolve("sent")
    if (!Files.isDirectory(folder, NOFOLLOW_LINKS)) return emptySet()
    val savedMs = mutableMapOf<Int, Long?>()
    val sent = mutableSetOf<Int>()
    Files.newDirectoryStream(folder, "*.json").use { markers ->
        for (marker in markers.mapNotNull(::arrivedFile)) {
            val name = marker.path.fileName.toString()
            val id = name.substringBefore('-').toIntOrNull()
            if (id == null || id in sent) continue
            val saved = savedMs.getOrPut(id) { arrivedFile(this.folder.resolve("$id.json"))?.modifiedMs }
            // Only a marker as new as its Question is opened, so a long history costs nothing.
            if (saved != null && marker.modifiedMs >= saved && isAnswer(marker.path)) sent += id
        }
    }
    return sent
}

// One that can't be read counts for nothing: Next asking once too often loses no answer.
private fun isAnswer(marker: Path): Boolean =
    try {
        readMarkerKind(marker).run { kind != ASK_KIND && !unfinished }
    } catch (_: IOException) {
        false
    }
