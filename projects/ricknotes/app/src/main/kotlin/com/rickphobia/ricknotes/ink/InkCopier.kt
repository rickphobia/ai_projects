package com.rickphobia.ricknotes.ink

import android.content.Context
import android.widget.Toast
import androidx.annotation.StringRes
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.session.InkClip
import com.rickphobia.ricknotes.core.session.InkSide
import com.rickphobia.ricknotes.core.session.PasteSpot
import com.rickphobia.ricknotes.logging.AppLog

/**
 * Copies and cuts ink of [side] and pastes ink on it, telling the student what happened with [tell].
 * [find] gives the side at any later time, or null while its Document is closed: a Cut keeps it, so it
 * must hold on to nothing of the screen.
 */
internal class InkCopier(
    private val side: InkSide,
    private val find: () -> InkSide?,
    private val copied: CopiedInk = copiedInk,
    private val tell: (Int) -> Unit,
) {
    /** Copies the strokes with these IDs. [missesPicture]: the loop held a Picture too, which isn't taken. */
    fun copy(
        ids: Set<StrokeId>,
        missesPicture: Boolean = false,
    ) = take(InkClip.copy(side, ids), if (missesPicture) R.string.ink_copied_only else R.string.ink_copied)

    /** As [copy], and a paste takes the strokes away from here. */
    fun cut(
        ids: Set<StrokeId>,
        missesPicture: Boolean = false,
    ) = take(InkClip.cut(side, ids, find), if (missesPicture) R.string.ink_cut_only else R.string.ink_cut)

    private fun take(
        clip: InkClip?,
        @StringRes done: Int,
    ) {
        if (clip == null) return AppLog.w("no ink copied: none of the selected strokes are here any more")
        copied.take(clip)
        AppLog.d("ink copied; ${clip.leaving.size} strokes leave when it is pasted")
        tell(done)
    }

    /** Puts the ink at [spot] and gives its strokes; null after saying that it can't. */
    fun paste(spot: PasteSpot): List<Stroke>? {
        val pasted = copied.pasteOn(side, spot)
        if (pasted == null) {
            AppLog.w("no ink pasted: nothing copied, or this can't be changed now")
            tell(R.string.ink_not_pasted)
            return null
        }
        AppLog.i("pasted ${pasted.strokes.size} strokes")
        if (pasted.staysBehind) tell(R.string.cut_ink_stays)
        return pasted.strokes
    }
}

internal fun Context.tell(
    @StringRes message: Int,
) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
