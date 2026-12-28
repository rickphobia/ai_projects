package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.session.AutoSave
import com.rickphobia.ricknotes.core.session.FileReading
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.session.SeenFile
import com.rickphobia.ricknotes.core.session.VersionStore
import com.rickphobia.ricknotes.core.session.temporaryFileFor
import com.rickphobia.ricknotes.core.session.writeSafely
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path

/** The Question is saved, but the file that tells Claude about it isn't. */
class SendMarkerFailed(
    questionId: Int,
    cause: IOException,
) : IOException("couldn't write the Send marker of Q$questionId: ${cause.message}", cause)

/** One pad per Document. Run its reads, saves and sends serially off the UI thread. */
class ScratchStore internal constructor(
    private val pdf: Path,
    private val reading: FileReading,
    private val readAgain: (fileName: String, error: IOException) -> Unit = { _, _ -> },
) {
    constructor(pdf: Path) : this(pdf, FileReading.DISK)

    internal val folder = pdf.resolveSibling("${pdf.fileName}$SUFFIX")
    private val links = AskedLinks(folder)
    private val markers = SendMarkers(folder)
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
            markers.write(question, nowMs, choice)
        } catch (e: IOException) {
            throw SendMarkerFailed(question.id, e)
        }
    }

    /**
     * Publishes a circled Ask for [frozen] at [liftedMs] while saving [current], so writing added after
     * the pen lifted is never overwritten on disk.
     */
    fun askQuestion(
        frozen: Question,
        current: Question,
        boxPt: PageRect,
        liftedMs: Long,
    ) {
        save(current, liftedMs)
        try {
            markers.write(frozen, liftedMs, ScratchSend.ASK, boxPt)
        } catch (e: IOException) {
            throw SendMarkerFailed(frozen.id, e)
        }
    }

    /** Tells the study chat to go on, to stop or of a break. No Question needs to exist yet. */
    fun send(signal: SentSignal) {
        checkDocument()
        markers.write(signal)
    }

    /** Tells the study chat of a question on a page of the Document, whose ink is on disk already. */
    fun send(ask: SentAsk) {
        checkDocument()
        markers.write(ask)
    }

    /** Tells the study chat of a circled question on an item in the AI panel. */
    fun send(ask: SentItemAsk) {
        checkDocument()
        markers.write(ask)
    }

    fun sentChoice(
        questionId: Int,
        timestamp: Long,
    ): ScratchSend {
        checkDocument()
        return markers.choice(questionId, timestamp)
    }

    private fun read(
        id: Int,
        file: Path,
    ): Question {
        val name = file.fileName.toString()
        val text = readText(file, reading) { readAgain("${folder.fileName}/$name", it) }
        return decodeQuestion(id, text, name).copy(asked = links.read(id))
    }

    private fun checkDocument() {
        require(pdf.fileName.toString().endsWith(".pdf", ignoreCase = true))
        if (!Files.isRegularFile(pdf, NOFOLLOW_LINKS)) throw IOException("Missing Document")
        refuseLink(folder)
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
