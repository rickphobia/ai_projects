package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId

/**
 * Ink with one undo history and one file, that ink can be cut from and pasted on: a Document's pages, or
 * one Question. [isShown] is false once no Tab has it open, and [changed] tells the app to draw it again.
 * Call it on the main thread.
 */
class InkSide internal constructor(
    internal val ink: SideInk,
    private val isShown: () -> Boolean,
    internal val changed: () -> Unit,
) {
    /** Whether it can be changed now. */
    val takesInk: Boolean get() = isShown() && ink.canChange

    /** Those of [ids] that are here, as they are now. */
    fun strokes(ids: Set<StrokeId>): List<Stroke> = ink.read { all -> all.strokes.filter { it.id in ids } }

    internal val lastStep: Change? get() = ink.read { it.lastStep }
}

/** All pages of this Document as one side, as long as [isShown]. */
fun DocumentSession.side(
    isShown: () -> Boolean,
    changed: () -> Unit,
) = InkSide(ink, isShown, changed)

/** What an [InkSide] needs of its owner, which guards the history and saves its file. */
internal interface SideInk {
    val canChange: Boolean

    fun <T> read(look: (InkHistory) -> T): T

    /** Makes a change and, if [change] says it changed anything, schedules a save. */
    fun edit(change: (InkHistory) -> Boolean): Boolean

    /**
     * As [edit], for a change that takes [ids] off this side because another side has them now. They stay
     * in this side's file until [letGo], so a crash in between leaves them in both files, never in none.
     */
    fun giveUp(
        ids: Set<StrokeId>,
        change: (InkHistory) -> Boolean,
    ): Boolean

    /** The other side has [ids] on disk. Runs on the thread that saved them. */
    fun letGo(ids: Set<StrokeId>)

    /** Runs [action] once every change made so far is on disk. */
    fun whenSaved(action: () -> Unit)

    /** Saves now, without waiting here. */
    fun saveSoon()
}

/** Takes back the last step, on both sides if it is a pasted Cut. False if there is none or it can't be. */
internal fun SideInk.undoLast(): Boolean {
    val step = read { it.lastStep }
    return if (step is Change.Half) step.cut.undo() else edit(InkHistory::undo)
}

/** The other way round. */
internal fun SideInk.redoNext(): Boolean {
    val step = read { it.nextStep }
    return if (step is Change.Half) step.cut.redo() else edit(InkHistory::redo)
}

/** False too when the other side can no longer make its half of a pasted Cut again. */
internal val SideInk.hasRedo: Boolean
    get() =
        when (val step = read { it.nextStep }) {
            null -> false
            is Change.Half -> step.cut.canRedo
            else -> true
        }

/** The strokes a side gave up that its file still holds. Not thread-safe: its owner guards it. */
internal class HeldBack {
    // How often it was given up: the save that ends the first time may come after a quick Undo and Redo gave it
    // up again, and must not end that one too.
    private class Held(
        val stroke: Stroke,
        val times: Int,
    )

    private val strokes = LinkedHashMap<StrokeId, Held>()
    val isEmpty: Boolean get() = strokes.isEmpty()

    fun add(leaving: List<Stroke>) = leaving.forEach { strokes[it.id] = Held(it, (strokes[it.id]?.times ?: 0) + 1) }

    fun letGo(ids: Set<StrokeId>) {
        for (id in ids) {
            val held = strokes[id] ?: continue
            if (held.times == 1) strokes -= id else strokes[id] = Held(held.stroke, held.times - 1)
        }
    }

    /** What the file gets while [now] is what shows. */
    fun with(now: List<Stroke>): List<Stroke> {
        if (isEmpty) return now
        val here = now.mapTo(mutableSetOf()) { it.id }
        return now + strokes.values.map { it.stroke }.filter { it.id !in here }
    }
}

/**
 * A Cut that was pasted on another side: one step for the student, kept as half a step in each side's
 * history. Both halves are taken back and made again together, or not at all. Whichever side gets the
 * ink is saved first, and only then does the other one's file lose it.
 */
internal class PastedCut(
    private val from: InkSide,
    private val to: InkSide,
) {
    val canRedo: Boolean get() = both { it.canMakeAgain(this) }

    /** Takes [leaving] off the one side and puts [placed] on the other; false, changing neither, if it can't. */
    fun make(
        leaving: Set<StrokeId>,
        placed: List<Stroke>,
    ): Boolean {
        if (!to.ink.edit { it.paste(placed, half = this) }) return false
        from.ink.giveUp(leaving) { it.cutAway(leaving, this) }
        handOver(leaving, from, to)
        return true
    }

    fun undo(): Boolean {
        if (!both { it.canTakeBack(this) }) return false
        val pasted = to.ink.read { it.strokesOf(this) }
        from.ink.edit { it.takeBack(this) }
        to.ink.giveUp(pasted) { it.takeBack(this) }
        handOver(pasted, to, from)
        return true
    }

    fun redo(): Boolean {
        if (!canRedo) return false
        val leaving = from.ink.read { it.strokesOf(this) }
        to.ink.edit { it.makeAgain(this) }
        from.ink.giveUp(leaving) { it.makeAgain(this) }
        handOver(leaving, from, to)
        return true
    }

    private fun both(can: (InkHistory) -> Boolean) =
        listOf(from, to).all { side -> side.takesInk && side.ink.read { can(it) } }

    private fun handOver(
        ids: Set<StrokeId>,
        old: InkSide,
        new: InkSide,
    ) {
        new.ink.whenSaved { old.ink.letGo(ids) }
        new.ink.saveSoon()
        old.ink.saveSoon()
        old.changed()
        new.changed()
    }
}

/** A Document's ink as a side: the newest of its histories, guarded by [saving]'s lock like all of the session. */
internal class SessionInk(
    private val saving: AutoSave<*>,
    private val heldBack: HeldBack,
    private val history: () -> InkHistory,
    private val isWritable: () -> Boolean,
) : SideInk {
    override val canChange: Boolean get() = isWritable()

    override fun <T> read(look: (InkHistory) -> T): T = synchronized(saving.lock) { look(history()) }

    override fun edit(change: (InkHistory) -> Boolean): Boolean =
        synchronized(saving.lock) { change(history()).also { changed -> if (changed) saving.changed() } }

    override fun giveUp(
        ids: Set<StrokeId>,
        change: (InkHistory) -> Boolean,
    ): Boolean =
        synchronized(saving.lock) {
            heldBack.add(history().strokes.filter { it.id in ids })
            edit(change)
        }

    override fun letGo(ids: Set<StrokeId>) =
        synchronized(saving.lock) {
            heldBack.letGo(ids)
            saving.changed()
        }

    override fun whenSaved(action: () -> Unit) = saving.whenSaved(action)

    override fun saveSoon() = saving.saveSoon()
}
