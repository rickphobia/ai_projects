package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.session.FakeClock
import com.rickphobia.ricknotes.core.studyfolder.TreeEdits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class RepliesTest {
    @get:Rule val temp = TemporaryFolder()
    private val pdf by lazy { temp.newFile("Week 1.pdf").toPath() }
    private val pad get() = File(temp.root, "Week 1.pdf.scratch")
    private val folder get() = File(pad, "replies")
    private val replies by lazy { Replies(pdf) }

    private fun put(
        name: String,
        content: String = name,
    ) = File(folder.apply { mkdirs() }, name).apply { writeText(content) }

    private fun saved(id: Int) = File(pad.apply { mkdirs() }, "$id.json").writeText("a Question")

    // A new reader: a test writes again within the same millisecond, which looks unchanged.
    private fun reread() = Replies(pdf).look().replies.single()

    private fun List<Reply>.names() = map { "${it.questionId}-${it.number}" }

    private fun stroke(id: String) =
        Stroke(StrokeId(id), PageId.ofPdfPage(0), Tool.PEN, -1, 2f, 1L, listOf(StrokePoint(10f, 20f, 0.5f, 0)))

    @Test
    fun `no pad and no replies folder is no Reply, and makes neither`() {
        assertEquals(RepliesSeen(), replies.look())
        assertTrue(!pad.exists())
        saved(1)
        assertEquals(RepliesSeen(), replies.look())
        assertTrue(!folder.exists())
    }

    @Test
    fun `Replies sit under their Question, newest last, counted as numbers`() {
        listOf("1-10.png", "1-2.png", "2-1.png", "1-1.md").forEach(::put)
        saved(1)
        saved(2)
        val seen = replies.look()
        assertEquals(listOf("1-1", "1-2", "1-10"), seen.of(1, written = true).names())
        assertEquals(listOf("2-1"), seen.of(2, written = true).names())
        assertEquals(emptyList<Reply>(), seen.loose(listOf(1, 2)) { true })
    }

    @Test
    fun `a picture, a text, or both make one Reply`() {
        listOf("1-1.png", "1-2.md", "1-3.png", "1-3.md").forEach(::put)
        val shapes = replies.look().replies.map { (it.picture != null) to (it.words != null) }
        assertEquals(listOf(true to false, false to true, true to true), shapes)
        val both = replies.look().replies.last()
        assertEquals(
            "1-3.png",
            both.picture
                ?.path
                ?.fileName
                .toString(),
        )
        assertEquals(
            "1-3.md",
            both.words,
        )
    }

    @Test
    fun `names that don't fit, folders and links are passed over`() {
        listOf(
            "1.png",
            "0-1.png",
            "01-1.png",
            "1-01.png",
            "-1-1.png",
            "1-1.PNG",
            "1-1.jpg",
            "1-1.png.tmp",
            ".1-1.png",
            "1-1-1.png",
            "1-1 (1).png",
            "1-1.png.2026-11-23_23.34.39.foldersync.old",
            "9999999999-1.png",
        ).forEach(::put)
        File(folder, "1-2.png").mkdir()
        Files.createSymbolicLink(folder.toPath().resolve("1-3.png"), put("other.txt").toPath())
        assertEquals(RepliesSeen(), replies.look())
    }

    @Test
    fun `a linked replies folder is passed over`() {
        saved(1)
        val other = temp.newFolder("other").apply { resolve("1-1.png").writeText("x") }
        Files.createSymbolicLink(folder.toPath(), other.toPath())
        assertEquals(RepliesSeen(), replies.look())
    }

    @Test
    fun `a Reply without its Question is loose, also once a blank new one takes the number`() {
        listOf("1-1.png", "3-1.png").forEach(::put)
        saved(1)
        val seen = replies.look()
        assertEquals(listOf("3-1"), seen.loose(listOf(1, 2)) { true }.names())
        assertEquals(listOf("3-1"), seen.loose(listOf(1, 2, 3)) { it != 3 }.names())
        assertEquals(emptyList<Reply>(), seen.of(3, written = false))
        // Once written on, or saved by a send, the number is a Question's again.
        assertEquals(listOf("3-1"), seen.of(3, written = true).names())
        saved(3)
        assertEquals(listOf("3-1"), replies.look().of(3, written = false).names())
    }

    @Test
    fun `a file the sync goes on writing is seen as changed`() {
        val picture = put("1-1.png", "half")
        val before = replies.look()
        assertEquals(before, replies.look())
        picture.appendText(" and the rest")
        assertNotEquals(before, replies.look())
    }

    @Test
    fun `an unchanged file is not read again, and an unreadable one is told once and hides no other`() {
        val told = mutableListOf<String>()
        val replies = Replies(pdf) { file, _ -> told += file.path.fileName.toString() }
        val hidden = put("1-1.md", "words")
        put("1-2.md", "more")
        assertTrue(hidden.setReadable(false))
        repeat(2) { assertEquals(listOf(null, "more"), replies.look().replies.map { it.words }) }
        assertEquals(listOf("1-1.md"), told)
    }

    @Test
    fun `writing, sending, renaming and moving never change a Reply`() {
        val clock = FakeClock()
        listOf("1-1.png", "1-1.md", "7-1.png", "odd name").forEach(::put)
        folder.listFiles()?.forEach { it.setLastModified(1_000_000L) }
        val before = contents(folder)
        val open = ScratchPad.open(pdf, clock)
        val id = open.newQuestion()
        open.add(id, stroke("one"))
        open.saveNow()
        open.add(id, stroke("two"))
        open.undo(id)
        open.send(id, ScratchSend.STUCK) { it.getOrThrow() }
        open.saveNow()
        replies.look()
        assertEquals(before, contents(folder))

        temp.newFolder("course")
        val edits = TreeEdits(temp.root.toPath())
        val moved = edits.moveDocument(edits.renameDocument("Week 1.pdf", "Week 2"), "course")
        assertEquals(before, contents(File(temp.root, "$moved.scratch/replies")))
        assertEquals(listOf("1-1", "7-1"), Replies(temp.root.toPath().resolve(moved)).look().replies.names())
    }

    private fun contents(folder: File) =
        checkNotNull(folder.listFiles()).associate { it.name to (it.readText() to it.lastModified()) }

    @Test
    fun `text is read whole, cut when very long, and null when empty`() {
        fun words(content: String) =
            put("1-1.md", content).let {
                reread().words
            }
        assertEquals("Try V = IR.\nThen Ω.", words("Try V = IR.\nThen Ω.\n"))
        assertNull(words(" \n"))
        assertNull(words(""))
        assertEquals("a".repeat(MAX_REPLY_CHARS), words("a".repeat(MAX_REPLY_CHARS)))
        assertEquals("a".repeat(MAX_REPLY_CHARS) + "…", words("a".repeat(MAX_REPLY_CHARS * 3)))
        folder.resolve("1-1.md").writeBytes(byteArrayOf('o'.code.toByte(), 'k'.code.toByte(), -1))
        assertEquals(
            "ok\uFFFD",
            reread().words,
        )
    }

    @Test
    fun `a PNG's size comes from its header, and a broken one has none`() {
        fun size(content: ByteArray): PngSize? {
            put("1-1.png").writeBytes(content)
            return reread().size
        }
        val header = png(1190, 1684)
        assertEquals(PngSize(1190, 1684), size(header))
        assertNull(size(header.copyOf(20)))
        assertNull(size(ByteArray(0)))
        assertNull(size("<html>not a picture, but long enough</html>".toByteArray()))
        assertNull(size(png(0, 10)))
        assertNull(size(png(-5, 10)))
    }

    private fun png(
        width: Int,
        height: Int,
    ): ByteArray =
        java.nio.ByteBuffer
            .allocate(24)
            .putLong(0x0D0A1A0AL or (0x89504E47L shl 32))
            .putInt(13)
            .put("IHDR".toByteArray())
            .putInt(width)
            .putInt(height)
            .array()

    @Test
    fun `a wide picture is decoded smaller, and one too big not at all`() {
        assertEquals(1, PngSize(1190, 1684).sampling())
        assertEquals(1, PngSize(1600, 10_000).sampling())
        assertEquals(4, PngSize(5000, 4000).sampling())
        assertNull("64 MB is the most", PngSize(1600, 10_001).sampling())
        assertNull("a thin strip as wide as the panel", PngSize(1, 5000).sampling())
        assertNull("slow to decode", PngSize(20_000, 20_000).sampling())
        assertNull("no overflow", PngSize(Int.MAX_VALUE, Int.MAX_VALUE).sampling())
    }
}
