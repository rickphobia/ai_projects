package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.inkfile.InkFile
import com.rickphobia.ricknotes.core.inkfile.InkFileCodec
import com.rickphobia.ricknotes.core.inkfile.InkFileDamaged
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * A numbered Question is a single page, measured in PDF points like the ink on a Document. One that
 * answers an [asked] question shows it at the top. That link is a file of its own: an older app
 * refuses a Question file with a field it doesn't know.
 */
data class Question(
    val id: Int,
    val heightPt: Float,
    val strokes: List<Stroke>,
    val asked: AskedLink? = null,
) {
    init {
        require(id > 0)
        require(heightPt.isFinite() && heightPt > 0)
        require(strokes.all { it.pageId == PageId.ofPdfPage(0) })
    }

    /** The strokes in the order they are drawn: highlighter under the pen. */
    fun drawingOrder(): List<Stroke> = strokes.sortedBy { it.tool != Tool.HIGHLIGHTER }
}

// Keep the stroke file readable by InkFileCodec itself. Only the Question's metadata is extra.
internal fun Question.record(): JsonObject {
    val ink = InkFile.empty(1).copy(strokes = strokes)
    val fields = Json.parseToJsonElement(InkFileCodec.encode(ink)).jsonObject
    return JsonObject(fields + ("questionId" to JsonPrimitive(id)) + ("heightPt" to JsonPrimitive(heightPt)))
}

internal fun decodeQuestion(
    id: Int,
    text: String,
    name: String,
): Question =
    try {
        val ink = InkFileCodec.decode(text, name)
        val fields = Json.parseToJsonElement(text).jsonObject
        val height = requireNotNull(fields["heightPt"]).jsonPrimitive.float
        val question = Question(id, height, ink.strokes)
        // Refuse to discard unexpected pages, fields or a mismatched ID on the next save.
        require(question.record() == fields) { "unexpected Question contents" }
        question
    } catch (e: IllegalArgumentException) {
        throw InkFileDamaged(name, "invalid Question", e)
    }
