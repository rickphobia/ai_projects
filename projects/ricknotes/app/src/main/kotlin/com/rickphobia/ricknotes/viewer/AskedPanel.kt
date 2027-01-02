package com.rickphobia.ricknotes.viewer

import android.content.Context
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.adapters.receiver.HttpNewItems
import com.rickphobia.ricknotes.core.scratch.Asked
import com.rickphobia.ricknotes.core.scratch.AskedQuestions
import com.rickphobia.ricknotes.core.scratch.AskedQueue
import com.rickphobia.ricknotes.core.scratch.HearsReceiver
import com.rickphobia.ricknotes.core.scratch.NewItemsPoll
import com.rickphobia.ricknotes.core.scratch.PollPace
import com.rickphobia.ricknotes.core.scratch.ReceivedItems
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import com.rickphobia.ricknotes.logging.AppLog
import com.rickphobia.ricknotes.rest.Breaks
import com.rickphobia.ricknotes.rest.ReceiverKinds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Where what the receiver sent waits for the sync. Out of Android's backup: the sync has it all. */
internal fun receivedFolder(context: Context): File = File(context.noBackupFilesDir, "received")

/**
 * Asks [receiver] again and again until cancelled, or not even once without one. What came shows at
 * the next look, and [hears] gets each answer.
 */
internal suspend fun NewItemsPoll.keepAsking(
    receiver: ReceiverAddress?,
    hears: HearsReceiver = HearsReceiver.Nobody,
) {
    if (receiver == null) return
    val pace = PollPace()
    while (true) {
        val answered = withContext(Dispatchers.IO) { ask(receiver, hears) }
        delay(pace.next(answered))
    }
}

/**
 * The study chat's questions in a scratch panel: watching for them, the badge, and what a page that
 * answers one shows at its top. With no [receiver] nothing is asked for, and only the sync brings them.
 */
internal class AskedPanel private constructor(
    private val state: AskedState,
    private val receiver: ReceiverAddress?,
    private val poll: NewItemsPoll,
    private val pen: PenNearby,
    private val unreadable: String,
    private val folder: () -> AskedQuestions,
) {
    /** Goes round the page, to tell when the pen is at work there. */
    val penWatch: Modifier get() = pen.modifier

    /** Looks and asks while the app is on the screen. [then] runs after each look, as in [AskedState.watch]. */
    @Composable
    fun Watch(
        hears: HearsReceiver,
        then: suspend (Long?) -> Unit,
    ) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(state, lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { state.watch(then) }
                launch { poll.keepAsking(receiver, hears) }
            }
        }
    }

    /**
     * Shows while a question has no page yet, in few letters where it is [narrow]. [current] is read so
     * an edit or another page shows it anew.
     */
    @Composable
    fun Badge(
        current: OpenPad,
        narrow: Boolean,
    ) {
        val waiting = current.revision.let { state.waiting().size }
        if (waiting == 0) return
        val scope = rememberCoroutineScope()
        FilledTonalButton(onClick = { scope.launch { state.openNext() } }) {
            Text(
                when {
                    narrow -> stringResource(R.string.ai_new, waiting)
                    waiting == 1 -> stringResource(R.string.asked_waiting)
                    else -> stringResource(R.string.asked_waiting_many, waiting)
                },
            )
        }
    }

    /** What the page of Question [id] shows at its top, or null for nothing, also until it is read. */
    @Composable
    fun head(
        current: OpenPad,
        id: Int,
    ): AskedHead? {
        val askedId =
            current.revision.let {
                current.pad
                    .question(id)
                    .asked
                    ?.askedId
            } ?: return null
        val seen = state.seen
        val asked = seen?.firstOrNull { it.id == askedId }
        val head by produceState<AskedHead?>(null, askedId, asked, seen == null) {
            if (seen != null) value = AskedHead.load(asked, unreadable).also { state.fits(askedId, it.heightPt) }
        }
        return head
    }

    /** Every asked question read so far, or null until the first look. */
    val seen: List<Asked>? get() = state.seen

    /** When the newest question was asked, 0 if there is none. */
    val latestMs: Long get() = state.seen?.maxOfOrNull { it.id } ?: 0

    /** Next went on from the page showing. */
    suspend fun skip() = state.skip()

    /** The question [askedId] as it is on disk now, for the picture a Send takes along. Slow. */
    fun find(askedId: Long): Asked? = folder().look().firstOrNull { it.id == askedId }

    companion object {
        // By Pane and Document, while the app runs. Touched only on the main thread.
        private val queues = mutableMapOf<Pair<Int, String>, AskedQueue>()

        fun of(
            context: Context,
            tab: DocumentTab,
            panel: ScratchPanelState,
            receiver: ReceiverAddress?,
            received: ReceivedItems,
        ): AskedPanel {
            val pdf = tab.pdf
            val path = File(pdf.path).toPath()
            val folder = {
                AskedQuestions(path, received.asked, received.skipRecord) { file, e ->
                    AppLog.w("couldn't read asked question ${file.path.fileName}", e)
                }
            }
            val pen = PenNearby()
            val breaks = Breaks.of(context)
            val unreadable = context.getString(R.string.asked_unreadable)
            val poll =
                NewItemsPoll(pdf.treePath, received, HttpNewItems(sendThreads), AppLog::i) {
                    ReceiverKinds.known =
                        it
                }
            val height: suspend (Asked) -> Float = { AskedHead.load(it, unreadable).heightPt }
            val queue = queues.getOrPut(tab.pane to pdf.path) { AskedQueue(System::currentTimeMillis) }
            val state = AskedState(panel, folder(), queue, { pen.keepsWhatShows() || breaks.rest != null }, height)
            return AskedPanel(state, receiver, poll, pen, unreadable, folder)
        }
    }
}
