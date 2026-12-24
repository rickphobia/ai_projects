package com.rickphobia.ricknotes.start

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.scratch.QueueAnswer
import com.rickphobia.ricknotes.core.scratch.QueueWish
import com.rickphobia.ricknotes.core.scratch.StartWords
import com.rickphobia.ricknotes.core.scratch.StartsChoices
import com.rickphobia.ricknotes.core.scratch.StartsList
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import java.util.concurrent.Executor

/** The [slow] threads that talk to the receiver, and the [main] one, which alone changes what shows. */
internal class WindowThreads(
    private val slow: Executor,
    private val main: Executor,
) {
    fun <T> inTurn(
        slowly: () -> T,
        then: (T) -> Unit,
    ) = slow.execute {
        val result = slowly()
        main.execute { then(result) }
    }
}

/** What the window works with. [last] is slow. [tell] says something when no window shows. */
internal class StartWindowParts(
    val address: () -> ReceiverAddress?,
    val choices: StartsChoices<*>,
    val last: () -> SentStart?,
    val threads: WindowThreads,
    val tell: (note: Int) -> Unit,
    val nowMs: () -> Long = System::currentTimeMillis,
)

/** What the Start window shows and does. Everything here is called and changed on the main thread. */
internal class StartWindow(
    private val parts: StartWindowParts,
) {
    private val choices = parts.choices
    val steady = SteadyList(parts.nowMs)
    val takenOff = TakenOff()

    var isOpen by mutableStateOf(false)
        private set
    var isAsking by mutableStateOf(false)
        private set

    /** What the student picked, while something about it is still to be asked. */
    var wish by mutableStateOf<StartWish?>(null)

    /** The words in the text box. */
    var typed by mutableStateOf("")
        private set

    private var done by mutableStateOf<StartNote?>(null)
    private var state by mutableStateOf<StartNote?>(null)
    private var isChoosing = false

    // On their way to the queue, so that a second tap on a slow connection isn't another entry.
    private val adding = mutableSetOf<QueueWish>()

    /** The newest thing to say, or null. */
    val note: StartNote? get() = done ?: state

    val list: StartsList
        get() {
            val all = steady.rows ?: StartsList()
            return all.copy(queue = all.queue.filterNot { it.id in takenOff.gone })
        }

    fun open() {
        isOpen = true
        done = null
        state = null
        steady.start(choices.kept())
        typed = choices.typed
        val address = parts.address() ?: return
        isAsking = true
        parts.threads.inTurn({ choices.ask(address) to parts.last() }) { (answer, last) ->
            isAsking = false
            steady.show(choices.kept())
            state = answer.note(choices.kept()) ?: last?.note(parts.nowMs())
        }
    }

    fun close() {
        isOpen = false
        settle()
    }

    fun type(words: String) {
        typed = StartWords.typed(words)
        choices.typed = typed
    }

    /** The receiver has [words], so the box is free again, unless something else was typed since. */
    fun sent(words: String?) {
        if (words != null && StartWords.toSend(choices.typed) == words) type("")
    }

    /**
     * The student picked [picked]. It shows as [wish] once it is known whether a Start is still on its
     * way, or, for the queue, that there is room. Another tap before that is the same tap twice.
     */
    fun choose(picked: StartWish) {
        val address = parts.address()
        if (address == null || isChoosing || wish != null) return
        isChoosing = true
        // What he just took off makes room for this, so Undo is over for it.
        val leaving = if (picked.forQueue && choices.isFull) takenOff.settle() else emptySet()
        parts.threads.inTurn({
            val stuck = choices.stuck(address, leaving)
            // From the home screen the window may never have been open, or long ago.
            if (picked.forQueue && (choices.kept() == null || choices.isFull)) choices.ask(address)
            stuck to if (picked.forQueue) null else parts.last()
        }) { (stuck, last) ->
            isChoosing = false
            comeBack(stuck)
            if (picked.forQueue) {
                chosenForQueue(picked)
            } else if (isOpen) {
                wish = picked.copy(again = last?.takeIf { it.asksFirst(picked, parts.nowMs()) }?.start)
            }
        }
    }

    private fun chosenForQueue(picked: StartWish) {
        val now = choices.kept()
        when (now?.isOlder) {
            null -> {
                say(R.string.start_not_added)
            }

            true -> {
                say(R.string.start_no_queue)
            }

            false -> {
                if (!isOpen) steady.start(now)
                if (now.list.isQueueFull) say(R.string.start_queue_full) else wish = picked
            }
        }
    }

    /** Puts [picked], which nothing is left to ask about, in the queue, unless the same is on its way there. */
    fun add(picked: StartWish) {
        val address = parts.address() ?: return
        val queued = picked.queued()
        if (!adding.add(queued)) return
        if (isOpen) done = StartNote(R.string.start_adding)
        parts.threads.inTurn({ choices.add(address, queued) }) { answer ->
            adding.remove(queued)
            if (answer == QueueAnswer.DONE) {
                sent(picked.words)
                steady.show(choices.kept())
            }
            say(answer.words)
        }
    }

    /** Undo is over for [ids]. One that couldn't be taken off comes back. */
    fun settle(ids: Set<String> = takenOff.undoable) {
        val address = parts.address() ?: return
        val leaving = takenOff.settle(ids)
        if (leaving.isEmpty()) return
        steady.moved()
        parts.threads.inTurn({ choices.stuck(address, leaving) }, ::comeBack)
    }

    private fun comeBack(ids: List<String>) {
        if (ids.isEmpty()) return
        ids.forEach(takenOff::comesBack)
        steady.moved()
        say(R.string.start_not_taken_off)
    }

    private fun say(note: Int) = if (isOpen) done = StartNote(note) else parts.tell(note)
}

private val StartsChoices<*>.isFull get() = kept()?.list?.isQueueFull == true

/** Has the receiver take [ids] off the queue. Returns those that couldn't be. Slow. */
private fun StartsChoices<*>.stuck(
    address: ReceiverAddress,
    ids: Set<String>,
) = ids.filter { remove(address, it) != QueueAnswer.DONE }
