package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.Picture
import com.rickphobia.ricknotes.core.ink.PictureId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId

/** The items a side gave up that its file still holds. Not thread-safe: its owner guards it. */
internal class HeldBack<ID, T>(
    private val idOf: (T) -> ID,
) {
    // How often it was given up: the save that ends the first time may come after a quick Undo and Redo gave it
    // up again, and must not end that one too.
    private class Held<T>(
        val item: T,
        val times: Int,
    )

    private val items = LinkedHashMap<ID, Held<T>>()
    val isEmpty: Boolean get() = items.isEmpty()

    fun add(leaving: List<T>) = leaving.forEach { items[idOf(it)] = Held(it, (items[idOf(it)]?.times ?: 0) + 1) }

    fun letGo(ids: Set<ID>) {
        for (id in ids) {
            val held = items[id] ?: continue
            if (held.times == 1) items -= id else items[id] = Held(held.item, held.times - 1)
        }
    }

    /** What the file gets while [now] is what shows. */
    fun with(now: List<T>): List<T> {
        if (isEmpty) return now
        val here = now.mapTo(mutableSetOf(), idOf)
        return now + items.values.map { it.item }.filter { idOf(it) !in here }
    }
}

/** What a Document gave up that its Ink file still holds. */
internal class HeldInk {
    val strokes = HeldBack<StrokeId, Stroke> { it.id }
    val pictures = HeldBack<PictureId, Picture> { it.id }
    val isEmpty: Boolean get() = strokes.isEmpty && pictures.isEmpty

    fun add(leaving: InkPiece) {
        strokes.add(leaving.strokes)
        pictures.add(leaving.pictures)
    }

    fun letGo(ids: InkIds) {
        strokes.letGo(ids.strokes)
        pictures.letGo(ids.pictures)
    }
}
