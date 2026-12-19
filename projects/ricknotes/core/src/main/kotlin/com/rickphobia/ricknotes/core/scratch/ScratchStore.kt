package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.session.VersionStore
import com.rickphobia.ricknotes.core.session.temporaryFileFor
import com.rickphobia.ricknotes.core.session.writeSafely
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path

/** One pad per Document. Run its reads, saves and sends serially off the UI thread. */
class ScratchStore(
    private val pdf: Path,
) {
    internal val folder = pdf.resolveSibling("${pdf.fileName}$SUFFIX")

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
        if (!Files.notExists(file, NOFOLLOW_LINKS)) {
            val previous = read(question.id, file)
            if (previous == question) return
            refuseLink(folder.resolve(VersionStore.FOLDER))
            VersionStore(file).takeUnlessSame(nowMs)
        }
        refuseLink(temporaryFileFor(file))
        writeSafely(file, question.record().toString().encodeToByteArray())
    }

    /** Publish the signal last. A second send in the same millisecond cannot replace it. */
    fun send(
        question: Question,
        nowMs: Long,
        choice: ScratchSend = ScratchSend.SKIP,
    ) {
        save(question, nowMs)
        val sent = folder.resolve("sent")
        refuseLink(sent)
        Files.createDirectories(sent)
        val marker = sent.resolve("${question.id}-$nowMs.json")
        if (!Files.notExists(marker, NOFOLLOW_LINKS)) throw FileAlreadyExistsException(marker.fileName.toString())
        val record = SendMarker(question.id, question.heightPt, nowMs, choice.kind, choice.confidence)
        refuseLink(temporaryFileFor(marker))
        writeSafely(marker, markerJson.encodeToString(record).encodeToByteArray())
    }

    /** Part 1 markers have neither kind nor Confidence, equivalent to Done then Skip. */
    fun sentChoice(
        questionId: Int,
        timestamp: Long,
    ): ScratchSend {
        checkDocument()
        val sent = folder.resolve("sent")
        refuseLink(sent)
        val file = sent.resolve("$questionId-$timestamp.json")
        if (!Files.isRegularFile(file, NOFOLLOW_LINKS)) throw IOException("Expected a Send marker")
        val record = markerJson.decodeFromString<SendMarker>(Files.readAllBytes(file).decodeToString())
        require(record.questionId == questionId && record.timestamp == timestamp) { "Mismatched Send marker" }
        return ScratchSend.entries.single { it.kind == record.kind && it.confidence == record.confidence }
    }

    private fun read(
        id: Int,
        file: Path,
    ): Question {
        if (!Files.isRegularFile(file, NOFOLLOW_LINKS)) throw IOException("Expected a Question file")
        val text = Files.readAllBytes(file).decodeToString(throwOnInvalidSequence = true)
        return decodeQuestion(id, text, file.fileName.toString())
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

@Serializable
private data class SendMarker(
    val questionId: Int,
    val heightPt: Float,
    val timestamp: Long,
    val kind: String = "done",
    val confidence: Int? = null,
)

private val markerJson =
    Json {
        encodeDefaults = true
        explicitNulls = false
    }
