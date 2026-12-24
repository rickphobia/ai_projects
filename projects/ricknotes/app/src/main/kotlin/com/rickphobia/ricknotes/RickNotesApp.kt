package com.rickphobia.ricknotes

import android.net.Uri
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.rickphobia.ricknotes.adapters.settings.SharedPreferencesScratchViews
import com.rickphobia.ricknotes.core.layout.renamed
import com.rickphobia.ricknotes.core.scratch.ReceivedItems
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import com.rickphobia.ricknotes.core.studyfolder.RecentDocuments
import com.rickphobia.ricknotes.core.studyfolder.StudyNotebooks
import com.rickphobia.ricknotes.core.studyfolder.UnnamedNotebook
import com.rickphobia.ricknotes.core.studyfolder.renamedPath
import com.rickphobia.ricknotes.diagnostics.PenTestScreen
import com.rickphobia.ricknotes.files.PdfEntry
import com.rickphobia.ricknotes.home.CourseFolderActions
import com.rickphobia.ricknotes.home.HomeLibrary
import com.rickphobia.ricknotes.home.HomeNavigation
import com.rickphobia.ricknotes.home.HomeScreen
import com.rickphobia.ricknotes.home.TreeEditHooks
import com.rickphobia.ricknotes.imports.AddPdf
import com.rickphobia.ricknotes.imports.IncomingShare
import com.rickphobia.ricknotes.logging.AppLog
import com.rickphobia.ricknotes.panes.KeyShortcuts
import com.rickphobia.ricknotes.panes.PaneSources
import com.rickphobia.ricknotes.panes.TreeSource
import com.rickphobia.ricknotes.panes.pdfAt
import com.rickphobia.ricknotes.panes.startPosition
import com.rickphobia.ricknotes.rest.Breaks
import com.rickphobia.ricknotes.revisionlog.ReviewScreen
import com.rickphobia.ricknotes.revisionlog.RevisionLogScreen
import com.rickphobia.ricknotes.revisionlog.RevisionLogSessions
import com.rickphobia.ricknotes.settings.CourseFoldersSetting
import com.rickphobia.ricknotes.settings.FavouritePensEditor
import com.rickphobia.ricknotes.settings.FavouritePensSetting
import com.rickphobia.ricknotes.settings.FingerGesturesEditor
import com.rickphobia.ricknotes.settings.FingerGesturesSetting
import com.rickphobia.ricknotes.settings.LayoutSetting
import com.rickphobia.ricknotes.settings.ReceiverEditor
import com.rickphobia.ricknotes.settings.ReceiverSetting
import com.rickphobia.ricknotes.settings.SettingsActions
import com.rickphobia.ricknotes.settings.SettingsScreen
import com.rickphobia.ricknotes.studyfolder.AllFilesAccessScreen
import com.rickphobia.ricknotes.studyfolder.PickFolderScreen
import com.rickphobia.ricknotes.theme.RickNotesTheme
import com.rickphobia.ricknotes.viewer.BreakSurface
import com.rickphobia.ricknotes.viewer.ReadingPositions
import com.rickphobia.ricknotes.viewer.forgetWaiting
import com.rickphobia.ricknotes.viewer.showPage
import java.io.File
import java.io.IOException

/** Where the app keeps what it remembers: its settings, and where each Document was left. */
class AppStorage<S>(
    val settings: S,
    val readingPositions: ReadingPositions,
    private val receivedFolder: File,
) where S : SettingsSource, S : SettingsStore {
    val layout = LayoutSetting(settings)
    val recentDocuments = RecentDocuments(settings)
    val unnamedNotebook = UnnamedNotebook(settings)
    val studyNotebooks = StudyNotebooks.used(settings)
    val receiver = ReceiverSetting(settings)

    /** Opens [pdf] in a Tab, or selects its Tab, where it was last left. */
    fun open(pdf: PdfEntry) = layout.change { open(pdf.treePath, startPosition(readingPositions, pdf)) }

    /**
     * The Document or folder at tree path [from] in [studyFolder] was renamed or moved to [to] in
     * the app: its Tabs, Recent Documents, the reading positions of the [documents] it carried,
     * what the receiver sent for them and the Revision log Entries from them follow it.
     */
    fun renamed(
        studyFolder: String,
        from: String,
        to: String,
        documents: List<String>,
    ) {
        layout.change { renamed(from, to) }
        recentDocuments.renamed(from, to)
        studyNotebooks.renamed(from, to)
        for (document in documents) {
            val moved = renamedPath(document, from, to) ?: continue
            val oldPath = pdfAt(studyFolder, document).path
            val newPath = pdfAt(studyFolder, moved).path
            readingPositions.load(oldPath)?.let {
                readingPositions.save(newPath, it)
                readingPositions.delete(oldPath)
            }
            receivedRenamed(File(oldPath), File(newPath))
            Breaks.documentMoved(oldPath, moved, newPath)
            forgetWaiting(oldPath)
            forgetWaiting(newPath)
        }
        RevisionLogSessions.followRename(File(studyFolder), from, to)
    }

    private fun receivedRenamed(
        from: File,
        to: File,
    ) = try {
        ReceivedItems.renamed(receivedFolder.toPath(), from.toPath(), to.toPath())
    } catch (e: IOException) {
        // The sync still brings the same items, so the rename stands.
        AppLog.w("couldn't carry what was received for ${from.name}", e)
    }
}

/** Where the home screen [route] leads, going there with [go]; a Document opens with [open]. */
private fun homeNavigation(
    route: Screen.Home,
    open: (PdfEntry) -> Unit,
    go: (Screen) -> Unit,
) = HomeNavigation(
    openSettings = { go(Screen.Settings(route.studyFolder)) },
    openPdf = { pdf ->
        open(pdf)
        go(Screen.Document(route.studyFolder, sharedImage = route.sharedImage))
    },
    openRevisionLog = { course -> go(Screen.RevisionLog(route.studyFolder, course)) },
    openReview = { go(Screen.Review(route.studyFolder)) },
)

/** What the home screen of [studyFolder] lists. */
private fun homeLibrary(
    studyFolder: String,
    recentPaths: () -> List<String>,
    courseFolders: CourseFolderActions,
    edits: TreeEditHooks,
    addPdf: (() -> Unit)?,
): HomeLibrary {
    // Walks the Study folder; the home screen calls it off the main thread.
    val dueCount = { RevisionLogSessions.countDue(File(studyFolder)) }
    return HomeLibrary(recentPaths, courseFolders, dueCount, edits, addPdf)
}

/** The home screen of [route], or the Document a shared image goes on; [open] opens a Document in a Tab. */
@Composable
private fun HomeRoute(
    route: Screen.Home,
    versionName: String,
    library: HomeLibrary,
    open: (PdfEntry) -> Unit,
    go: (Screen) -> Unit,
) {
    ChoosingForShare(route, go) {
        HomeScreen(versionName, route.studyFolder, library, homeNavigation(route, open, go))
    }
}

/** The Revision log screen of [route], going to the screen it asks for with [go]. */
@Composable
private fun RevisionLogRoute(
    route: Screen.RevisionLog,
    storage: AppStorage<*>,
    go: (Screen) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val opener = remember(route) { EntryOpener(storage, route, scope, go) }
    val context = LocalContext.current
    RevisionLogScreen(
        courseFolder = File(route.studyFolder, route.courseFolder),
        onOpenDocument = { entry ->
            val pdf = entryDocument(entry, route.studyFolder)
            if (pdf != null) {
                SharedPreferencesScratchViews.open(context).showPage(pdf.path)
                opener.open(pdf, entry.source)
            }
            pdf != null
        },
        onBack = { go(Screen.Home(route.studyFolder)) },
    )
}

/** What the Settings screen [route] can do, going to other screens with [go]. */
private fun settingsActions(
    route: Screen.Settings,
    changeFolder: () -> Unit,
    shareLog: () -> Unit,
    go: (Screen) -> Unit,
) = SettingsActions(
    changeFolder = changeFolder,
    openPenTest = { go(Screen.PenTest(route.studyFolder)) },
    shareLog = shareLog,
    back = { go(Screen.Home(route.studyFolder)) },
)

/** The Settings screen of [route], editing [favouritePens], [fingerGestures] and [receiver] in place. */
@Composable
private fun SettingsRoute(
    route: Screen.Settings,
    favouritePens: FavouritePensSetting<*>,
    fingerGestures: FingerGesturesSetting<*>,
    receiver: ReceiverSetting<*>,
    actions: SettingsActions,
) {
    SettingsScreen(
        studyFolder = route.studyFolder,
        favouritePens = { FavouritePensEditor(favouritePens.pens, favouritePens::change) },
        fingerGestures = { FingerGesturesEditor(fingerGestures.gestures, fingerGestures::change) },
        receiver = { ReceiverEditor(receiver.address, receiver::change) },
        actions = actions,
    )
}

/**
 * What the screens ask Android to do, and the keyboard shortcuts and the picked PDF ([addPdf]) it
 * hands them, provided by `MainActivity`.
 */
class SystemActions(
    val openAllFilesAccessSetting: () -> Unit,
    val pickedFolderPath: (Uri) -> String?,
    val shareLog: () -> Unit,
    val shortcuts: KeyShortcuts,
    val addPdf: AddPdf<*>,
)

@Composable
fun <S> RickNotesApp(
    versionName: String,
    hasAllFilesAccess: Boolean,
    storage: AppStorage<S>,
    system: SystemActions,
    share: IncomingShare?,
) where S : SettingsSource, S : SettingsStore {
    val courseFolders = remember { CourseFoldersSetting(storage.settings) }
    var screen by rememberScreen(hasAllFilesAccess) { firstScreen(hasAllFilesAccess, storage, courseFolders) }
    val favouritePens = remember { FavouritePensSetting(storage.settings) }
    val fingerGestures = remember { FingerGesturesSetting(storage.settings) }
    val recentDocuments = storage.recentDocuments

    val pickFolder = rememberFolderPicker(system, storage.settings, courseFolders) { screen = it }
    val pickPdf = rememberPdfPicker(system.addPdf)
    if (hasAllFilesAccess) TakeShare(share, { screen }, recentDocuments::paths, storage::open) { screen = it }

    RickNotesTheme {
        BreakSurface {
            if (!hasAllFilesAccess) {
                AllFilesAccessScreen(onOpenSetting = system.openAllFilesAccessSetting)
                return@BreakSurface
            }
            AddPdfRoute(system.addPdf, screen, storage, courseFolders) { screen = it }
            when (val current = screen) {
                is Screen.PickFolder -> {
                    PickFolderScreen(problem = current.problem, onPick = pickFolder)
                }

                is Screen.Home -> {
                    val edits = treeEditHooks(current.studyFolder, storage, courseFolders)
                    val library =
                        homeLibrary(current.studyFolder, recentDocuments::paths, courseFolders, edits, pickPdf)
                    WithStart(current, storage, courseFolders, { screen = it }) {
                        HomeRoute(current, versionName, library, storage::open) { screen = it }
                    }
                }

                is Screen.ShareFolder -> {
                    ShareFolderRoute(current, storage::open) { screen = it }
                }

                is Screen.RevisionLog -> {
                    RevisionLogRoute(current, storage) { screen = it }
                }

                is Screen.Review -> {
                    ReviewScreen(File(current.studyFolder)) { screen = Screen.Home(current.studyFolder) }
                }

                is Screen.Settings -> {
                    val actions = settingsActions(current, pickFolder, system.shareLog) { screen = it }
                    SettingsRoute(current, favouritePens, fingerGestures, storage.receiver, actions)
                }

                is Screen.PenTest -> {
                    PenTestScreen(onBack = { screen = Screen.Settings(current.studyFolder) })
                }

                is Screen.Document -> {
                    val settings =
                        documentSettings(current, storage, courseFolders, favouritePens.pens, fingerGestures.gestures)
                    WithStart(current, storage, courseFolders, { screen = it }) {
                        DocumentNotebooks(current.studyFolder, storage, courseFolders) { editsRun ->
                            val sources =
                                PaneSources(settings, TreeSource(recentDocuments::paths, courseFolders, editsRun))
                            DocumentRoute(current, storage, system.shortcuts, sources) { screen = it }
                        }
                    }
                }
            }
        }
    }
}
