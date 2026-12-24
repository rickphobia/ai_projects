package com.rickphobia.ricknotes.start

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The queue's entries the student took off, by ID. The receiver hears of one only when Undo is over, so
 * Undo sends nothing and the entry keeps its place. On the main thread only.
 */
internal class TakenOff {
    /** Those Undo still brings back. */
    var undoable by mutableStateOf(emptySet<String>())
        private set

    /** Those the receiver is told of. A list it made before that may still have them. */
    var gone by mutableStateOf(emptySet<String>())
        private set

    fun takeOff(id: String) {
        undoable = undoable + id
    }

    fun undo(id: String) {
        undoable = undoable - id
    }

    /** Undo is over for [ids]. Returns those of them the receiver has to be told of. */
    fun settle(ids: Set<String> = undoable): Set<String> {
        val leaving = ids intersect undoable
        undoable = undoable - leaving
        gone = gone + leaving
        return leaving
    }

    /** The receiver couldn't take [id] off. */
    fun comesBack(id: String) {
        gone = gone - id
    }

    companion object {
        const val UNDO_FOR_MS = 6_000L
    }
}
