package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.scratch.side
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Path
import kotlin.random.Random

/**
 * Seeded random sequences across a Document with two Questions, and across two Documents.
 * Each stroke gets a unique time (`drawnAtMs`), so no time may ever appear twice across all sides.
 */
class RandomCutsTest {
    @get:Rule val temp = TemporaryFolder()

    private class Side(
        val name: String,
        val side: InkSide,
        val pages: List<PageId>,
        val heightPt: Float?,
        val strokes: () -> List<Stroke>,
        val add: (Stroke) -> Unit,
        val erase: (Set<StrokeId>) -> Unit,
        val edit: (Set<StrokeId>, StrokeEdit) -> Unit,
        val undo: () -> Boolean,
        val redo: () -> Boolean,
    )

    @Test
    fun `random cuts without erasing keep every starting stroke once and undo back to the start`() {
        for (setup in listOf(Setup.DOC_AND_QUESTIONS, Setup.TWO_DOCS)) {
            for (seed in 1..RUNS) runSeed(seed.toLong(), setup, allowErase = false)
        }
    }

    @Test
    fun `random cuts with erasing never double a stroke and undo back to the start`() {
        for (setup in listOf(Setup.DOC_AND_QUESTIONS, Setup.TWO_DOCS)) {
            for (seed in 1..RUNS) runSeed(seed.toLong(), setup, allowErase = true)
        }
    }

    private enum class Setup { DOC_AND_QUESTIONS, TWO_DOCS }

    private fun runSeed(
        seed: Long,
        setup: Setup,
        allowErase: Boolean,
    ) {
        val rng = Random(seed)
        val clock = FakeClock()
        var nextTime = 1L
        val folder = temp.newFolder("seed-$setup-$allowErase-$seed").toPath()
        val startTimes = mutableSetOf<Long>()
        val sides = openSides(folder, clock, setup) { nextTime++ }
        sides.forEach { side -> startTimes += side.strokes().map { it.drawnAtMs } }
        val steps = mutableListOf<String>()
        val context = "seed=$seed setup=$setup erase=$allowErase"
        val ops = buildOps(allowErase)

        repeat(STEPS) {
            val op = ops[rng.nextInt(ops.size)]
            val from = sides[rng.nextInt(sides.size)]
            steps += runStep(rng, op, from, sides) { nextTime++ }
            checkAll(sides, startTimes, allowErase, "$context steps=$steps")
        }

        // Undo on all sides until nothing more can be taken back.
        var progressed = true
        while (progressed) {
            progressed = false
            for (side in sides) {
                if (side.undo()) {
                    progressed = true
                    steps += "finalUndo(${side.name})"
                    checkAll(sides, startTimes, allowErase, "$context steps=$steps")
                }
            }
        }
        val finalTimes = sides.flatMap { it.strokes() }.map { it.drawnAtMs }.toSet()
        assertEquals("$context final mismatch steps=$steps", startTimes, finalTimes)
    }

    private fun openSides(
        folder: Path,
        clock: FakeClock,
        setup: Setup,
        nextTime: () -> Long,
    ): List<Side> {
        val page0 = PageId.ofPdfPage(0)
        val page1 = PageId.ofPdfPage(1)
        return when (setup) {
            Setup.DOC_AND_QUESTIONS -> {
                val pdf = folder.resolve("D.pdf").also { it.toFile().writeText("pdf") }
                val doc0 = DocumentSession.open(pdf, 2, clock)
                val pad0 = ScratchPad.open(pdf, clock)
                val q1 = pad0.newQuestion()
                val q2 = pad0.newQuestion()
                repeat(2) { doc0.addStroke(newStroke("init-d-$it", page0, nextTime())) }
                repeat(2) { pad0.add(q1, newStroke("init-q1-$it", page0, nextTime())) }
                repeat(2) { pad0.add(q2, newStroke("init-q2-$it", page0, nextTime())) }
                doc0.saveNow()
                pad0.saveNow()
                val doc = DocumentSession.open(pdf, 2, clock)
                val pad = ScratchPad.open(pdf, clock)
                listOf(
                    docSide("D", doc, listOf(page0, page1)),
                    questionSide("Q1", pad, q1, page0),
                    questionSide("Q2", pad, q2, page0),
                )
            }

            Setup.TWO_DOCS -> {
                val pdfA = folder.resolve("A.pdf").also { it.toFile().writeText("pdf") }
                val pdfB = folder.resolve("B.pdf").also { it.toFile().writeText("pdf") }
                val a0 = DocumentSession.open(pdfA, 2, clock)
                val b0 = DocumentSession.open(pdfB, 2, clock)
                repeat(2) { a0.addStroke(newStroke("init-a-$it", page0, nextTime())) }
                repeat(2) { b0.addStroke(newStroke("init-b-$it", page0, nextTime())) }
                a0.saveNow()
                b0.saveNow()
                listOf(
                    docSide("A", DocumentSession.open(pdfA, 2, clock), listOf(page0, page1)),
                    docSide("B", DocumentSession.open(pdfB, 2, clock), listOf(page0, page1)),
                )
            }
        }
    }

    private fun docSide(
        name: String,
        doc: DocumentSession,
        pages: List<PageId>,
    ) = Side(
        name = name,
        side = doc.side({ true }, {}),
        pages = pages,
        heightPt = 842f,
        strokes = { doc.strokes },
        add = doc::addStroke,
        erase = doc::eraseStrokes,
        edit = doc::editStrokes,
        undo = doc::undo,
        redo = doc::redo,
    )

    private fun questionSide(
        name: String,
        pad: ScratchPad,
        id: Int,
        page: PageId,
    ) = Side(
        name = name,
        side = pad.side(id, { true }, {}),
        pages = listOf(page),
        heightPt = null,
        strokes = { pad.question(id).strokes },
        add = { pad.add(id, it) },
        erase = { pad.erase(id, it) },
        edit = { ids, edit -> pad.edit(id, ids, edit) },
        undo = { pad.undo(id) },
        redo = { pad.redo(id) },
    )

    private fun runStep(
        rng: Random,
        op: String,
        from: Side,
        sides: List<Side>,
        nextTime: () -> Long,
    ): String {
        val current = from.strokes()
        return when {
            op == "write" -> {
                val time = nextTime()
                from.add(newStroke("w-$time", from.pages[rng.nextInt(from.pages.size)], time))
                "write(${from.name},$time)"
            }

            op == "undo" -> {
                "undo(${from.name})=${from.undo()}"
            }

            op == "redo" -> {
                "redo(${from.name})=${from.redo()}"
            }

            current.isEmpty() -> {
                "$op(skip)"
            }

            else -> {
                runInkStep(rng, op, from, sides, current)
            }
        }
    }

    private fun runInkStep(
        rng: Random,
        op: String,
        from: Side,
        sides: List<Side>,
        current: List<Stroke>,
    ): String {
        val picked = pickIds(rng, current)
        return when (op) {
            "cut" -> {
                val to = sides[rng.nextInt(sides.size)]
                val page = to.pages[rng.nextInt(to.pages.size)]
                val clip = checkNotNull(InkClip.cut(from.side, picked) { from.side })
                val at = PagePoint(150f + rng.nextInt(200), 150f + rng.nextInt(200))
                checkNotNull(clip.pasteOn(to.side, PasteSpot(page, at, 595f, to.heightPt)))
                "cut(${from.name}->${to.name},${picked.size})"
            }

            "relocate" -> {
                val page = from.pages[rng.nextInt(from.pages.size)]
                val at = PagePoint(100f + rng.nextInt(300), 100f + rng.nextInt(300))
                val landing = InkLanding.of(page, PageRect(0f, 0f, 50f, 50f), at, 595f, from.heightPt)
                from.side.move(picked, emptySet(), landing)
                "relocate(${from.name},${picked.size})"
            }

            "move" -> {
                from.edit(picked, StrokeEdit.Move(PageOffset(5f + rng.nextInt(10), 5f + rng.nextInt(10))))
                "move(${from.name},${picked.size})"
            }

            "recolour" -> {
                val colour = PenColour.entries[rng.nextInt(PenColour.entries.size)]
                from.edit(picked, StrokeEdit.Recolour(colour))
                "recolour(${from.name},$colour)"
            }

            else -> {
                from.erase(picked)
                "erase(${from.name},${picked.size})"
            }
        }
    }

    private fun pickIds(
        rng: Random,
        strokes: List<Stroke>,
    ): Set<StrokeId> = strokes.shuffled(rng).take(1 + rng.nextInt(minOf(2, strokes.size))).map { it.id }.toSet()

    private fun buildOps(allowErase: Boolean): List<String> =
        listOf("cut", "cut", "cut", "relocate", "move", "recolour", "write", "undo", "undo", "redo", "redo") +
            if (allowErase) listOf("erase", "erase") else emptyList()

    private fun checkAll(
        sides: List<Side>,
        startTimes: Set<Long>,
        allowErase: Boolean,
        context: String,
    ) {
        val allTimes = sides.flatMap { it.strokes() }.map { it.drawnAtMs }
        assertEquals("duplicate time: $allTimes $context", allTimes.size, allTimes.toSet().size)
        if (!allowErase) {
            assertTrue("missing start stroke: $startTimes vs $allTimes $context", allTimes.containsAll(startTimes))
        }
    }

    private fun newStroke(
        id: String,
        page: PageId,
        time: Long,
    ) = Stroke(
        StrokeId(id),
        page,
        Tool.PEN,
        PenColour.BLUE.argb,
        2f,
        time,
        listOf(StrokePoint(20f, 20f, 0.5f, 0), StrokePoint(40f, 30f, 0.8f, 8)),
    )

    private companion object {
        const val RUNS = 100
        const val STEPS = 40
    }
}
