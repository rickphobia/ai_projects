package com.rickphobia.ricknotes

import android.net.Uri
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.rickphobia.ricknotes.core.layout.renamed
import com.rickphobia.ricknotes.core.revisionlog.Entry
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import com.rickphobia.ricknotes.core.studyfolder.RecentDocuments
import com.rickphobia.ricknotes.core.studyfolder.renamedPath
import com.rickphobia.ricknotes.diagnostics.PenTestScreen
import com.rickphobia.ricknotes.files.PdfEntry
import com.rickphobia.ricknotes.home.CourseFolderActions
import com.rickphobia.ricknotes.home.HomeLibrary
import com.rickphobia.ricknotes.home.HomeNavigation
import com.rickphobia.ricknotes.home.HomeScreen
import com.rickphobia.ricknotes.home.LocalNewNotebook
import com.rickphobia.ricknotes.home.TreeEditDialogs
import com.rickphobia.ricknotes.home.TreeEditHooks
import com.rickphobia.ricknotes.home.rememberTreeEditState
import com.rickphobia.ricknotes.imports.IncomingShare
import com.rickphobia.ricknotes.ink.InkSessions
import com.rickphobia.ricknotes.logging.AppLog
import com.rickphobia.ricknotes.panes.KeyShortcuts
import com.rickphobia.ricknotes.panes.PaneSources
import com.rickphobia.ricknotes.panes.TreeSource
import com.rickphobia.ricknotes.panes.pdfAt
import com.rickphobia.ricknotes.panes.startPosition
import com.rickphobia.ricknotes.revisionlog.ReviewScreen
import com.rickphobia.ricknotes.revisionlog.RevisionLogScreen
import com.rickphobia.ricknotes.revisionlog.RevisionLogSessions
import com.rickphobia.ricknotes.settings.CourseFoldersSetting
import com.rickphobia.ricknotes.settings.FavouritePensEditor
import com.rickphobia.ricknotes.settings.FavouritePensSetting
import com.rickphobia.ricknotes.settings.FingerGesturesEditor
import com.rickphobia.ricknotes.settings.FingerGesturesSetting
import com.rickphobia.ricknotes.settings.LayoutSetting
import com.rickphobia.ricknotes.settings.SettingsActions
import com.rickphobia.ricknotes.settings.SettingsScreen
import com.rickphobia.ricknotes.studyfolder.AllFilesAccessScreen
import com.rickphobia.ricknotes.studyfolder.PickFolderScreen
import com.rickphobia.ricknotes.theme.RickNotesTheme
import com.rickphobia.ricknotes.viewer.ReadingPositions
import kotlinx.coroutines.launch
import java.io.File

/** Where the app keeps what it remembers: its settings, and where each Document was left. */
class AppStorage<S>(
    val settings: S,
    val readingPositions: ReadingPositions,
) where S : SettingsSource, S : SettingsStore {
    val layout = LayoutSetting(settings)
    val recentDocuments = RecentDocuments(settings)

    /** Opens [pdf] in a Tab, or selects its Tab, where it was last left. */
    fun open(pdf: PdfEntry) = layout.change { open(pdf.treePath, startPosition(readingPositions, pdf)) }

    /**
     * The Document or folder at tree path [from] in [studyFolder] was renamed or moved to [to] in
     * the app: its Tabs, Recent Documents, the reading positions of the [documents] it carried and
     * the Revision log Entries from them follow it.
     */
    fun renamed(
        studyFolder: String,
        from: String,
        to: String,
        documents: List<String>,
    ) {
        layout.change { renamed(from, to) }
        recentDocuments.renamed(from, to)
        for (document in documents) {
            val moved = renamedPath(document, from, to)
            val position = readingPositions.load(pdfAt(studyFolder, document).path)
            if (moved != null && position != null) {
                readingPositions.save(pdfAt(studyFolder, moved).path, position)
                readingPositions.delete(pdfAt(studyFolder, document).path)
            }
        }
        RevisionLogSessions.followRename(File(studyFolder), from, to)
    }
}

/** What a tree edit in [studyFolder] needs beside the files. */
private fun treeEditHooks(
    studyFolder: String,
    storage: AppStorage<*>,
    courseFolders: CourseFoldersSetting<*>,
) = TreeEditHooks(
    stillSaving = { file -> InkSessions.isOpen(file.toFile()) || RevisionLogSessions.isSaving(file) },
    followed = { from, to, documents ->
        storage.renamed(studyFolder, from, to, documents)
        courseFolders.renamed(from, to)
    },
)

/** Share the Notebook dialogs across Panes. Read focus on tap, after the Pane has taken the touch. */
@Composable
private fun DocumentNotebooks(
    folder: String,
    storage: AppStorage<*>,
    courses: CourseFoldersSetting<*>,
    content: @Composable () -> Unit,
) {
    val hooks = treeEditHooks(folder, storage, courses)
    val editing =
        rememberTreeEditState(folder, hooks, { courses.folders }) {
            storage.open(pdfAt(folder, it.path))
        }
    val newNotebook = {
        val selected = storage.layout.layout.selectedTab
        editing.newNotebook(focusedDocument = selected?.path)
    }
    CompositionLocalProvider(LocalNewNotebook provides newNotebook, content = content)
    TreeEditDialogs(editing)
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
): HomeLibrary {
    // Walks the Study folder; the home screen calls it off the main thread.
    val dueCount = { RevisionLogSessions.countDue(File(studyFolder)) }
    return HomeLibrary(recentPaths, courseFolders, dueCount, edits)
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
    RevisionLogScreen(
        courseFolder = File(route.studyFolder, route.courseFolder),
        onOpenDocument = { entry ->
            val pdf = entryDocument(entry, route.studyFolder)
            if (pdf != null) {
                scope.launch {
                    openAtPage(storage, pdf, entry.source)
                    go(Screen.Document(route.studyFolder, backTo = route))
                }
            }
            pdf != null
        },
        onBack = { go(Screen.Home(route.studyFolder)) },
    )
}

/** [entry]'s Document, or null when it has been renamed or moved. */
private fun entryDocument(
    entry: Entry,
    studyFolder: String,
): PdfEntry? {
    val pdf = pdfAt(studyFolder, entry.source.documentPath)
    if (File(pdf.path).isFile) return pdf
    AppLog.w("Open in Document: ${pdf.name} not found")
    return null
}

/** The Settings screen of [route], editing [favouritePens] and [fingerGestures] in place. */
@Composable
private fun SettingsRoute(
    route: Screen.Settings,
    favouritePens: FavouritePensSetting<*>,
    fingerGestures: FingerGesturesSetting<*>,
    actions: SettingsActions,
) {
    SettingsScreen(
        studyFolder = route.studyFolder,
        favouritePens = { FavouritePensEditor(favouritePens.pens, favouritePens::change) },
        fingerGestures = { FingerGesturesEditor(fingerGestures.gestures, fingerGestures::change) },
        actions = actions,
    )
}

/** What the screens ask Android to do, and the keyboard shortcuts it hands them, provided by `MainActivity`. */
class SystemActions(
    val openAllFilesAccessSetting: () -> Unit,
    val pickedFolderPath: (Uri) -> String?,
    val shareLog: () -> Unit,
    val shortcuts: KeyShortcuts,
)

@Composable
fun <S> RickNotesApp(
    versionName: String,
    hasAllFilesAccess: Boolean,
    storage: AppStorage<S>,
    system: SystemActions,
    share: IncomingShare?,
) where S : SettingsSource, S : SettingsStore {
    var screen by remember(hasAllFilesAccess) { mutableStateOf(resumeTabs(startScreen(storage.settings), storage)) }
    val favouritePens = remember { FavouritePensSetting(storage.settings) }
    val fingerGestures = remember { FingerGesturesSetting(storage.settings) }
    val recentDocuments = storage.recentDocuments
    val courseFolders = remember { CourseFoldersSetting(storage.settings) }

    val pickFolder = rememberFolderPicker(system, storage.settings) { screen = it }
    if (hasAllFilesAccess) TakeShare(share, { screen }, recentDocuments::paths, storage::open) { screen = it }

    RickNotesTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            if (!hasAllFilesAccess) {
                AllFilesAccessScreen(onOpenSetting = system.openAllFilesAccessSetting)
                return@Surface
            }
            when (val current = screen) {
                is Screen.PickFolder -> {
                    PickFolderScreen(problem = current.problem, onPick = pickFolder)
                }

                is Screen.Home -> {
                    val edits = treeEditHooks(current.studyFolder, storage, courseFolders)
                    val library = homeLibrary(current.studyFolder, recentDocuments::paths, courseFolders, edits)
                    HomeRoute(current, versionName, library, storage::open) { screen = it }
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
                    val actions =
                        SettingsActions(
                            changeFolder = pickFolder,
                            openPenTest = { screen = Screen.PenTest(current.studyFolder) },
                            shareLog = system.shareLog,
                            back = { screen = Screen.Home(current.studyFolder) },
                        )
                    SettingsRoute(current, favouritePens, fingerGestures, actions)
                }

                is Screen.PenTest -> {
                    PenTestScreen(onBack = { screen = Screen.Settings(current.studyFolder) })
                }

                is Screen.Document -> {
                    val gestures = fingerGestures.gestures
                    val settings = { pdf: PdfEntry ->
                        documentSettings(pdf, current.studyFolder, favouritePens.pens, gestures, courseFolders.folders)
                    }
                    val tree = TreeSource(recentDocuments::paths, courseFolders)
                    DocumentNotebooks(current.studyFolder, storage, courseFolders) {
                        DocumentRoute(current, storage, system.shortcuts, PaneSources(settings, tree)) { screen = it }
                    }
                }
            }
        }
    }
}
