package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.session.HeldBack

/**
 * The Cuts between the Questions of one pad and other sides, while their files don't all have them yet.
 * [unsaved] holds the Questions a save is scheduled for, by ID, and is the lock of all of this.
 * [save] schedules one more, and [saveSoon] saves without waiting.
 */
internal class HandOvers(
    private val unsaved: Map<Int, Question>,
    private val save: (Question) -> Unit,
    val saveSoon: () -> Unit,
) {
    // By Question, what its file still holds of a Cut, and the Question as it shows now.
    private val heldBack = mutableMapOf<Int, HeldBack<StrokeId, Stroke>>()
    private val holding = mutableMapOf<Int, Question>()
    private val waiting = mutableListOf<Pair<Int, () -> Unit>>()

    /** Whether no file holds anything back. */
    val isEmpty: Boolean get() = synchronized(unsaved) { heldBack.isEmpty() }

    operator fun contains(id: Int): Boolean = synchronized(unsaved) { id in heldBack }

    fun changed(question: Question) =
        synchronized(unsaved) {
            if (question.id in heldBack) holding[question.id] = question
        }

    /** What the file of [question] gets: what it shows and what it holds back. */
    fun fileOf(question: Question): Question =
        synchronized(unsaved) {
            heldBack[question.id]?.let { question.copy(strokes = it.with(question.strokes)) } ?: question
        }

    /** These leave Question [id] with its next change, but not its file before [letGo]. */
    fun holdBack(
        id: Int,
        leaving: List<Stroke>,
    ) = synchronized(unsaved) { heldBack.getOrPut(id) { HeldBack { it.id } }.add(leaving) }

    fun letGo(
        id: Int,
        ids: Set<StrokeId>,
    ) = synchronized(unsaved) {
        val held = heldBack[id] ?: return@synchronized
        held.letGo(ids)
        if (!held.isEmpty) return@synchronized
        heldBack.remove(id)
        holding.remove(id)?.let(save)
    }

    /** Runs [action] once every change made so far to Question [id] is on disk. */
    fun whenSaved(
        id: Int,
        action: () -> Unit,
    ) {
        synchronized(unsaved) {
            if (id in unsaved) {
                waiting.add(id to action)
                return
            }
        }
        action()
    }

    /** What waited for the Questions that are saved now, to run without the lock. */
    fun takeSaved(): List<() -> Unit> =
        synchronized(unsaved) {
            val (saved, open) = waiting.partition { it.first !in unsaved }
            waiting.clear()
            waiting.addAll(open)
            saved.map { it.second }
        }
}
