package com.rickphobia.ricknotes.viewer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.session.PasteSpot
import com.rickphobia.ricknotes.ink.copiedInk

/** The [QuestionPaste] of the Question in [lasso]. */
@Composable
internal fun rememberQuestionPaste(
    scroll: QuestionScroll,
    lasso: QuestionLasso,
    onPaste: () -> Unit,
): QuestionPaste {
    val latest by rememberUpdatedState(onPaste)
    return remember(scroll, lasso) { QuestionPaste(scroll, lasso) { latest() } }
}

/** Pastes ink on the Question [scroll] shows, selected in [lasso]; [onPaste] picks that tool. */
internal class QuestionPaste(
    private val scroll: QuestionScroll,
    private val lasso: QuestionLasso,
    private val onPaste: () -> Unit,
) {
    private val held = HeldPaste()

    /** A finger was held at [point]: offers Paste there if ink was copied. A Question can't hold a picture. */
    fun heldAt(point: ScreenPoint) {
        if (copiedInk.isThere && scroll.pageUnder(point) != null) held.offerAt(point)
    }

    fun at(point: ScreenPoint) {
        val page = scroll.pageUnder(point) ?: return
        // It has no height to keep to: a Question grows down for what is pasted, as it does for writing.
        val spot = PasteSpot(QUESTION_PAGE, page.toPage(point), page.widthPt, heightPt = null)
        val pasted = lasso.copier.paste(spot) ?: return
        onPaste()
        lasso.select(pasted.strokes)
    }

    /** Put it over the Question, filling its view. */
    @Composable
    fun Menu() = held.Menu(::at)
}
