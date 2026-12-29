package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.inkfile.Chapter
import com.rickphobia.ricknotes.core.inkfile.InkPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import kotlin.math.roundToInt
import kotlin.random.Random

/** Each seed runs independently so a failure reports its setup and the rest still run. */
@RunWith(Parameterized::class)
class RandomCutsTest(
    private val seed: Int,
    private val questions: Boolean,
    private val erase: Boolean,
) {
    @get:Rule val temp = TemporaryFolder()
    private val rng = Random(seed)
    private val setup = if (questions) CutSetup.DOC_AND_QUESTIONS else CutSetup.TWO_DOCS
    private val run by lazy { RandomCutSides(temp.root.toPath(), setup, rng, erase) }
    private val sides get() = run.sides
    private val start by lazy { sides.map { it.ink } }
    private val startTimes by lazy { start.flatMap { it.strokes }.map { it.drawnAtMs } }
    private val startWidths by lazy { start.pictureWidths() }
    private val steps = mutableListOf<String>()

    @Test
    fun `cuts keep one copy or a removal and undo back to the start`() {
        val pages = sides.map { it.pages }
        checkAll()
        // Bias some runs toward a rare interleaving before continuing with unrestricted steps.
        when (rng.nextInt(5)) {
            0 -> revisitRemoval()
            1 -> revisitResize()
        }
        repeat(STEPS) {
            val closed = sides.filterNot { it.shown }
            val before = closed.map { it.snapshot() }
            steps += run.step { side, redo -> history(side, redo) }
            assertEquals(steps.toString(), before, closed.map { it.snapshot() })
            checkAll()
        }

        sides.forEach { it.shown = true }
        while (sides.any { history(it, redo = false) }) checkAll()
        assertEquals(steps.toString(), pages, sides.map { it.pages })
        sides.forEachIndexed { index, side ->
            assertEquals(steps.toString(), start[index].strokes.toSet(), side.ink.strokes.toSet())
            assertEquals(steps.toString(), start[index].pictures.toSet(), side.ink.pictures.toSet())
        }
    }

    private fun revisitResize() {
        val (a, b) = sides.shuffled(rng)
        val stroke = a.ink.strokes.random(rng)
        val ids = InkIds(setOf(stroke.id))
        val page = b.pages.first().id
        b.paste(a, ids, page, PagePoint(200f, 200f))
        val landed = b.ink.strokes.last()
        val pasted = setOf(landed.id)
        assertTrue(b.side.move(pasted, emptySet(), InkLanding(page, null, PageOffset(5f, 5f))))
        assertTrue(b.side.ink.edit { it.edit(pasted, StrokeEdit.Resize(PagePoint(190f, 195f), 1.5f)) })
        assertTrue(history(b, redo = false))
        assertTrue(history(a, redo = false))
        assertTrue(history(a, redo = true))
        assertTrue(history(b, redo = true))
        checkAll()
    }

    private fun revisitRemoval() {
        val b = sides.filter { it.doc != null }.random(rng)
        val a = (sides - b).random(rng)
        val doc = checkNotNull(b.doc)
        val first = b.pages.first().id
        val page = checkNotNull(doc.insertPageAfter(first, PageBackground.BLANK)).id
        checkAll()
        val ink = a.ink
        val stroke = ink.strokes.random(rng)
        val picture = ink.pictures.randomOrNull(rng)
        val ids = InkIds(setOf(stroke.id), setOfNotNull(picture?.id))
        b.paste(a, ids, page, PagePoint(200f, 200f))
        checkAll()
        b.shown = false
        assertFalse(history(a, redo = false))
        b.shown = true
        val pasted =
            b.ink.strokes
                .filter { it.pageId == page }
                .ids()
        if (erase && rng.nextBoolean()) {
            doc.eraseStrokes(pasted)
        } else {
            assertTrue(b.side.move(pasted, emptySet(), InkLanding(first, null, PageOffset(5f, 5f))))
        }
        checkAll()
        assertTrue(doc.removePage(page))
        checkAll()
        assertTrue(history(b, redo = false))
        checkAll()
        assertTrue(history(a, redo = false))
        checkAll()
        b.shown = false
        assertFalse(history(a, redo = true))
        b.shown = true
        assertTrue(history(a, redo = true))
        checkAll()
        assertTrue(history(b, redo = true))
        checkAll()
    }

    private fun history(
        side: CutSide,
        redo: Boolean,
    ): Boolean {
        val before = sides.map { it.snapshot() }
        val ready = side.canRedo()
        val done = if (redo) side.redo() else side.undo()
        steps += "${if (redo) "redo" else "undo"}(${side.name})=$done"
        if (redo) assertEquals(steps.toString(), ready, done)
        if (!done) assertEquals(steps.toString(), before, sides.map { it.snapshot() })
        if (redo && done) {
            val after = sides.map { it.state() }
            assertTrue(steps.toString(), side.undo())
            assertEquals(steps.toString(), before.map { it.state }, sides.map { it.state() })
            assertTrue(steps.toString(), side.redo())
            assertEquals(steps.toString(), after, sides.map { it.state() })
        }
        return done
    }

    private data class State(
        val pages: List<InkPage>,
        val chapters: List<Chapter>,
        val ink: InkPiece,
        val hidden: Set<StrokeId>,
    )

    private fun CutSide.state() = side.ink.read { State(it.pages, it.chapters, ink, it.hiddenStrokes) }

    private data class Snapshot(
        val state: State,
        val undo: List<Change>,
        val redo: List<Change>,
    )

    private fun CutSide.snapshot() = side.ink.read { Snapshot(state(), it.undoSteps.toList(), it.redoSteps.toList()) }

    // Whole widths identify Pictures because paste can introduce rounding errors in right - left.
    private fun List<InkPiece>.pictureWidths() = flatMap { it.pictures }.map { it.widthPt.roundToInt() }

    private fun checkAll() {
        val visible = sides.map { it.ink }
        val times = visible.flatMap { it.strokes }.map { it.drawnAtMs }
        val widths = visible.pictureWidths()
        val context = steps.toString()
        assertEquals("duplicate time $context", times.size, times.toSet().size)
        assertEquals("duplicate Picture $context", widths.size, widths.toSet().size)
        val removed =
            sides.flatMap { side ->
                side.side.ink.read { it.undoSteps.mapNotNull { step -> step.removal() } }
            }
        val accountedTimes = times + removed.flatMap { it.strokes }.map { it.drawnAtMs }
        val accountedWidths = widths + removed.pictureWidths()
        assertTrue("missing start stroke $context", accountedTimes.containsAll(startTimes))
        assertTrue("missing Picture $context", accountedWidths.containsAll(startWidths))
    }

    private fun Change.removal(): InkPiece? =
        when (this) {
            is Change.PageRemoved -> InkPiece(strokes.map { it.value }, pictures.map { it.value })
            is Change.ChaptersChanged -> page?.removal()
            is Change.Erased -> if (erase) piece else null
            is Change.Deleted -> if (erase) InkPiece(emptyList(), listOf(deleted.value)) else null
            else -> null
        }

    companion object {
        private const val RUNS = 50
        private const val STEPS = 40

        @JvmStatic
        @Parameterized.Parameters(name = "seed={0} questions={1} erase={2}")
        fun runs() =
            (1..RUNS).flatMap { seed ->
                listOf(false, true).flatMap { questions ->
                    listOf(false, true).map { erase -> arrayOf<Any>(seed, questions, erase) }
                }
            }
    }
}
