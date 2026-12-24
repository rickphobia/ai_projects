package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.inkfile.InkFileDamaged
import com.rickphobia.ricknotes.core.session.FileReading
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

/** The `sent` folder of the scratch pad [pad]: one small file for each Send, each Next and each Ask, never replaced. */
internal class SendMarkers(
    private val pad: Path,
) {
    fun write(
        question: Question,
        nowMs: Long,
        choice: ScratchSend,
    ) {
        val askedId = question.asked?.askedId
        val record = SendMarker(question.id, question.heightPt, nowMs, choice.kind, choice.confidence, askedId)
        write(sendFile(question.id, nowMs), markerJson.encodeToString(record))
    }

    // Its name starts with no number, so a reader that knows only Sends passes it over.
    fun write(next: SentNext) =
        write(
            file("$NEXT-${next.timestamp}"),
            markerJson.encodeToString(NextMarker(NEXT, next.timestamp, next.questionId, next.after)),
        )

    // Passed over in the same way.
    fun write(sent: SentAsk) {
        val ask = sent.ask
        val record =
            AskMarker(ASK_KIND, sent.timestamp, ask.pageId.value, ask.pageNumber, ask.boxNumbers(), ask.sizeNumbers())
        write(file("$ASK_KIND-${sent.timestamp}"), markerJson.encodeToString(record))
    }

    private fun write(
        marker: Path,
        record: String,
    ) {
        Files.createDirectories(marker.parent)
        if (!Files.notExists(marker, NOFOLLOW_LINKS)) throw FileAlreadyExistsException(marker.fileName.toString())
        refuseLink(temporaryFileFor(marker))
        writeSafely(marker, record.encodeToByteArray())
    }

    /** Part 1 markers have neither kind nor Confidence, equivalent to Done then Skip. */
    fun choice(
        questionId: Int,
        timestamp: Long,
    ): ScratchSend {
        val file = sendFile(questionId, timestamp)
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

    private fun sendFile(
        questionId: Int,
        timestamp: Long,
    ) = file("$questionId-$timestamp")

    private fun file(name: String): Path {
        val sent = pad.resolve("sent")
        refuseLink(sent)
        return sent.resolve("$name.json")
    }
}

/** The kind of a Next, as the kinds in [ScratchSend]. */
const val NEXT = "next"

/** The text of [file], read again if it can't be read; [readAgain] gets the first error if that worked. */
internal fun readText(
    file: Path,
    reading: FileReading = FileReading.DISK,
    readAgain: (IOException) -> Unit = {},
): String {
    if (!Files.isRegularFile(file, NOFOLLOW_LINKS)) throw IOException("Expected a regular file: ${file.fileName}")
    return reading.read(file, readAgain).decodeToString(throwOnInvalidSequence = true)
}

internal fun refuseLink(path: Path) {
    if (Files.isSymbolicLink(path)) throw IOException("Unexpected link in scratch pad")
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

@Serializable
private data class NextMarker(
    val kind: String,
    val timestamp: Long,
    val questionId: Int?,
    val after: Long?,
)

@Serializable
private data class AskMarker(
    val kind: String,
    val timestamp: Long,
    val pageId: String,
    val pageNumber: Int,
    val boxPt: List<Float>?,
    val pageSizePt: List<Float>,
)

/** Left, top, right and bottom, as the contract has them. */
internal fun PageAsk.boxNumbers(): List<Float>? = boxPt?.run { listOf(left, top, right, bottom) }

internal fun PageAsk.sizeNumbers(): List<Float> = listOf(widthPt, heightPt)

private val markerJson =
    Json {
        encodeDefaults = true
        explicitNulls = false
    }
