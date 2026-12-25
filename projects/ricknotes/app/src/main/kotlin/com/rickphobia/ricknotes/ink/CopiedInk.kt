package com.rickphobia.ricknotes.ink

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rickphobia.ricknotes.core.ink.PictureId
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.session.InkClip
import com.rickphobia.ricknotes.core.session.InkSide
import com.rickphobia.ricknotes.core.session.PasteSpot
import com.rickphobia.ricknotes.core.session.PastedInk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Path

/** The ink last copied or cut with the Lasso, to paste from any Tab in either Pane. Call on the main thread. */
internal class CopiedInk(
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private var clip by mutableStateOf<InkClip?>(null)
    private var takenMs = 0L

    val isThere: Boolean get() = clip != null

    /** The cut strokes that a paste will take away. They are drawn faint until then. */
    val leaving: Set<StrokeId> get() = clip?.leaving.orEmpty()

    /** The Pictures cut with them, drawn faint too. */
    val leavingPictures: Set<PictureId> get() = clip?.leavingPictures.orEmpty()

    /** Takes the place of what was copied or cut before; ink cut before stays where it is. */
    fun take(taken: InkClip) {
        clip = taken
        takenMs = clockMs()
    }

    /** A picture was copied or pasted since, so that is what Paste is about now. */
    fun drop() {
        clip = null
    }

    /** Whether this is what a Paste puts down when something else was copied at [otherMs]. */
    fun isNewerThan(otherMs: Long): Boolean = isThere && takenMs >= otherMs

    /** Whether a Cut waiting to be pasted is the last thing done on [side], so that Undo gives it up. */
    fun canGiveUp(side: InkSide): Boolean = clip?.isLastOn(side) == true

    /** Undo right after a Cut on [side]: the ink stays there, and can still be pasted as a copy. */
    fun giveUp(side: InkSide): Boolean =
        canGiveUp(side).also { given ->
            if (given) clip = clip?.asCopy()
        }

    /** As [InkClip.bringImages]. */
    suspend fun bringImages(side: InkSide): Map<Path, String> {
        val clip = clip?.takeIf { it.holdsPicture } ?: return emptyMap()
        return withContext(Dispatchers.IO) { clip.bringImages(side) }
    }

    /**
     * Null, changing nothing, if there is none, [side] can't be changed or it needs other [images]. What was
     * cut is a copy from then on.
     */
    fun pasteOn(
        side: InkSide,
        spot: PasteSpot,
        images: Map<Path, String>,
    ): PastedInk? = clip?.pasteOn(side, spot, images)?.also { clip = clip?.asCopy() }
}

/** The one of the app. Android's clipboard can't hold ink. */
internal val copiedInk = CopiedInk()
