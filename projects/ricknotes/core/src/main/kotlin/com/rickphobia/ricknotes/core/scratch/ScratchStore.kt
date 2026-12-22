package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.inkfile.InkFileDamaged
import com.rickphobia.ricknotes.core.session.AutoSave
import com.rickphobia.ricknotes.core.session.SeenFile
import com.rickphobia.ricknotes.core.session.VersionStore
import com.rickphobia.ricknotes.core.session.temporaryFileFor
import com.rickphobia.ricknotes.core.session.writeSafely
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.charset.CharacterCodingException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path

/** The Question is saved, but the file that tells Claude about it isn't. */
class SendMarkerFailed(
    questionId: Int,
    cause: IOException,
) : IOException("couldn't write the Send marker of Q$questionId: ${cause.message}", cause)

/** One pad per Document. Run its reads, saves and sends serially off the UI thread. */
class ScratchStore(
    private val pdf: Path,
) {
    internal val folder = pdf.resolveSibling("${pdf.fileName}$SUFFIX")
    private val links = AskedLinks(folder)
    private val versions = mutableMapOf<Int, QuestionVersions>()

    /** Only numbered files are Questions. Ignore temporary files, Versions and sync copies. */
    fun questions(): List<Question> {
        checkDocument()
        if (Files.notExists(folder, NOFOLLOW_LINKS)) return emptyList()
        return Files.newDirectoryStream(folder).use { entries ->
            entries
                .mapNotNull { file ->
                    val name = file.fileName.toString()
                    val id = name.substringBefore('.').toIntOrNull()
                    id?.takeIf { it > 0 && name == "$it.json" }
                }.sorted()
                .map { read(it, folder.resolve("$it.json")) }
        }
    }

    fun save(
        question: Question,
        nowMs: Long,
    ) {
        require(nowMs >= 0)
        checkDocument()
        Files.createDirectories(folder)
        val file = folder.resolve("${question.id}.json")
        // Before the Question: ink whose question is unknown would be worse than a link nothing uses.
        links.save(question.id, question.asked, isNew = Files.notExists(file, NOFOLLOW_LINKS))
        val versions = versions.getOrPut(question.id) { QuestionVersions(file) }
        if (!Files.notExists(file, NOFOLLOW_LINKS)) {
            val previous = read(question.id, file)
            if (previous == question) return
            refuseLink(folder.resolve(VersionStore.FOLDER))
            versions.takeIfDue(nowMs)
        }
        refuseLink(temporaryFileFor(file))
        val bytes = question.record().toString().encodeToByteArray()
        writeSafely(file, bytes)
        versions.wrote(bytes)
    }

    /**
     * Publish the signal last. A second send with the same [nowMs] cannot replace it. Throws
     * [SendMarkerFailed] when the Question saved and only the marker didn't.
     */
    fun send(
        question: Question,
        nowMs: Long,
        choice: ScratchSend,
    ) {
        save(question, nowMs)
        try {
            writeMarker(question, nowMs, choice)
        } catch (e: IOException) {
            throw SendMarkerFailed(question.id, e)
        }
    }

    private fun writeMarker(
        question: Question,
        nowMs: Long,
        choice: ScratchSend,
    ) {
        val marker = markerFile(question.id, nowMs)
        Files.createDirectories(marker.parent)
        if (!Files.notExists(marker, NOFOLLOW_LINKS)) throw FileAlreadyExistsException(marker.fileName.toString())
        val askedId = question.asked?.askedId
        val record = SendMarker(question.id, question.heightPt, nowMs, choice.kind, choice.confidence, askedId)
        refuseLink(temporaryFileFor(marker))
        writeSafely(marker, markerJson.encodeToString(record).encodeToByteArray())
    }

    /** Part 1 markers have neither kind nor Confidence, equivalent to Done then Skip. */
    fun sentChoice(
        questionId: Int,
        timestamp: Long,
    ): ScratchSend {
        checkDocument()
        val file = markerFile(questionId, timestamp)
        try {
            val data = markerJson.decodeFromString<SendMarker>(readText(file))
            require(data.questionId == questionId && data.timestamp == timestamp) { "Mismatched Send marker" }
            val choice = ScratchSend.entries.singleOrNull { it.kind == data.kind && it.confidence == data.confidence }
            return requireNotNull(choice) { "Invalid kind or Confidence" }
        } catch (e: CharacterCodingException) {
            throw InkFileDamaged(file.fileName.toString(), "invalid UTF-8 in Send marker", e)
        } catch (e: IllegalArgumentException) {
            throw InkFileDamaged(file.fileName.toString(), "invalid Send marker", e)
        }
    }

    private fun markerFile(
        questionId: Int,
        timestamp: Long,
    ): Path {
        val sent = folder.resolve("sent")
        refuseLink(sent)
        return sent.resolve("$questionId-$timestamp.json")
    }

    private fun read(
        id: Int,
        file: Path,
    ): Question = decodeQuestion(id, readText(file), file.fileName.toString()).copy(asked = links.read(id))

    private fun readText(file: Path): String {
        if (!Files.isRegularFile(file, NOFOLLOW_LINKS)) throw IOException("Expected a regular file: ${file.fileName}")
        return Files.readAllBytes(file).decodeToString(throwOnInvalidSequence = true)
    }

    private fun checkDocument() {
        require(pdf.fileName.toString().endsWith(".pdf", ignoreCase = true))
        if (!Files.isRegularFile(pdf, NOFOLLOW_LINKS)) throw IOException("Missing Document")
        refuseLink(folder)
    }

    private fun refuseLink(path: Path) {
        if (Files.isSymbolicLink(path)) throw IOException("Unexpected link in scratch pad")
    }

    internal companion object {
        private const val SUFFIX = ".scratch"

        fun isPadName(name: String): Boolean = name.endsWith(".pdf$SUFFIX", ignoreCase = true)
    }
}

/**
 * Takes Versions of one Question's [file] as an Ink file gets them: at most every
 * [AutoSave.VERSION_INTERVAL_MS], so saves while the pen keeps writing don't push the older ones
 * out. A file its store didn't write itself always gets one: the Version is the only copy kept of it.
 */
private class QuestionVersions(
    private val file: Path,
) {
    private var written: SeenFile? = null
    private var lastMs: Long? = null

    /** Call before writing over the file. */
    fun takeIfDue(nowMs: Long) {
        val recent = lastMs?.let { nowMs - it < AutoSave.VERSION_INTERVAL_MS } ?: false
        if (recent && written?.changedOn(file) == false) return
        VersionStore(file).takeUnlessSame(nowMs)
        lastMs = nowMs
    }

    fun wrote(bytes: ByteArray) {
        written = SeenFile.written(file, bytes)
    }
}

@Serializable
private data class SendMarker(
    val questionId: Int,
    val heightPt: Float,
    val timestamp: Long,
    val kind: String = "done",
    val confidence: Int? = null,
    val askedId: Long? = null,
)

private val markerJson =
    Json {
        encodeDefaults = true
        explicitNulls = false
    }
