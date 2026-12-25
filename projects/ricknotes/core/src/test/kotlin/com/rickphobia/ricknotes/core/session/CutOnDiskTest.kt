package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.PictureFrame
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import com.rickphobia.ricknotes.core.scratch.ScratchStore
import com.rickphobia.ricknotes.core.scratch.side
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path

/** The files after every single thing the save thread does, as a kill there would leave them. */
class CutOnDiskTest {
    @get:Rule val temp = TemporaryFolder()

    private class Place(
        val side: InkSide,
        val saveNow: () -> Unit,
        val undo: () -> Boolean,
        val redo: () -> Boolean,
        val status: () -> SaveStatus,
        val onDisk: () -> List<Stroke>,
    )

    private val inner = FakeClock()

    // What to look at after each task.
    private var look: () -> Unit = {}
    private val clock =
        object : Clock {
            override fun nowMs() = inner.nowMs()

            override fun schedule(
                delayMs: Long,
                task: () -> Unit,
            ) = inner.schedule(delayMs) {
                task()
                look()
            }
        }
    private val page = PageId.ofPdfPage(0)

    private fun stroke(id: String) =
        Stroke(
            StrokeId(id),
            page,
            Tool.PEN,
            -1,
            2f,
            1L,
            listOf(StrokePoint(10f, 10f, 1f, 0), StrokePoint(50f, 60f, 1f, 9)),
        )

    private fun document(pdf: Path): Place {
        val session = DocumentSession.open(pdf, 1, clock)
        session.addStroke(stroke("own-${pdf.fileName}"))
        val side = session.side({ true }, {})
        val onDisk = {
            InkFileStore(pdf)
                .load()
                .second
                ?.strokes
                .orEmpty()
        }
        return Place(side, session::saveNow, session::undo, session::redo, { session.status }, onDisk)
    }

    private fun question(
        pdf: Path,
        pad: ScratchPad,
    ): Place {
        val id = pad.newQuestion()
        pad.add(id, stroke("own-$id"))
        val onDisk = {
            ScratchStore(pdf)
                .questions()
                .firstOrNull { it.id == id }
                ?.strokes
                .orEmpty()
        }
        val side = pad.side(id, { true }, {})
        return Place(side, pad::saveNow, { pad.undo(id) }, { pad.redo(id) }, { pad.status }, onDisk)
    }

    private fun pairs(): Map<String, Pair<Place, Place>> {
        val one = temp.newFile("One.pdf").toPath()
        val two = temp.newFile("Two.pdf").toPath()
        val pad = ScratchPad.open(one, clock)
        val other = ScratchPad.open(two, clock)
        return mapOf(
            "pad to page" to (question(one, pad) to document(one)),
            "page to pad" to (document(two) to question(two, other)),
            "question to question" to (question(one, pad) to question(one, pad)),
            "pad to another pad" to (question(one, pad) to question(two, other)),
            "document to document" to
                (document(temp.newFile("Three.pdf").toPath()) to document(temp.newFile("Four.pdf").toPath())),
        )
    }

    private fun InkSide.put(id: String) = ink.edit { it.add(stroke(id)) }

    private val Place.all get() = side.ink.read { it.strokes }

    private fun settle() = inner.advance(60_000)

    @Test
    fun `a kill at any step of a Cut, its Undo and its Redo leaves the ink somewhere`() {
        for ((name, pair) in pairs()) {
            val (from, to) = pair
            from.side.put("cut-$name")
            settle()
            val id = StrokeId("cut-$name")
            val clip = checkNotNull(InkClip.cut(from.side, setOf(id)) { from.side })
            var pasted = emptySet<StrokeId>()
            var looked = 0
            look = {
                looked++
                val there = from.onDisk().any { it.id == id } || to.onDisk().any { it.id in pasted }
                assertTrue("$name: gone at step $looked", there)
            }
            val steps =
                listOf(
                    { clip.pasteOn(to.side, PasteSpot(page, PagePoint(300f, 300f), 595f, null)) != null },
                    { from.undo() },
                    { to.redo() },
                    { to.undo() },
                    { from.redo() },
                )
            for (step in steps) {
                assertTrue(name, step())
                if (pasted.isEmpty()) pasted = to.all.ids() - from.all.ids() - to.onDisk().ids()
                look()
                settle()
                assertEquals("$name: the old side's file", from.all, from.onDisk())
                assertEquals("$name: the new side's file", to.all, to.onDisk())
                assertEquals(name, listOf(SaveStatus.SAVED, SaveStatus.SAVED), listOf(from.status(), to.status()))
            }
            look = {}
            assertTrue(name, looked > steps.size)
        }
    }

    @Test
    fun `while the new side can't be saved, the old side's file keeps the ink and isn't called saved`() {
        val one = temp.newFile("One.pdf").toPath()
        val from = document(one)
        val to = question(one, ScratchPad.open(one, clock))
        settle()
        // A folder where the Question's temporary file goes makes its save fail.
        val file = one.resolveSibling("One.pdf.scratch").resolve("1.json")
        val before = Files.readAllBytes(file)
        Files.delete(file)
        Files.createDirectory(file)

        val id = from.all.single().id
        val clip = checkNotNull(InkClip.cut(from.side, setOf(id)) { from.side })
        clip.pasteOn(to.side, PasteSpot(page, PagePoint(300f, 300f), 595f, null))
        settle()

        assertTrue(from.all.isEmpty())
        assertEquals(listOf(id), from.onDisk().map { it.id })
        assertEquals(SaveStatus.PENDING, from.status())
        assertEquals(SaveStatus.FAILED, to.status())

        Files.delete(file)
        Files.write(file, before)
        settle()
        assertTrue(from.onDisk().isEmpty())
        assertEquals(2, to.onDisk().size)
        assertEquals(SaveStatus.SAVED, from.status())
    }

    @Test
    fun `a Send of the old Question right after the Cut has only what shows, and its file what is held back`() {
        val one = temp.newFile("One.pdf").toPath()
        val pad = ScratchPad.open(one, clock)
        val from = question(one, pad)
        from.side.put("cut")
        settle()
        val to = document(one)
        val clip = checkNotNull(InkClip.cut(from.side, setOf(StrokeId("cut"))) { from.side })
        clip.pasteOn(to.side, PasteSpot(page, PagePoint(300f, 300f), 595f, 842f))
        var sent = emptyList<Stroke>()
        pad.send(1, ScratchSend.SURE) { sent = it.getOrThrow().question.strokes }
        settle()
        assertEquals(listOf("own-1"), sent.map { it.id.value })
        assertEquals(sent, from.onDisk())
    }

    @Test
    fun `a kill at any step of a Cut with a Picture leaves the Picture in a file whose image is there`() {
        val pdfs = listOf("One.pdf", "Two.pdf").map { temp.newFile(it).toPath() }
        val (from, to) = pdfs.map { DocumentSession.open(it, 1, clock) }
        val image = temp.newFile("image").toPath().also { Files.write(it, byteArrayOf(1, 2, 3)) }
        val picture = from.placePicture(image, "png", page, PictureFrame(20f, 20f, 50f, 50f))
        from.addStroke(stroke("cut"))
        settle()
        val sides = listOf(from, to).map { it.side({ true }, {}) }
        val clip = checkNotNull(InkClip.cut(sides[0], setOf(StrokeId("cut")), setOf(picture.id)) { sides[0] })
        var looked = 0
        look = {
            looked++
            val saved = pdfs.map { pdf -> pdf to InkFileStore(pdf).load().second }
            val there = saved.flatMap { (pdf, file) -> file?.pictures.orEmpty().map { pdf to it } }
            assertTrue("gone at step $looked", there.isNotEmpty())
            for ((pdf, it) in there) {
                assertTrue("no image at step $looked", Files.exists(PictureAssets(pdf).folder.resolve(it.imageFile)))
            }
        }
        val images = clip.bringImages(sides[1])
        val steps =
            listOf(
                { clip.pasteOn(sides[1], PasteSpot(page, PagePoint(300f, 300f), 595f, 842f), images) != null },
                from::undo,
                to::redo,
                to::undo,
                from::redo,
            )
        for (step in steps) {
            assertTrue(step())
            look()
            settle()
            val onDisk =
                pdfs.map {
                    InkFileStore(it)
                        .load()
                        .second
                        ?.pictures
                        .orEmpty()
                }
            assertEquals(listOf(from.pictures, to.pictures), onDisk)
            assertEquals(listOf(SaveStatus.SAVED, SaveStatus.SAVED), listOf(from.status, to.status))
        }
        assertTrue(looked > steps.size)
    }
}
