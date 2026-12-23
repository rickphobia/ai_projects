package com.rickphobia.ricknotes.core.scratch

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

/** One question by the sync, by the receiver, or by both. */
class AskedQuestionsTest {
    @get:Rule val temp = TemporaryFolder()
    private val pdf by lazy { temp.newFile("Week 1.pdf").toPath() }
    private val synced by lazy { temp.newFolder("Week 1.pdf.scratch", "asked") }
    private val own by lazy { ReceivedItems(temp.newFolder("private").toPath(), pdf) }
    private val png = pngBytes()

    private fun look() = AskedQuestions(pdf, own.asked).look()

    private fun receive(vararg items: NewItem) = own.store(NewItems(1, items.toList()))

    private fun asked(
        id: Long,
        text: String? = "What is Q$id?",
        picture: ByteArray? = png,
    ) = NewItem(NewItem.Kind.ASKED, "$id", text, picture)

    @Test
    fun `synced questions show oldest first, with either file or both`() {
        File(synced, "1000.md").writeText("second")
        File(synced, "999.png").writeBytes(png)
        File(synced, "2000.png").writeBytes(png)
        File(synced, "2000.md").writeText("third")
        val seen = look()
        assertEquals(listOf(999L, 1000L, 2000L), seen.map { it.id })
        assertEquals(listOf(null, "second", "third"), seen.map { it.words })
        assertEquals(listOf(PngSize(600, 200), null, PngSize(600, 200)), seen.map { it.size })
    }

    @Test
    fun `names that don't fit and links are passed over`() {
        for (name in listOf("0.md", "01.md", "5-1.md", "5.txt", ".5.md.tmp", "5 (1).md", "1234567890123456789.md")) {
            File(synced, name).writeText("x")
        }
        Files.createSymbolicLink(synced.toPath().resolve("7.md"), pdf)
        assertEquals(emptyList<Asked>(), look())
    }

    @Test
    fun `the same question by both ways is one, and the app's own copy goes`() {
        receive(asked(1000))
        assertEquals(own.asked, look().single().path())
        File(synced, "1000.png").writeBytes(png)
        File(synced, "1000.md").writeText("What is Q1000?")
        assertEquals(synced.toPath(), look().single().path())
        assertEquals(
            emptyList<String>(),
            own.asked
                .toFile()
                .list()
                .orEmpty()
                .toList(),
        )
        // The receiver has forgotten the cursor and sends it again.
        receive(asked(1000))
        assertEquals(1, look().size)
        assertEquals(
            emptyList<String>(),
            own.asked
                .toFile()
                .list()
                .orEmpty()
                .toList(),
        )
    }

    @Test
    fun `the app's own copy serves until the synced one is all there`() {
        receive(asked(1000))
        val half = File(synced, "1000.png").apply { writeBytes(png.copyOf(png.size - 5)) }
        File(synced, "1000.md").writeText("What")
        val seen = look().single()
        assertEquals(own.asked, seen.path())
        assertEquals("What is Q1000?", seen.words)
        assertArrayEquals("only the study chat writes there", png.copyOf(png.size - 5), half.readBytes())
    }

    @Test
    fun `nothing is made in the scratch pad`() {
        receive(asked(1000))
        look()
        assertFalse(File(temp.root, "Week 1.pdf.scratch").exists())
    }

    @Test
    fun `a renamed Document keeps what was received, and nothing of an earlier one of that name`() {
        val root = temp.newFolder("inbox").toPath()
        val to = pdf.resolveSibling("Week 2.pdf")
        ReceivedItems(root, to).store(NewItems(8, listOf(asked(1))))
        ReceivedItems(root, pdf).store(NewItems(9, listOf(asked(1000))))
        ReceivedItems.renamed(root, pdf, to)
        assertEquals(9L, ReceivedItems(root, to).cursor())
        assertEquals(listOf(1000L), AskedQuestions(to, ReceivedItems(root, to).asked).look().map { it.id })
        assertNull(ReceivedItems(root, pdf).cursor())
    }

    @Test
    fun `a Reply by both ways is one Reply`() {
        receive(NewItem(NewItem.Kind.REPLY, "3-1", "Right.", null))

        fun replies() = Replies(pdf, own.replies).look().replies
        assertEquals("Right.", replies().single().words)
        temp.newFolder("Week 1.pdf.scratch", "replies").resolve("3-1.md").writeText("Right.\n")
        assertEquals("Right.", replies().single().words)
        assertTrue(
            own.replies
                .toFile()
                .list()
                .orEmpty()
                .isEmpty(),
        )
    }

    private fun Asked.path() = checkNotNull(picture).path.parent

    @Test
    fun `one passed over is remembered in the app's own folder, and a damaged record only forgets`() {
        fun questions() = AskedQuestions(pdf, own.asked, own.skipRecord)
        receive(asked(1000), asked(2000))
        assertEquals(emptySet<Long>(), questions().skipped())
        questions().skip(1000)
        questions().skip(2000)
        assertEquals(setOf(1000L, 2000L), questions().skipped())
        assertEquals("still there to be read", 2, questions().look().size)
        assertFalse(File(temp.root, "Week 1.pdf.scratch").exists())
        own.skipRecord.toFile().writeText("damaged")
        assertEquals(emptySet<Long>(), questions().skipped())
    }
}
