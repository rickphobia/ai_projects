package com.rickphobia.ricknotes.core.inkfile

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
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
    fun `invalid boundaries never hide pages or create empty Chapters`() {
        val invalid = listOf(listOf("inserted-a"), listOf("pdf-1", "missing"), listOf("pdf-1", "inserted-a", "pdf-1"))
        invalid.forEach { ids ->
            val starts = ids.joinToString { """{"name":"A","firstPage":"$it"}""" }
            assertThrows(InkFileDamaged::class.java) {
                InkFileCodec.decode(notebook.dropLast(1) + ""","chapters":[$starts]}""", "invalid")
            }
        }
    }
}
