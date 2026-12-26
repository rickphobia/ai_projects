package com.rickphobia.ricknotes.settings

import androidx.compose.runtime.Composable
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore

/** The settings for writing on a page: the pens, what fingers do there and the ring round the Eraser. */
class PenSettings<S>(
    settings: S,
) where S : SettingsSource, S : SettingsStore {
    val favouritePens = FavouritePensSetting(settings)
    val fingerGestures = FingerGesturesSetting(settings)
    val eraserRing = EraserRingSetting(settings)
}

/** The editors of [settings], one under the other. */
@Composable
fun PenSettingsEditor(settings: PenSettings<*>) {
    FavouritePensEditor(settings.favouritePens.pens, settings.favouritePens::change)
    FingerGesturesEditor(settings.fingerGestures.gestures, settings.fingerGestures::change)
    EraserRingEditor(settings.eraserRing.on, settings.eraserRing::change)
}
