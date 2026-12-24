package com.rickphobia.ricknotes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.rickphobia.ricknotes.files.PdfEntry
import com.rickphobia.ricknotes.panes.KeyShortcuts
import com.rickphobia.ricknotes.panes.PaneContext
import com.rickphobia.ricknotes.panes.PaneNavigation
import com.rickphobia.ricknotes.panes.PaneScreen
import com.rickphobia.ricknotes.panes.PaneSources
import com.rickphobia.ricknotes.revisionlog.CourseFolder
import com.rickphobia.ricknotes.settings.CourseFoldersSetting
import com.rickphobia.ricknotes.settings.PenSettings
import com.rickphobia.ricknotes.viewer.DocumentSettings
import com.rickphobia.ricknotes.viewer.SharedImage

/**
 * The Tabs of [route], Back going where it says and closing the last Tab going home. The selected
 * Tab's Document counts as opened for Recent Documents.
 */
@Composable
internal fun DocumentRoute(
    route: Screen.Document,
    storage: AppStorage<*>,
    shortcuts: KeyShortcuts,
    sources: PaneSources,
    go: (Screen) -> Unit,
) {
    val layout = storage.layout.layout
    val selected = layout.selectedTab?.path
    LaunchedEffect(selected) { selected?.let(storage.recentDocuments::opened) }
    val sharedImage =
        remember(route.sharedImage) {
            route.sharedImage?.let { image ->
                SharedImage(image.uri) { go(Screen.Home(route.studyFolder, sharedImage = ImageToPlace(image.uri))) }
            }
        }
    val context =
        PaneContext(
            studyFolder = route.studyFolder,
            layout = storage.layout,
            positions = storage.readingPositions,
            shortcuts = shortcuts,
            sources = sources,
            navigation = PaneNavigation(back = { go(route.back) }, home = { go(Screen.Home(route.studyFolder)) }),
        )
    PaneScreen(context, sharedImage)
}

/** Home, or the Tabs when [start] is home and Tabs were left open. */
internal fun resumeTabs(
    start: Screen,
    storage: AppStorage<*>,
): Screen {
    val tabsOpen = storage.layout.layout.selectedTab != null
    return if (start is Screen.Home && tabsOpen) Screen.Document(start.studyFolder) else start
}

/** What each Document of [route] takes from the settings. */
internal fun documentSettings(
    route: Screen.Document,
    storage: AppStorage<*>,
    courses: CourseFoldersSetting<*>,
    pen: PenSettings<*>,
): (PdfEntry) -> DocumentSettings {
    val pens = pen.favouritePens.pens
    val gestures = pen.fingerGestures.gestures
    return { pdf ->
        val course = CourseFolder.of(pdf, route.studyFolder, courses.folders)
        DocumentSettings(pens, gestures, course, route.studyFolder, storage.receiver.address)
    }
}
