package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.ink.LocalEraserRing
import com.rickphobia.ricknotes.ink.LocalScribbleErase
import com.rickphobia.ricknotes.ink.PenLandings
import com.rickphobia.ricknotes.ink.PenMode
import com.rickphobia.ricknotes.ink.copiedInk
import com.rickphobia.ricknotes.ink.follow

@Composable
internal fun QuestionPage(
    current: OpenPad,
    shown: ShownQuestion,
    scrolls: QuestionScrolls,
    penMode: () -> PenMode,
    switch: (Int) -> Unit,
) {
    val number = shown.number
    val ask = shown.ask
    val lasso = rememberQuestionLasso(current, number)
    val bands = remember(current, number) { QuestionBands(current.pad, number, scrolls) }
    val paste = rememberQuestionPaste(bands, lasso, shown.onPaste)
    val landings = remember { PenLandings() }
    val ringOn = LocalEraserRing.current
    val scribbleErases = LocalScribbleErase.current
    val besideThePage = MaterialTheme.colorScheme.surfaceVariant.toArgb()
    LaunchedEffect(ask?.state?.isActive) { if (ask?.isActive == true) lasso.clear() }
    val wheel =
        Modifier.mouseWheel(taken = false) { down, at -> bands.bandAt(ScreenPoint(at.x, at.y)).by(down) }
    Box(Modifier.fillMaxSize().clipToBounds().then(wheel)) {
        AndroidView(
            modifier = Modifier.fillMaxSize().then(landings.modifier),
            factory = {
                scrolls.place.follow(QuestionView(it, current, shown, bands, lasso, landings), number)
            },
            update = { view ->
                view.mode = penMode
                view.ring.show(penMode(), ringOn)
                view.stroke.pixelsPerMm = view.pixelsPerMm.takeIf { scribbleErases }
                view.switch = switch
                view.onHeld = paste::heldAt
                view.circling.ask = ask
                view.drawing.circleAsk = ask?.state
                view.shown = shown
                view.setBackgroundColor(besideThePage)
                // Read so Compose redraws after Undo, the Lasso, another Pane, a Cut, or Ask circling changes.
                Triple(current.revision, copiedInk.leaving, ask?.state?.isActive to ask?.state?.loop)
                    .let { view.refresh() }
            },
        )
        QuestionLassoMenu(lasso)
        paste.Menu()
    }
}
