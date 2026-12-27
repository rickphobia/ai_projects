package com.rickphobia.ricknotes.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import com.rickphobia.ricknotes.ink.LocalEraserRing
import com.rickphobia.ricknotes.ink.LocalScribbleErase

/** The settings for writing on a page: the pens, what fingers do there, the Eraser's ring and scribbling to erase. */
class PenSettings<S>(
    settings: S,
) where S : SettingsSource, S : SettingsStore {
    val favouritePens = FavouritePensSetting(settings)
    val fingerGestures = FingerGesturesSetting(settings)
    val eraserRing = EraserRingSetting(settings)
    val scribbleErase = ScribbleEraseSetting(settings)
}

/** The editors of [settings], one under the other. */
@Composable
fun PenSettingsEditor(settings: PenSettings<*>) {
    FavouritePensEditor(settings.favouritePens.pens, settings.favouritePens::change)
    FingerGesturesEditor(settings.fingerGestures.gestures, settings.fingerGestures::change)
    EraserRingEditor(settings.eraserRing.on, settings.eraserRing::change)
    ScribbleEraseEditor(settings.scribbleErase.on, settings.scribbleErase::change)
}

/** Gives the pages in [content] the switches of [settings] they follow. */
@Composable
fun WithPenSettings(
    settings: PenSettings<*>,
    content: @Composable () -> Unit,
) = CompositionLocalProvider(
    LocalEraserRing provides settings.eraserRing.on,
    LocalScribbleErase provides settings.scribbleErase.on,
    content = content,
)
