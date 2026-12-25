package com.rickphobia.ricknotes.ink

import android.content.Context
import android.widget.Toast
import androidx.annotation.StringRes
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.PictureId
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.session.InkClip
import com.rickphobia.ricknotes.core.session.InkSide
import com.rickphobia.ricknotes.core.session.PasteSpot
import com.rickphobia.ricknotes.core.session.PastedInk
import com.rickphobia.ricknotes.core.session.PictureNotPlaced
import com.rickphobia.ricknotes.logging.AppLog
import java.nio.file.Path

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
    /** Copies the strokes with these IDs, and [pictures] with them. */
    fun copy(
        ids: Set<StrokeId>,
        pictures: Set<PictureId> = emptySet(),
    ) = take(InkClip.copy(side, ids, pictures), R.string.ink_copied, R.string.ink_copied_with_picture)

    /** As [copy], and a paste takes them away from here. */
    fun cut(
        ids: Set<StrokeId>,
        pictures: Set<PictureId> = emptySet(),
    ) = take(InkClip.cut(side, ids, pictures, find), R.string.ink_cut, R.string.ink_cut_with_picture)

    private fun take(
        clip: InkClip?,
        @StringRes done: Int,
        @StringRes doneWithPicture: Int,
    ) {
        if (clip == null) return AppLog.w("no ink copied: none of what was selected is here any more")
        copied.take(clip)
        AppLog.d("ink copied; ${clip.leaving.size} strokes, ${clip.leavingPictures.size} Pictures leave at the paste")
        tell(if (clip.holdsPicture) doneWithPicture else done)
    }

    /** As [paste], once the images of Pictures from another Document are copied into this one. */
    suspend fun pasteWithPictures(spot: PasteSpot): PastedInk? =
        try {
            paste(spot, copied.bringImages(side))
        } catch (e: PictureNotPlaced) {
            AppLog.e("no ink pasted: a Picture's image can't be copied", e)
            tell(R.string.pasted_picture_not_copied)
            null
        }

    /** Puts the ink at [spot] and gives what is there now; null after saying that it can't. */
    fun paste(
        spot: PasteSpot,
        images: Map<Path, String> = emptyMap(),
    ): PastedInk? {
        val pasted = copied.pasteOn(side, spot, images)
        if (pasted == null) {
            AppLog.w("no ink pasted: nothing copied, or this can't be changed now")
            tell(R.string.ink_not_pasted)
            return null
        }
        AppLog.i("pasted ${pasted.strokes.size} strokes and ${pasted.pictures.size} Pictures")
        if (pasted.staysBehind) {
            tell(R.string.cut_ink_stays)
        } else if (pasted.leftPictures) {
            tell(R.string.picture_not_on_question)
        }
        return pasted
    }
}

internal fun Context.tell(
    @StringRes message: Int,
) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
