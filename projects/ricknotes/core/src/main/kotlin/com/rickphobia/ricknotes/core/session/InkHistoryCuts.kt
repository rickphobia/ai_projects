package com.rickphobia.ricknotes.core.session

/**
 * Steps after [cut]'s pasting half that carried any of its ink on, oldest first.
 * A [Change.Moved] keeps the ink on the same side under new IDs, so those IDs join the tracked set.
 */
internal fun InkHistory.carriersAfter(cut: PastedCut): List<Change> {
    val start = undoSteps.indexOfLast { it is Change.Half && it.cut === cut }
    val first = undoSteps.getOrNull(start) as? Change.Half
    if (first == null || first.change !is Change.Pasted) return emptyList()
    var carried = first.piece.ids
    val found = mutableListOf<Change>()
    for (i in start + 1 until undoSteps.size) {
        val step = undoSteps[i]
        when {
            step is Change.Moved && step.cut.piece.ids.intersects(carried) -> {
                found.add(step)
                carried += step.pasted.piece.ids
            }

            step is Change.Half && step.change is Change.Erased && step.piece.ids.intersects(carried) -> {
                found.add(step)
            }
        }
    }
    return found
}

internal fun InkHistory.canTakeBack(cut: PastedCut): Boolean =
    undoSteps.halfOf(cut)?.let { havePagesOf(it.piece) } == true

/** True if every page needed to put back what [moved] took away is still here. */
internal fun InkHistory.canTakeBackMoved(moved: Change.Moved): Boolean = havePagesOf(moved.cut.piece)

internal fun InkHistory.canMakeAgain(cut: PastedCut): Boolean {
    val index = redoSteps.indexOfLast { it is Change.Half && it.cut === cut }
    if (index < 0) return false
    val half = redoSteps[index] as Change.Half
    val ready =
        if (half.change is Change.Erased) {
            hasAll(half.piece.ids) && noneAboveNames(index, half.piece.ids)
        } else {
            true
        }
    return havePagesOf(half.piece) && ready
}

/** What this side's half of [cut] took away or put here. */
internal fun InkHistory.idsOf(cut: PastedCut): InkIds =
    (undoSteps.halfOf(cut) ?: redoSteps.halfOf(cut))?.piece?.ids ?: EMPTY_IDS

/**
 * Takes this side's half of [cut] back, also when more was done here since. Later steps forget
 * what it had put here, and steps left empty go.
 */
internal fun InkHistory.takeBack(cut: PastedCut): Boolean {
    val index = undoSteps.indexOfLast { it is Change.Half && it.cut === cut }
    if (index < 0) return false
    val half = undoSteps[index] as Change.Half
    half.undo(content)
    undoSteps.removeAt(index)
    if (half.change is Change.Pasted) forgetAfter(index, half.piece.ids)
    redoSteps.add(half)
    return true
}

/** Takes [moved] back out of its place in the history, forgetting what it pasted in later steps. */
internal fun InkHistory.takeBackMoved(moved: Change.Moved): Boolean {
    val index = undoSteps.indexOfFirst { it === moved }
    if (index < 0) return false
    moved.undo(content)
    undoSteps.removeAt(index)
    forgetAfter(index, moved.pasted.piece.ids)
    redoSteps.add(moved)
    return true
}

internal fun InkHistory.makeAgain(cut: PastedCut): Boolean {
    val index = redoSteps.indexOfLast { it is Change.Half && it.cut === cut }
    if (index < 0) return false
    val half = redoSteps.removeAt(index)
    half.apply(content)
    undoSteps.add(half)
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
            updated == null -> undoSteps.removeAt(i)
            updated === undoSteps[i] -> i++
            else -> {
                undoSteps[i] = updated
                i++
            }
        }
    }
}

private fun InkHistory.hasAll(ids: InkIds): Boolean =
    content.strokes.ids().containsAll(ids.strokes) &&
        content.pictures.mapTo(mutableSetOf()) { it.id }.containsAll(ids.pictures)

// Steps above [index] on the redo stack must be made again before it.
private fun InkHistory.noneAboveNames(
    index: Int,
    ids: InkIds,
): Boolean = (index + 1 until redoSteps.size).none { redoSteps[it].ids().intersects(ids) }

private fun Collection<Change>.halfOf(cut: PastedCut) = filterIsInstance<Change.Half>().lastOrNull { it.cut === cut }
