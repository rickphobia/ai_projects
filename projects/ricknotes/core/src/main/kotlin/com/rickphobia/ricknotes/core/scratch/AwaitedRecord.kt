package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.session.writeSafely
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.file.DirectoryIteratorException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.Path

/** Passes trouble on to [failed], the same kind once: this is looked at every few seconds. */
internal class Troubles(
    private val failed: (Exception) -> Unit,
) {
    private val told = mutableSetOf<String>()

    fun tell(e: Exception) {
        if (told.add("$e")) failed(e)
    }
}

/** The [file] with the taps that wait. One that can't be read counts as empty. */
internal class AwaitedRecord(
    private val file: Path,
    private val troubles: Troubles,
) {
    fun load(): List<Awaited> =
        try {
            json.decodeFromString(Files.readAllBytes(file).decodeToString())
        } catch (_: NoSuchFileException) {
            emptyList()
        } catch (e: IllegalArgumentException) {
            troubles.tell(e)
            emptyList()
        } catch (e: IOException) {
            troubles.tell(e)
            emptyList()
        }

    fun save(taps: List<Awaited>) =
        try {
            Files.createDirectories(file.parent)
            writeSafely(file, json.encodeToString(taps).encodeToByteArray())
        } catch (e: IOException) {
            troubles.tell(e)
        }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}

/** The names of what the study chat wrote for [pdf], which came by the sync or were [received]. It opens no file. */
internal class ItemNames(
    pdf: Path,
    private val received: ReceivedItems,
    private val troubles: Troubles,
) {
    private val pad = ScratchStore(pdf).folder

    /** Null when that can't be told. */
    fun look(): ItemsHere? =
        try {
            val replies = names(Replies.FOLDER, received.replies).mapNotNull(::replyKey)
            ItemsHere(
                replies.groupBy({ it.first }, { it.second }).mapValues { it.value.max() },
                names(AskedQuestions.FOLDER, received.asked).mapNotNull(::askedKey),
                names(Lessons.FOLDER, received.lessons).mapNotNull(::askedKey).distinct(),
            )
        } catch (e: IOException) {
            troubles.tell(e)
            null
        } catch (e: DirectoryIteratorException) {
            troubles.tell(e)
            null
        }

    private fun names(
        folder: String,
        own: Path,
    ): List<String> {
        val synced = pad.resolve(folder).takeIf { Files.isDirectory(pad, NOFOLLOW_LINKS) }
        return listOfNotNull(synced, own).filter { Files.isDirectory(it, NOFOLLOW_LINKS) }.flatMap { path ->
            Files.newDirectoryStream(path).use { files -> files.map { it.fileName.toString() } }
        }
    }
}
