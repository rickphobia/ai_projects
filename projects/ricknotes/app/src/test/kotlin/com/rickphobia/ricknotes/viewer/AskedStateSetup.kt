package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.InkTool
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.scratch.AskedQuestions
import com.rickphobia.ricknotes.core.scratch.AskedQueue
import com.rickphobia.ricknotes.core.scratch.ReceivedItems
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.session.Clock
import com.rickphobia.ricknotes.core.session.Scheduled
import com.rickphobia.ricknotes.core.session.SharedSessions
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File

/** A scratch panel over a real folder, with the study chat, the pen and the clock played by the test. */
internal abstract class AskedStateSetup {
    @get:Rule val temp = TemporaryFolder()
    private val pdf by lazy { temp.newFile("Week 1.pdf") }
    private val asked by lazy { temp.newFolder("Week 1.pdf.scratch", "asked") }

    // Sends run at once. Delayed saves never come: only an explicit save writes.
    private val clock =
        object : Clock {
            override fun nowMs() = NOW

            override fun schedule(
                delayMs: Long,
                task: () -> Unit,
            ) = Scheduled {}.also { if (delayMs == 0L) task() }
        }
    private val views =
        object : ScratchViews {
            override fun load(
                documentPath: String,
                pane: Int,
            ) = null

            override fun save(
                documentPath: String,
                pane: Int,
                view: ScratchView,
            ) = Unit
        }
    private var queue = AskedQueue { NOW }
    protected var penIsBusy = false
    protected var holdsStroke = false

    // Sees nothing of the pen, as when it writes in the other Pane.
    internal val pen = PenNearby(holdsStroke = { holdsStroke }, nowMs = { 0 })
    protected var height = 100f
    protected var whileMeasuring = {}

    internal class Opened(
        val panel: ScratchPanelState,
        val state: AskedState,
    ) {
        val pad: ScratchPad get() = checkNotNull(panel.held).pad

        fun askedOn(id: Int) = pad.question(id).asked?.askedId

        fun waiting() = state.waiting().map { it.id }
    }

    /** Opens the panel as after a restart, or a turned screen if [turned], runs [use] and closes it again. */
    internal fun open(
        turned: Boolean = false,
        use: suspend Opened.() -> Unit,
    ) = runBlocking {
        if (!turned) queue = AskedQueue { NOW }
        val pads = SharedSessions<OpenPad>({ it.pad }, { save -> save() })
        val panel = ScratchPanelState(pdf.path, 0, pads, clock, views) { _, _ -> }
        val received = ReceivedItems(temp.root.toPath().resolve("private"), pdf.toPath())
        val measure: suspend (Any) -> Float = {
            whileMeasuring()
            height
        }
        val folder = AskedQuestions(pdf.toPath(), received.asked, received.skipRecord)
        val state = AskedState(panel, folder, queue, { penIsBusy || pen.keepsWhatShows() }, measure) { _, _ -> }
        val tab = launch(start = CoroutineStart.UNDISPATCHED) { panel.hold() }
        withTimeout(WAIT_MS) { while (panel.held == null) yield() }
        Opened(panel, state).use()
        tab.cancelAndJoin()
    }

    protected fun arrive(id: Long) = File(asked, "$id.md").writeText("Find V.")

    protected fun ScratchPad.write(id: Int) =
        QuestionStroke(this, id).run {
            sample(StrokePoint(10f, 300f, 1f, 0))
            keep(InkTool.Pen(PenColour.BLACK), 1L)
        }

    protected companion object {
        const val WAIT_MS = 5_000L
        const val NOW = 1_766_400_100_000
        const val FIRST = NOW - 20_000
        const val SECOND = NOW - 10_000
    }
}
