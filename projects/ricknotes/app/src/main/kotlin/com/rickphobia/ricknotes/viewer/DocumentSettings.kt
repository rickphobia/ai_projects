package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.FavouritePens
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import com.rickphobia.ricknotes.core.touch.FingerGestures
import com.rickphobia.ricknotes.revisionlog.CourseFolder

/**
 * What an open Document takes from the settings: the pens that tapping the pen in use moves
 * through, what fingers do, and the Course folder whose Revision log its Entries go to (null when
 * it is in none), the Study folder, whose Presets file Send to reads, and the [receiver] that takes
 * Sends directly (null when the owner set none).
 */
class DocumentSettings(
    val favouritePens: FavouritePens,
    val fingerGestures: FingerGestures,
    val course: CourseFolder?,
    val studyFolder: String,
    val receiver: ReceiverAddress?,
)
