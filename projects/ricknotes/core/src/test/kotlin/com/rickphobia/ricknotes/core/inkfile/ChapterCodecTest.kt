package com.rickphobia.ricknotes.core.inkfile

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterCodecTest {
    private val notebook =
        """
        {"formatVersion":3,"pdfPageCount":1,"notebook":"lined","strokes":[],
         "pages":[{"id":"pdf-1"},{"id":"inserted-a","background":"lined"}]}
        """.trimIndent()

    @Test
    fun `Chapter names and first page IDs round trip and remain optional`() {
        val older = InkFileCodec.decode(notebook, "old")
        assertFalse(InkFileCodec.encode(older).contains("chapters"))
        val chapters = """[{"name":"Start","firstPage":"pdf-1"},{"name":"End","firstPage":"inserted-a"}]"""
        val split = InkFileCodec.decode(notebook.dropLast(1) + ""","chapters":$chapters}""", "split")
        val text = InkFileCodec.encode(split)
        assertEquals(Json.parseToJsonElement(chapters), Json.parseToJsonElement(text).jsonObject["chapters"])
        assertEquals(split, InkFileCodec.decode(text, "saved"))
    }

    @Test
    fun `Chapters that can't be used are left out with a reason and the rest of the file reads`() {
        fun starts(vararg ids: String) = ids.joinToString(",", "[", "]") { """{"name":"A","firstPage":"$it"}""" }
        val unsplit = InkFileCodec.decode(notebook, "old")
        assertNull(unsplit.chaptersIgnored)
        val unusable =
            mapOf(
                starts("inserted-a") to "Chapters must start on the first page and follow page order",
                starts("pdf-1", "inserted-a", "pdf-1") to "Chapters must start on the first page and follow page order",
                starts("pdf-1", "missing") to "a Chapter starts on an unknown page",
                """[{"name":"A"}]""" to "Field 'firstPage' is required",
                "null" to "Expected JsonArray",
            )
        unusable.forEach { (chapters, reason) ->
            val read = InkFileCodec.decode(notebook.dropLast(1) + ""","chapters":$chapters}""", "bad")
            assertTrue("${read.chaptersIgnored}", read.chaptersIgnored.orEmpty().startsWith(reason))
            assertEquals(unsplit, read.copy(chaptersIgnored = null))
            assertFalse(InkFileCodec.encode(read).contains("chapters"))
        }
    }

    @Test
    fun `Chapters on a lecture PDF are left out`() {
        val lecture = """{"formatVersion":3,"pdfPageCount":1,"strokes":[],"pages":[{"id":"pdf-1"}],"""
        val read = InkFileCodec.decode(lecture + """"chapters":[{"name":"A","firstPage":"pdf-1"}]}""", "lecture")
        assertEquals(emptyList<Chapter>(), read.chapters)
        assertEquals("only a Notebook can have Chapters", read.chaptersIgnored)
    }
}
