package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.core.ink.PictureFrame
import com.rickphobia.ricknotes.core.ink.PictureId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.scratch.historyState
import com.rickphobia.ricknotes.core.scratch.side
import java.nio.file.Path
import kotlin.random.Random

internal enum class CutSetup { DOC_AND_QUESTIONS, TWO_DOCS }

internal class CutSide(
    val name: String,
    val doc: DocumentSession?,
    val canRedo: () -> Boolean,
    val undo: () -> Boolean,
    val redo: () -> Boolean,
    open: (() -> Boolean) -> InkSide,
) {
    var shown = true
    val side = open { shown }
    val pages get() = side.ink.read { it.pages }
    val ink get() = side.ink.read { InkPiece(it.strokes, it.pictures) }

    fun paste(
        from: CutSide,
        ids: InkIds,
        page: PageId,
        at: PagePoint,
    ) {
        val clip = checkNotNull(InkClip.cut(from.side, ids.strokes, ids.pictures) { from.side })
        val spot = PasteSpot(page, at, 595f, if (doc == null) null else 842f)
        checkNotNull(clip.pasteOn(side, spot, clip.bringImages(side)))
    }
}

internal class RandomCutSides(
    private val folder: Path,
    setup: CutSetup,
    private val rng: Random,
    private val erase: Boolean,
) {
    private val clock = FakeClock()
    private var nextTime = 1L
    private val first = PageId.ofPdfPage(0)
    val sides =
        when (setup) {
            CutSetup.TWO_DOCS -> listOf(document("A"), document("B"))
            CutSetup.DOC_AND_QUESTIONS -> listOf(document("D")) + questions()
        }

    private fun document(name: String): CutSide {
        val pdf = folder.resolve("$name.pdf").also { it.toFile().writeText("pdf") }
        val initial = DocumentSession.open(pdf, 2, clock)
        repeat(2) {
            initial.addStroke(stroke(first))
            // Width identifies a Picture even when a cross-Document paste renames its image.
            val image = folder.resolve("$name$it.png").toFile().apply { writeText("$name$it") }
            initial.placePicture(image.toPath(), "png", first, PictureFrame(20f, 20f, 20f + nextTime, 30f))
        }
        initial.saveNow()
        val doc = DocumentSession.open(pdf, 2, clock)
        return CutSide(name, doc, { doc.canRedo }, doc::undo, doc::redo) { doc.side(it, {}) }
    }

    private fun questions(): List<CutSide> {
        val pdf = folder.resolve("D.pdf")
        val initial = ScratchPad.open(pdf, clock)
        val ids = List(2) { initial.newQuestion().also { id -> repeat(2) { initial.add(id, stroke(first)) } } }
        initial.saveNow()
        val pad = ScratchPad.open(pdf, clock)
        return ids.map { id ->
            CutSide("Q$id", null, { pad.historyState(id).canRedo }, { pad.undo(id) }, { pad.redo(id) }) {
                pad.side(id, it, {})
            }
        }
    }

    private fun stroke(page: PageId): Stroke {
        val time = nextTime++
        val colour = if (time % 2 == 0L) PenColour.RED else PenColour.BLUE
        return Stroke(
            StrokeId("s-$time"),
            page,
            Tool.PEN,
            colour.argb,
            2f,
            time,
            listOf(StrokePoint(20f, 20f, 0.5f, 0), StrokePoint(40f, 30f, 0.8f, 8)),
        )
    }

    private val ops =
        listOf("cut", "cut", "cut", "relocate", "move", "recolour", "write", "undo", "undo", "redo", "redo") +
            listOf("insert", "remove", "toggle", "resize", "reframe") +
            if (erase) listOf("erase", "delete") else emptyList()

    fun step(history: (CutSide, Boolean) -> Unit): String {
        val open = sides.filter { it.shown }
        val op = ops.random(rng)
        val from = open.random(rng)
        if (op == "toggle") {
            val side = sides.firstOrNull { !it.shown } ?: from
            side.shown = !side.shown
            return "shown(${side.name})=${side.shown}"
        }
        val page = from.pages.random(rng).id
        when (op) {
            "undo", "redo" -> {
                history(from, op == "redo")
            }

            "insert" -> {
                from.doc?.insertPageAfter(page, PageBackground.BLANK)
            }

            "remove" -> {
                from.pages
                    .filter { it.inserted }
                    .randomOrNull(rng)
                    ?.let { from.doc?.removePage(it.id) }
            }

            "write" -> {
                from.side.ink.edit { it.add(stroke(page)) }
            }

            else -> {
                inkStep(op, from, open, page)
            }
        }
        return "$op(${from.name})"
    }

    private fun inkStep(
        op: String,
        from: CutSide,
        open: List<CutSide>,
        page: PageId,
    ) {
        val current = from.ink
        val strokes =
            current.strokes
                .shuffled(rng)
                .take(rng.nextInt(1, 3))
                .ids()
        val picture = current.pictures.randomOrNull(rng)?.id
        val pictures = setOfNotNull(picture?.takeIf { strokes.isEmpty() || rng.nextBoolean() })
        val side = from.side
        when (op) {
            "cut" -> {
                val to = open.random(rng)
                if (strokes.isEmpty() && (pictures.isEmpty() || to.doc == null)) return
                val at = PagePoint(150f + rng.nextInt(200), 150f + rng.nextInt(200))
                to.paste(from, InkIds(strokes, pictures), to.pages.random(rng).id, at)
            }

            "relocate" -> {
                val offset = PageOffset(rng.nextInt(20).toFloat(), rng.nextInt(20).toFloat())
                side.move(strokes, pictures, InkLanding(page, null, offset))
            }

            "move" -> {
                val offset = PageOffset(5f + rng.nextInt(10), 5f + rng.nextInt(10))
                side.ink.edit { it.edit(strokes, StrokeEdit.Move(offset)) }
            }

            "recolour" -> {
                side.ink.edit { it.edit(strokes, StrokeEdit.Recolour(PenColour.entries.random(rng))) }
            }

            "resize" -> {
                side.ink.edit { it.edit(strokes, StrokeEdit.Resize(PagePoint(0f, 0f), 0.9f)) }
            }

            "reframe" -> {
                reframe(from, current, picture)
            }

            "erase" -> {
                side.ink.edit { it.erase(strokes) }
            }

            "delete" -> {
                picture?.let { from.doc?.deletePicture(it) }
            }
        }
    }

    private fun reframe(
        from: CutSide,
        current: InkPiece,
        picture: PictureId?,
    ) {
        current.pictures.firstOrNull { it.id == picture }?.let {
            val frame = PictureFrame(it.left + 5f, it.top, it.widthPt, it.heightPt)
            from.doc?.reframePicture(it.id, frame)
        }
    }
}
