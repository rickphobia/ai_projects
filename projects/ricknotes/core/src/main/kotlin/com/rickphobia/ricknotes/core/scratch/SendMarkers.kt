package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.inkfile.InkFileDamaged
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

/** The `sent` folder of the scratch pad [pad]: one small file for each Send and each Next, never replaced. */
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

internal const val NEXT = "next"

internal fun readText(file: Path): String {
    if (!Files.isRegularFile(file, NOFOLLOW_LINKS)) throw IOException("Expected a regular file: ${file.fileName}")
    return Files.readAllBytes(file).decodeToString(throwOnInvalidSequence = true)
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

private val markerJson =
    Json {
        encodeDefaults = true
        explicitNulls = false
    }
