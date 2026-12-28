package com.rickphobia.ricknotes

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleStartEffect
import com.rickphobia.ricknotes.adapters.receiver.HttpSendPost
import com.rickphobia.ricknotes.adapters.receiver.HttpStarts
import com.rickphobia.ricknotes.adapters.settings.SharedPreferencesScratchViews
import com.rickphobia.ricknotes.core.layout.placeOf
import com.rickphobia.ricknotes.core.scratch.Awaited
import com.rickphobia.ricknotes.core.scratch.LastStart
import com.rickphobia.ricknotes.core.scratch.Start
import com.rickphobia.ricknotes.core.scratch.StartAnswer
import com.rickphobia.ricknotes.core.scratch.Starts
import com.rickphobia.ricknotes.core.scratch.StartsChoices
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import com.rickphobia.ricknotes.core.studyfolder.CourseFolders
import com.rickphobia.ricknotes.core.studyfolder.Notebooks
import com.rickphobia.ricknotes.core.studyfolder.StudyNotebooks
import com.rickphobia.ricknotes.core.studyfolder.TreeNode
import com.rickphobia.ricknotes.home.writeNotebookPdf
import com.rickphobia.ricknotes.logging.AppLog
import com.rickphobia.ricknotes.panes.pdfAt
import com.rickphobia.ricknotes.rest.Breaks
import com.rickphobia.ricknotes.settings.CourseFoldersSetting
import com.rickphobia.ricknotes.start.LocalStart
import com.rickphobia.ricknotes.start.SentStart
import com.rickphobia.ricknotes.start.SessionStart
import com.rickphobia.ricknotes.start.StartActions
import com.rickphobia.ricknotes.start.StartFlow
import com.rickphobia.ricknotes.start.StartPlace
import com.rickphobia.ricknotes.start.StartSteps
import com.rickphobia.ricknotes.start.StartThreads
import com.rickphobia.ricknotes.start.StartWindow
import com.rickphobia.ricknotes.start.StartWindowParts
import com.rickphobia.ricknotes.start.StartWish
import com.rickphobia.ricknotes.start.WindowThreads
import com.rickphobia.ricknotes.start.rememberBreakEnd
import com.rickphobia.ricknotes.viewer.SendToasts
import com.rickphobia.ricknotes.viewer.StudyTurn
import com.rickphobia.ricknotes.viewer.sendThreads
import com.rickphobia.ricknotes.viewer.settleAllCircleAsks
import com.rickphobia.ricknotes.viewer.waitingOf
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicBoolean

// For the whole app: leaving home for the Notebook must not let a second Start through.
private val onItsWay = AtomicBoolean()

/** Shows [content], the [screen] home or the Tabs, with a Start button that works, and its window. */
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
    val wiring = remember(studyFolder, storage) { StartWiring(context, studyFolder, storage) }
    val window = wiring.window
    val session =
        remember(wiring) {
            wiring.session(courses) { notebook ->
                storage.open(pdfAt(studyFolder, notebook))
                storage.layout.layout.run { StudyTurn.to(placeOf(focused), notebook) }
                go(Screen.Document(studyFolder, sharedImage = (latestScreen as? Screen.Home)?.sharedImage))
            }
        }
    val actions =
        remember(session) {
            StartActions(
                start = {
                    settleAllCircleAsks()
                    if (session.isReady()) window.open()
                },
                used = storage.studyNotebooks::opened,
                queue = { node ->
                    node.queueWish(courses.folders)?.takeIf { wiring.hasQueue() }?.let { { window.choose(it) } }
                },
            )
        }
    CompositionLocalProvider(LocalStart provides actions, content)
    // Also when the app goes to the back, as it may never come to the front again.
    LifecycleStartEffect(window) { onStopOrDispose { window.settle() } }
    DisposableEffect(window) { onDispose { window.close() } }
    val begin =
        rememberBreakEnd(Breaks.of(context)) { wish, target, told ->
            settleAllCircleAsks()
            wiring.breakTold = told
            session.start(wish, target)
        }
    if (!window.isOpen && window.wish == null) return
    val focused =
        storage.layout.layout.selectedTab
            ?.path
            .takeIf { screen is Screen.Document }
    val place =
        remember(wiring, courses.folders, focused) {
            StartPlace(
                studyFolder = studyFolder,
                recentPaths = storage.recentDocuments::paths,
                courses = courses.folders,
                focused = focused,
                findNotebook = { course, wanted -> wiring.findNotebook(course, courses.folders, wanted) },
                listNotebooks = { course, paths -> wiring.listNotebooks(course, courses.folders, paths) },
            )
        }
    StartFlow(window, place, begin)
}

/** What a Start needs in the Study folder at [studyFolder], and where it goes. */
private class StartWiring<S>(
    private val context: Context,
    private val studyFolder: String,
    private val storage: AppStorage<S>,
) where S : SettingsSource, S : SettingsStore {
    /** Ends once the study chat was told of the end of a break, which comes before the Start. */
    @Volatile
    var breakTold: CompletableFuture<*> = CompletableFuture.completedFuture(Unit)
    private val toasts = SendToasts(context)
    private val starts = Starts(storage.settings, HttpSendPost(sendThreads), System::currentTimeMillis, AppLog::i)
    private val choices = StartsChoices(storage.settings, HttpStarts(sendThreads), System::currentTimeMillis, AppLog::i)
    private val notebooks =
        StudyNotebooks(
            Path.of(studyFolder),
            Notebooks(Path.of(studyFolder), context.cacheDir.toPath(), ::writeNotebookPdf),
            storage.studyNotebooks,
        )
    private val views by lazy { SharedPreferencesScratchViews.open(context) }

    val window =
        StartWindow(
            StartWindowParts(
                address = { storage.receiver.address },
                choices = choices,
                last = ::last,
                threads = WindowThreads(sendThreads, context.mainExecutor),
                tell = { toasts.show(context.getString(it), isFinal = true) },
            ),
        )

    /** Whether something can be queued, as far as is known. */
    fun hasQueue() = storage.receiver.address != null && choices.kept()?.isOlder != true

    fun findNotebook(
        course: String,
        courses: CourseFolders,
        wanted: String?,
    ): String? = notebooks.find(course, courses, before(), wanted)

    fun listNotebooks(
        course: String,
        courses: CourseFolders,
        paths: List<String>,
    ): List<String> = notebooks.list(course, courses, paths)

    // An older version of the app didn't note which Notebooks were used with the AI panel.
    private fun before(): List<String> {
        val hadAi = { pdf: String -> (0..1).any { views.load(pdf, it)?.aiOpen == true } }
        return storage.recentDocuments.paths().filter { hadAi(pdfAt(studyFolder, it).path) }
    }

    fun session(
        courses: CourseFoldersSetting<*>,
        open: (notebook: String) -> Unit,
    ): SessionStart =
        SessionStart(
            receiver = { storage.receiver.address },
            steps = StartSteps({ course, wanted -> notebooks.of(course, courses.folders, before(), wanted) }, ::send),
            threads = StartThreads(sendThreads, context.mainExecutor, onItsWay),
            open = open,
            show = { note, isFinal ->
                val text = note.name?.let { context.getString(note.words, it) } ?: context.getString(note.words)
                toasts.show(text, isFinal)
            },
        )

    private fun send(
        address: ReceiverAddress,
        start: Start,
    ): StartAnswer {
        breakTold.join()
        return starts.send(address, start) { timestamp ->
            LastStart.save(storage.settings, LastStart(start.document, start.course, timestamp))
            waitingOf(context, pdfAt(studyFolder, start.document).path).tapped(Awaited.start(timestamp))
            start.courseId?.let { choices.learned(start.course, it) }
            context.mainExecutor.execute { window.sent(start.words) }
        }
    }

    private fun last(): SentStart? =
        LastStart.load(storage.settings)?.let { last ->
            SentStart(last, waitingOf(context, pdfAt(studyFolder, last.document).path).startState(last.timestamp))
        }
}

/** This folder or PDF for the queue, or null when it isn't in a course. */
private fun TreeNode.queueWish(courses: CourseFolders): StartWish? {
    val course = courses.courseFolderOfDocument(path).takeIf { this !is TreeNode.OrphanedInk }
    return course?.let { StartWish(it, about = path, forQueue = true) }
}
