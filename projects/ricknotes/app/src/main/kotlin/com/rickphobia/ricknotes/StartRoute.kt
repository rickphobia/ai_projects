package com.rickphobia.ricknotes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.rickphobia.ricknotes.adapters.receiver.HttpSendPost
import com.rickphobia.ricknotes.adapters.settings.SharedPreferencesScratchViews
import com.rickphobia.ricknotes.core.layout.placeOf
import com.rickphobia.ricknotes.core.scratch.Starts
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import com.rickphobia.ricknotes.core.studyfolder.Notebooks
import com.rickphobia.ricknotes.core.studyfolder.StudyFolder
import com.rickphobia.ricknotes.core.studyfolder.StudyNotebooks
import com.rickphobia.ricknotes.home.WhenListed
import com.rickphobia.ricknotes.home.writeNotebookPdf
import com.rickphobia.ricknotes.logging.AppLog
import com.rickphobia.ricknotes.panes.pdfAt
import com.rickphobia.ricknotes.settings.CourseFoldersSetting
import com.rickphobia.ricknotes.start.LocalStart
import com.rickphobia.ricknotes.start.SessionStart
import com.rickphobia.ricknotes.start.StartActions
import com.rickphobia.ricknotes.start.StartDialog
import com.rickphobia.ricknotes.start.StartSteps
import com.rickphobia.ricknotes.start.StartThreads
import com.rickphobia.ricknotes.viewer.SendToasts
import com.rickphobia.ricknotes.viewer.StudyTurn
import com.rickphobia.ricknotes.viewer.sendThreads
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicBoolean

// For the whole app: leaving home for the Notebook must not let a second Start through.
private val onItsWay = AtomicBoolean()

/** Shows [content], the [screen] home or the Tabs, with a Start button that works, and its dialog. */
@Composable
internal fun <S> WithStart(
    screen: Screen,
    storage: AppStorage<S>,
    courses: CourseFoldersSetting<*>,
    go: (Screen) -> Unit,
    content: @Composable () -> Unit,
) where S : SettingsSource, S : SettingsStore {
    val studyFolder = screen.studyFolder ?: return content()
    val context = LocalContext.current.applicationContext
    val latestScreen by rememberUpdatedState(screen)
    var asking by remember(studyFolder) { mutableStateOf(false) }
    val session =
        remember(studyFolder, storage) {
            val maker = Notebooks(Path.of(studyFolder), context.cacheDir.toPath(), ::writeNotebookPdf)
            val notebooks = StudyNotebooks(Path.of(studyFolder), maker, storage.studyNotebooks)
            val views = SharedPreferencesScratchViews.open(context)
            // An older version of the app didn't note which Notebooks were used with the AI panel.
            val before = {
                val hadAi = { pdf: String -> (0..1).any { views.load(pdf, it)?.aiOpen == true } }
                storage.recentDocuments.paths().filter { hadAi(pdfAt(studyFolder, it).path) }
            }
            val starts = Starts(storage.settings, HttpSendPost(sendThreads), System::currentTimeMillis, AppLog::i)
            val toasts = SendToasts(context)
            SessionStart(
                receiver = { storage.receiver.address },
                steps = StartSteps({ notebooks.of(it, courses.folders, before()) }, starts::send),
                threads = StartThreads(sendThreads, context.mainExecutor, onItsWay),
                open = { notebook ->
                    storage.open(pdfAt(studyFolder, notebook))
                    storage.layout.layout.run { StudyTurn.to(placeOf(focused), notebook) }
                    go(Screen.Document(studyFolder, sharedImage = (latestScreen as? Screen.Home)?.sharedImage))
                },
                show = { note, isFinal -> toasts.show(context.getString(note), isFinal) },
            )
        }
    val actions =
        remember(session) { StartActions({ asking = session.isReady() }, storage.studyNotebooks::opened) }
    CompositionLocalProvider(LocalStart provides actions, content)
    if (!asking) return
    val focused =
        remember {
            val tab = storage.layout.layout.selectedTab
            tab?.path.takeIf { screen is Screen.Document }
        }
    val folder = remember(studyFolder) { StudyFolder(Path.of(studyFolder)) }
    WhenListed(folder, storage.recentDocuments::paths, stringResource(R.string.start), { asking = false }) { listed ->
        val suggested = Notebooks.suggestedFolder(courses.folders, focused, listed.recent)
        StartDialog(listed.tree, courses.folders, suggested, { asking = false }) { course, about ->
            asking = false
            session.start(course, about)
        }
    }
}
