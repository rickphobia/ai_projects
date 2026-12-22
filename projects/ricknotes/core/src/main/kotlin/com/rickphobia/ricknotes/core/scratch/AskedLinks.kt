package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.session.writeSafely
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path

/**
 * Which asked question each Question of the scratch pad [pad] answers: `links/<question-id>.json`.
 * Older apps don't look there, and read the Question without it.
 */
internal class AskedLinks(
    pad: Path,
) {
    private val folder = pad.resolve("links")

    /** The link of Question [id], or null. An unreadable one never costs the ink, so it counts as none. */
    fun read(id: Int): AskedLink? {
        val file = fileFor(id)
        if (!isSafe() || !Files.isRegularFile(file, NOFOLLOW_LINKS)) return null
        return try {
            linkJson.decodeFromString<AskedLink>(Files.readAllBytes(file).decodeToString())
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: IOException) {
            null
        }
    }

    /** Call before the Question is written. One that [isNew] may have the number of one that is gone. */
    @Throws(IOException::class)
    fun save(
        id: Int,
        link: AskedLink?,
        isNew: Boolean,
    ) {
        if (link == null) {
            if (isNew && isSafe()) Files.deleteIfExists(fileFor(id))
            return
        }
        if (!isSafe()) throw IOException("Unexpected link in scratch pad")
        if (read(id) == link) return
        Files.createDirectories(folder)
        writeSafely(fileFor(id), linkJson.encodeToString(link).encodeToByteArray())
    }

    private fun isSafe() = !Files.isSymbolicLink(folder)

    private fun fileFor(id: Int) = folder.resolve("$id.json")
}

private val linkJson = Json { ignoreUnknownKeys = true }
