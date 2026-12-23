package com.rickphobia.ricknotes.core.scratch

import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

/**
 * The Questions sent as they are on disk. A marker is written right after its Question, so ink
 * saved since then is newer than every marker the Question has.
 */
internal fun ScratchStore.sentAsSaved(): Set<Int> {
    val sent = folder.resolve("sent")
    if (!Files.isDirectory(sent, NOFOLLOW_LINKS)) return emptySet()
    val lastSent = mutableMapOf<Int, Long>()
    Files.newDirectoryStream(sent, "*.json").use { markers ->
        for (marker in markers.mapNotNull(::arrivedFile)) {
            val name = marker.path.fileName.toString()
            val id = name.substringBefore('-').toIntOrNull() ?: continue
            lastSent[id] = maxOf(marker.modifiedMs, lastSent[id] ?: 0)
        }
    }
    return lastSent
        .filter { (id, sentMs) -> arrivedFile(folder.resolve("$id.json"))?.let { sentMs >= it.modifiedMs } == true }
        .keys
}
