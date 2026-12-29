package com.rickphobia.ricknotes.viewer

import androidx.compose.runtime.derivedStateOf
import com.rickphobia.ricknotes.core.ink.InkTool
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.session.Clock
import com.rickphobia.ricknotes.core.session.InkClip
import com.rickphobia.ricknotes.core.session.PasteSpot
import com.rickphobia.ricknotes.core.session.Scheduled
import com.rickphobia.ricknotes.core.session.SharedSessions
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ScratchPanelStateTest {
    @get:Rule val temp = TemporaryFolder()
    private val pdf by lazy { temp.newFile("Week 1.pdf") }
    private val folder get() = File(temp.root, "Week 1.pdf.scratch")

    // Delayed saves never come: only an explicit save writes.
    private val clock =
        object : Clock {
            override fun nowMs() = 1L

            override fun schedule(
                delayMs: Long,
                task: () -> Unit,
            ) = Scheduled {}
        }
    private val pads = SharedSessions<OpenPad>({ it.pad }, { save -> save() })
    private val kept = mutableMapOf<Pair<String, Int>, ScratchView>()
    private val views =
        object : ScratchViews {
            override fun load(
                documentPath: String,
                pane: Int,
            ) = kept[documentPath to pane]?.let { ScratchView.decode(it.encode()) }

            override fun save(
                documentPath: String,
                pane: Int,
                view: ScratchView,
            ) {
                kept[documentPath to pane] = view
            }
        }

    private fun panel(
        path: String = pdf.path,
        pane: Int = 0,
    ) = ScratchPanelState(path, pane, pads, clock, views) { _, _ -> }

    /** Runs [use] while [panel] holds its pad, or once it has failed to, then lets the Tab go. */
    private fun whileHeld(
        panel: ScratchPanelState,
        use: () -> Unit,
    ) = runBlocking {
        val tab = launch(start = CoroutineStart.UNDISPATCHED) { panel.hold() }
        withTimeout(WAIT_MS) { while (panel.held == null && !panel.failed) yield() }
        use()
        tab.cancelAndJoin()
    }

    private fun ScratchPad.write(
        id: Int,
        y: Float,
    ) = QuestionStroke(this, id).run {
        sample(StrokePoint(10f, y, 1f, 0))
        keep(InkTool.Pen(PenColour.BLACK), 1L)
    }

    @Test
    fun `Question Redo follows the source pad through Undo Redo and close`() {
        val target = OpenPad(temp.newFile("other.pdf").toPath(), clock)
        val number = target.pad.newQuestion()
        val panel = panel()
        val redo = derivedStateOf { target.history(number).canRedo }
        whileHeld(panel) {
            val source = checkNotNull(panel.held)
            source.pad.write(panel.selected, 10f)
            val side = source.side(panel.selected)
            val strokes = source.pad.question(panel.selected).strokes
            val clip = checkNotNull(InkClip.cut(side, setOf(strokes.single().id)) { side })
            val spot = PasteSpot(QUESTION_PAGE, PagePoint(100f, 100f), 595f, null)
            checkNotNull(clip.pasteOn(target.side(number), spot))
            assertTrue(source.history(panel.selected).undo())
            assertTrue(redo.value)
            assertTrue(source.history(panel.selected).undo())
            assertFalse(redo.value)
            source.history(panel.selected).redo()
            assertTrue(redo.value)
        }
        assertFalse(redo.value)
    }

    @Test
    fun `opening the panel and leaving saves nothing`() {
        val panel = panel()
        assertFalse(panel.wanted)
        panel.open()
        whileHeld(panel) {
            assertEquals(1, panel.selected)
            panel.startQuestion()
            assertEquals(1, panel.selected)
        }
        assertFalse(folder.exists())
    }

    @Test
    fun `a pad that closed or fails to load is never the one written to`() {
        val panel = panel()
        panel.open()
        whileHeld(panel) { checkNotNull(panel.held).pad.write(1, 10f) }
        assertNull(panel.held)
        File(folder, "1.json").writeText("damaged")
        whileHeld(panel) {
            assertTrue(panel.failed)
            assertNull(panel.held)
        }
        // Folding a failed panel lets the next opening try again.
        panel.fold()
        assertFalse(panel.wanted)
    }

    @Test
    fun `after a rename nothing goes to the old pad`() {
        val old = panel()
        old.open()
        whileHeld(old) { checkNotNull(old.held).pad.write(1, 10f) }
        val renamed = File(temp.root, "Week 2.pdf")
        val renamedFolder = File(temp.root, "Week 2.pdf.scratch")
        assertTrue(pdf.renameTo(renamed) && folder.renameTo(renamedFolder))
        // The old Tab's panel tries the old name: it holds no pad, so a tap has nothing to write to.
        whileHeld(old) { assertTrue(old.failed) }
        old.startQuestion()
        assertNull(old.held)
        val new = panel(renamed.path)
        new.open()
        whileHeld(new) {
            val pad = checkNotNull(new.held).pad
            pad.write(1, 20f)
            assertEquals(2, pad.question(1).strokes.size)
        }
        assertFalse(folder.exists())
        assertEquals(listOf("1.json"), renamedFolder.list()!!.filter { it.endsWith(".json") })
    }

    @Test
    fun `undo and redo go to the Question showing, while one is`() {
        val panel = panel()
        assertNull(panel.history())
        panel.open()
        whileHeld(panel) {
            val pad = checkNotNull(panel.held).pad
            pad.write(1, 10f)
            panel.startQuestion()
            assertFalse(checkNotNull(panel.history()).canUndo)
            pad.write(2, 10f)
            checkNotNull(panel.history()).undo()
            assertEquals(listOf(1, 0), listOf(1, 2).map { pad.question(it).strokes.size })
            checkNotNull(panel.history()).run { if (canRedo) redo() }
            assertEquals(listOf(1, 1), listOf(1, 2).map { pad.question(it).strokes.size })
            panel.selected = 1
            checkNotNull(panel.history()).undo()
            assertEquals(listOf(0, 1), listOf(1, 2).map { pad.question(it).strokes.size })
            panel.fold()
            assertNull(panel.history())
        }
    }

    @Test
    fun `the panel comes back as it was left`() {
        val place = QuestionPlace(topPt = 123.5f, leftPt = 60f, zoom = 2f)
        val first = panel()
        first.open()
        whileHeld(first) {
            val pad = checkNotNull(first.held).pad
            pad.write(1, 800f)
            first.startQuestion()
            pad.write(2, 10f)
            first.selected = 1
            first.scrolls[1] = place
            first.keepView()
        }
        val open = panel()
        assertTrue(open.expanded && open.wanted)
        whileHeld(open) {
            assertEquals(1, open.selected)
            assertEquals(place, open.scrolls[1])
            open.fold()
            open.keepView()
        }
        val folded = panel()
        assertTrue(folded.wanted)
        assertFalse(folded.expanded)
    }

    @Test
    fun `beside the AI panel the page or the pad shows, and comes back as it was left`() {
        val first = panel()
        first.toggleAi()
        assertTrue(first.showsPage && first.wanted)
        whileHeld(first) {
            first.open()
            assertFalse(first.showsPage)
            first.keepView()
        }
        val again = panel()
        assertTrue(again.aiOpen && !again.showsPage)
        // Off again, both show.
        again.toggleAi()
        assertTrue(again.expanded && again.showsPage)
        views.showPage(pdf.path)
        assertTrue(panel().run { aiOpen && showsPage })
    }

    @Test
    fun `two Panes on one Document each come back as they were left`() {
        val left = panel(pane = 0)
        val right = panel(pane = 1)
        left.open()
        right.open()
        whileHeld(left) {
            checkNotNull(left.held).pad.write(1, 10f)
            left.fold()
            whileHeld(right) {
                right.startQuestion()
                checkNotNull(right.held).pad.write(2, 800f)
                right.scrolls[2] = QuestionPlace(200f)
            }
        }
        left.keepView()
        right.keepView()
        assertEquals(ScratchView(open = false, question = 1), panel(pane = 0).view())
        assertEquals(ScratchView(open = true, question = 2, QuestionPlace(200f)), panel(pane = 1).view())
    }

    @Test
    fun `unreadable views are ignored`() {
        val view = ScratchView(open = true, question = 3, QuestionPlace(12.5f))
        assertEquals(view, ScratchView.decode(view.encode()))
        // As apps from before the AI panel and before the zoom left it.
        assertEquals(view, ScratchView.decode("true;3;12.5"))
        assertEquals(view.copy(aiOpen = true), ScratchView.decode("true;3;12.5;true"))
        val zoomed = view.copy(place = QuestionPlace(12.5f, leftPt = 100f, zoom = 2f))
        assertEquals(zoomed, ScratchView.decode(zoomed.encode()))
        // A zoom or a place at its side that can't be is brought back inside.
        val tooFar = checkNotNull(ScratchView.decode("true;3;12.5;false;9000.0;99.0")).place
        assertEquals(QuestionPlace(12.5f, leftPt = 476f, zoom = ZoomLimits.MAX), tooFar)
        val bad = listOf("", "true;3", "yes;3;1.0", "true;-1;1.0", "true;3;NaN", "true;3;-1.0", "true;3;1.0;4")
        for (text in bad + "true;3;1.0;true;1" + "true;3;1.0;true;0.0;NaN") {
            assertNull(text, ScratchView.decode(text))
        }
    }

    @Test
    fun `a cancelled stroke leaves the page and the next stroke alone`() {
        val pad = ScratchPad.open(pdf.toPath(), clock)
        val id = pad.newQuestion()
        val stroke = QuestionStroke(pad, id)
        stroke.sample(StrokePoint(10f, 835f, 1f, 0))
        stroke.cancel()
        pad.saveNow()
        assertEquals(ScratchPad.START_HEIGHT_PT, pad.question(id).heightPt)
        assertFalse(folder.exists())
        stroke.sample(StrokePoint(10f, 20f, 1f, 0))
        stroke.keep(InkTool.Pen(PenColour.BLACK), 1L)
        assertEquals(ScratchPad.START_HEIGHT_PT, pad.question(id).heightPt)
        assertEquals(
            20f,
            pad
                .question(id)
                .strokes
                .single()
                .points
                .single()
                .y,
        )
        pad.write(id, 835f)
        assertEquals(ScratchPad.START_HEIGHT_PT + ScratchPad.GROW_BY_PT, pad.question(id).heightPt)
    }

    private companion object {
        const val WAIT_MS = 10_000L
    }
}
