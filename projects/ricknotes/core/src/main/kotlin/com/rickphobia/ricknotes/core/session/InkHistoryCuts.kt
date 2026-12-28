package com.rickphobia.ricknotes.core.session

/**
 * Steps after [cut]'s pasting half that carried any of its ink on, oldest first.
 * A [Change.Moved] keeps the ink on the same side under new IDs, so those IDs join the tracked set.
 */
internal fun InkHistory.carriersAfter(cut: PastedCut): List<Change> {
    val start = undoSteps.halfIndex(cut)
    val first = undoSteps.getOrNull(start) as? Change.Half
    if (first == null || first.change !is Change.Pasted) return emptyList()
    var carried = first.piece.ids
    val found = mutableListOf<Change>()
    for (i in start + 1 until undoSteps.size) {
        val step = undoSteps[i]
        val cutIds =
            when (step) {
                is Change.Moved -> step.cut.piece.ids
                is Change.Half -> if (step.change is Change.Erased) step.piece.ids else null
                else -> null
            }
        if (cutIds != null && cutIds.intersects(carried)) {
            found.add(step)
            if (step is Change.Moved) carried += step.pasted.piece.ids
        }
    }
    return found
}

internal fun InkHistory.canTakeBack(cut: PastedCut): Boolean {
    val half = undoSteps.getOrNull(undoSteps.halfIndex(cut)) as? Change.Half
    return half != null && havePagesOf(half.piece)
}

internal fun InkHistory.canMakeAgain(cut: PastedCut): Boolean {
    val index = redoSteps.halfIndex(cut)
    if (index < 0) return false
    val half = redoSteps[index] as Change.Half
    val ready =
        if (half.change is Change.Erased) {
            val ids = half.piece.ids
            val strokeIds = content.strokes.ids()
            val pictureIds = content.pictures.mapTo(mutableSetOf()) { it.id }
            val allHere = strokeIds.containsAll(ids.strokes) && pictureIds.containsAll(ids.pictures)
            // Steps above [index] on the redo stack must be made again before it.
            val noneAbove = (index + 1 until redoSteps.size).none { redoSteps[it].ids().intersects(ids) }
            allHere && noneAbove
        } else {
            true
        }
    return havePagesOf(half.piece) && ready
}

/** What this side's half of [cut] took away or put here. */
internal fun InkHistory.idsOf(cut: PastedCut): InkIds {
    val step =
        undoSteps.getOrNull(undoSteps.halfIndex(cut))
            ?: redoSteps.getOrNull(redoSteps.halfIndex(cut))
    return (step as? Change.Half)?.piece?.ids ?: EMPTY_IDS
}

/**
 * Takes this side's half of [cut] back, also when more was done here since. Later steps forget
 * what it had put here, and steps left empty go.
 */
internal fun InkHistory.takeBack(cut: PastedCut): Boolean {
    val index = undoSteps.halfIndex(cut)
    val half = undoSteps.getOrNull(index) as? Change.Half ?: return false
    val forget = if (half.change is Change.Pasted) half.piece.ids else EMPTY_IDS
    return takeBackAt(index, forget)
}

/** Takes [moved] back out of its place in the history, forgetting what it pasted in later steps. */
internal fun InkHistory.takeBackMoved(moved: Change.Moved): Boolean =
    takeBackAt(undoSteps.indexOfFirst { it === moved }, moved.pasted.piece.ids)

internal fun InkHistory.makeAgain(cut: PastedCut): Boolean {
    val index = redoSteps.halfIndex(cut)
    if (index < 0) return false
    val half = redoSteps.removeAt(index)
    half.apply(content)
    undoSteps.add(half)
    return true
}

private fun InkHistory.takeBackAt(
    index: Int,
    forget: InkIds,
): Boolean {
    if (index < 0) return false
    val step = undoSteps[index]
    step.undo(content)
    undoSteps.removeAt(index)
    forgetAfter(index, forget)
    redoSteps.add(step)
    return true
}

private fun InkHistory.forgetAfter(
    fromIndex: Int,
    ids: InkIds,
) {
    if (ids.isEmpty) return
    // These IDs belonged only to the step just taken back, so their hidden flags go with them.
    content.hiddenStrokes -= ids.strokes
    var i = fromIndex
    while (i < undoSteps.size) {
        val updated = undoSteps[i].without(ids)
        when {
            updated == null -> {
                undoSteps.removeAt(i)
            }

            updated === undoSteps[i] -> {
                i++
            }

            else -> {
                undoSteps[i] = updated
                i++
            }
        }
    }
}

private fun List<Change>.halfIndex(cut: PastedCut): Int = indexOfLast { it is Change.Half && it.cut === cut }
