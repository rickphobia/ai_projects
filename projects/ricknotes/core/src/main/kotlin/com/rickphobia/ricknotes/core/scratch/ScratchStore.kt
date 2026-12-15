package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.session.VersionStore
import com.rickphobia.ricknotes.core.session.temporaryFileFor
import com.rickphobia.ricknotes.core.session.writeSafely
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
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
    ) {
        save(question, nowMs)
        val sent = folder.resolve("sent")
        refuseLink(sent)
        Files.createDirectories(sent)
        val marker = sent.resolve("${question.id}-$nowMs.json")
        if (!Files.notExists(marker, NOFOLLOW_LINKS)) throw FileAlreadyExistsException(marker.fileName.toString())
        val record =
            buildJsonObject {
                put("questionId", question.id)
                put("heightPt", question.heightPt)
                put("timestamp", nowMs)
            }
        refuseLink(temporaryFileFor(marker))
        writeSafely(marker, record.toString().encodeToByteArray())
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
