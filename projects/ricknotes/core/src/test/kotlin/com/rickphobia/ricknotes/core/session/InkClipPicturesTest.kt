package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.Picture
import com.rickphobia.ricknotes.core.ink.PictureFrame
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.scratch.side
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path

/** Ink that is copied, cut and pasted with the Pictures the loop went round. */
class InkClipPicturesTest {
    @get:Rule val temp = TemporaryFolder()

    private class Open(
        val session: DocumentSession,
        var isShown: Boolean = true,
    ) {
        val side = session.side({ isShown }, {})
        val now get() = session.strokes to session.pictures
        val images get() = Files.list(session.assetsFolder).use { files -> files.toList().toSet() }
    }

    private val clock = FakeClock()
    private val first = PageId.ofPdfPage(0)
    private val second = PageId.ofPdfPage(1)
    private val ink =
        Stroke(
            StrokeId("ink"),
            first,
            Tool.PEN,
            -1,
            2f,
            77L,
            listOf(StrokePoint(101f, 101f, 1f, 0), StrokePoint(121f, 111f, 1f, 8)),
        )
    private val one by lazy { document("One.pdf") }
    private val two by lazy { document("Two.pdf") }

    private fun document(name: String) = Open(DocumentSession.open(temp.newFile(name).toPath(), 2, clock))

    private fun image(): Path = temp.newFile().toPath().also { Files.write(it, IMAGE) }

    // The ink's box is (100, 100) to (122, 112); with the Picture it is (100, 100) to (200, 150).
    private fun Open.write(): Picture {
        session.addStroke(ink)
        return session.placePicture(image(), "png", first, PictureFrame(150f, 110f, 50f, 40f))
    }

    private fun Open.copy(picture: Picture) = checkNotNull(InkClip.copy(side, setOf(ink.id), setOf(picture.id)))

    private fun Open.cut(picture: Picture) = checkNotNull(InkClip.cut(side, setOf(ink.id), setOf(picture.id)) { side })

    private fun spot(
        page: PageId = second,
        heightPt: Float? = 842f,
    ) = PasteSpot(page, PagePoint(250f, 325f), 595f, heightPt)

    private fun InkClip.pasteOn(to: Open) = checkNotNull(pasteOn(to.side, spot(), bringImages(to.side)))

    @Test
    fun `a loop with ink and a Picture pastes both on another page, and one Undo takes both back`() {
        val picture = one.write()
        val before = one.now

        val pasted = one.copy(picture).pasteOn(one)

        val copy = pasted.pictures.single()
        assertEquals(picture.copy(id = copy.id, pageId = second, left = 250f, top = 310f), copy)
        assertNotEquals(picture.id, copy.id)
        assertEquals(PageRect(200f, 300f, 222f, 312f), boundsOf(pasted.strokes))
        assertEquals(before.first + pasted.strokes to before.second + copy, one.now)
        assertEquals("one image is enough", 1, one.images.size)
        val after = one.now
        assertTrue(one.session.undo())
        assertEquals(before, one.now)
        assertTrue(one.session.redo())
        assertEquals(after, one.now)
    }

    @Test
    fun `a Cut takes both away in the same step as it puts them down`() {
        val picture = one.write()
        val before = one.now
        val clip = one.cut(picture)
        assertEquals(before, one.now)
        assertEquals(setOf(picture.id), clip.leavingPictures)

        val pasted = clip.pasteOn(one)

        assertEquals(pasted.strokes to pasted.pictures, one.now)
        assertTrue(one.session.undo())
        assertEquals(before, one.now)
    }

    @Test
    fun `ink and a Picture too big for the page get smaller together`() {
        one.session.addStroke(ink)
        val wide = one.session.placePicture(image(), "png", first, PictureFrame(100f, 200f, 1190f, 100f))
        val copy = one.copy(wide).pasteOn(one)
        val box = checkNotNull(InkPiece(copy.strokes, copy.pictures).bounds())
        assertEquals(0f, box.left, 0.01f)
        assertEquals(595f, box.right, 0.01f)
        assertEquals(50f, copy.pictures.single().heightPt, 0.01f)
        assertEquals(1f, copy.strokes.single().widthPt, 0.01f)
    }

    @Test
    fun `in another Document the Picture has its own copy of the image`() {
        val picture = one.write()

        val pasted =
            one
                .copy(picture)
                .pasteOn(two)
                .pictures
                .single()

        assertNotEquals(picture.imageFile, pasted.imageFile)
        assertTrue(pasted.imageFile.endsWith(".png"))
        assertArrayEquals(IMAGE, Files.readAllBytes(two.session.assetsFolder.resolve(pasted.imageFile)))
        assertEquals(1, one.images.size)
        two.session.saveNow()
        assertEquals(listOf(pasted), InkFileStore(two.pdf).load().second?.pictures)
    }

    private val Open.pdf get() = session.assetsFolder.let { it.resolveSibling("$it".removeSuffix(".assets")) }

    @Test
    fun `a Cut to another Document goes and comes back whole from either side`() {
        val picture = one.write()
        val before = one.now
        for (undo in listOf(one.session::undo, two.session::undo)) {
            val pasted = one.cut(picture).pasteOn(two)
            assertEquals(emptyList<Stroke>() to emptyList<Picture>(), one.now)
            assertEquals(pasted.strokes to pasted.pictures, two.now)
            assertTrue(undo())
            assertEquals(before, one.now)
            assertEquals(emptyList<Stroke>() to emptyList<Picture>(), two.now)
        }
        assertTrue(two.session.redo())
        assertTrue(one.now.second.isEmpty())
        assertEquals(1, two.now.second.size)
    }

    @Test
    fun `Undo from the old side leaves no step for a pasted Picture moved or deleted since`() {
        val picture = one.write()
        val pasted =
            one
                .cut(picture)
                .pasteOn(two)
                .pictures
                .single()
        two.session.reframePicture(pasted.id, PictureFrame(0f, 0f, 50f, 40f))
        two.session.deletePicture(pasted.id)

        assertTrue(one.session.undo())

        assertEquals(listOf(picture), one.session.pictures)
        assertFalse(two.session.canUndo)
    }

    @Test
    fun `nothing is pasted when the image can't come along`() {
        val picture = one.write()
        val clip = one.cut(picture)
        assertNull("not brought", clip.pasteOn(two.side, spot()))
        Files.delete(one.images.single())
        assertThrows(PictureNotPlaced::class.java) { clip.bringImages(two.side) }
        assertEquals(1, one.session.pictures.size)
        assertFalse(two.session.canUndo)
    }

    @Test
    fun `a Question gets only the ink, and a cut Picture stays`() {
        val picture = one.write()
        val pad = ScratchPad.open(one.pdf, clock).also { it.newQuestion() }
        val clip = one.cut(picture)
        val question = pad.side(1, { true }, {})
        assertTrue(clip.bringImages(question).isEmpty())

        val pasted = checkNotNull(clip.pasteOn(question, spot(first, heightPt = null)))

        assertTrue(pasted.leftPictures)
        assertEquals(PagePoint(239f, 319f), checkNotNull(boundsOf(pasted.strokes)).let { PagePoint(it.left, it.top) })
        assertEquals(emptyList<Stroke>() to listOf(picture), one.now)
        assertTrue(pad.undo(1))
        assertEquals(listOf(ink) to listOf(picture), one.now)
    }

    @Test
    fun `cut Pictures are pasted as they are by then, and stay when their Document is closed`() {
        val picture = one.write()
        val clip = one.cut(picture)
        one.session.reframePicture(picture.id, PictureFrame(150f, 110f, 100f, 80f))
        assertEquals(
            100f,
            clip
                .pasteOn(two)
                .pictures
                .single()
                .widthPt,
            0f,
        )
        one.session.undo()

        val again = one.cut(picture)
        one.isShown = false
        val pasted = again.pasteOn(two)
        assertTrue(pasted.staysBehind)
        assertEquals(1, pasted.pictures.size)
        assertEquals(1, one.session.pictures.size)
    }

    @Test
    fun `no Picture is pasted on, or brought back to, a page that is gone`() {
        val inserted = checkNotNull(one.session.insertPageAfter(first, PageBackground.BLANK)).id
        one.session.addStroke(ink)
        val picture = one.session.placePicture(image(), "png", inserted, PictureFrame(1f, 1f, 9f, 9f))
        val clip = one.cut(picture)
        clip.pasteOn(two)
        one.session.removePage(inserted)
        assertFalse(two.session.undo())
        assertEquals(1, two.session.pictures.size)
        assertNull(clip.asCopy().pasteOn(one.side, spot(inserted)))
    }

    private companion object {
        val IMAGE = byteArrayOf(1, 2, 3)
    }
}
