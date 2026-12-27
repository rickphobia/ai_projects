package com.rickphobia.ricknotes.start

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.studyfolder.CourseFolders
import com.rickphobia.ricknotes.core.studyfolder.Notebooks
import com.rickphobia.ricknotes.core.studyfolder.StudyFolder
import com.rickphobia.ricknotes.home.Listing
import com.rickphobia.ricknotes.home.WhenListed
import com.rickphobia.ricknotes.home.rememberListing
import java.nio.file.Path

private enum class Picking { COURSE, FILE, NOTEBOOK }

/** What [StartPicking] shows while picking a course, a Notebook, or a file. */
private class PickerView(
    val window: StartWindow,
    val place: StartPlace,
    val listing: Listing,
    val course: String?,
)

/** Updates the window's chosen course, Notebook, or active picker. */
private class PickCallbacks(
    val onCourse: (String?) -> Unit,
    val onNotebook: (String) -> Unit,
    val onStopPicking: () -> Unit,
)

/** [onAnswer] gets the wish with the answer in it, or null for Cancel. */
private class WishAnswers(
    val nothingToAsk: () -> Unit = {},
    val onAnswer: (StartWish?) -> Unit,
)

/** The window, the file list it leads to, and what is asked before something goes to [start] or the queue. */
@Composable
internal fun StartFlow(
    window: StartWindow,
    place: StartPlace,
    start: (StartWish, StartTarget) -> Unit,
) {
    val folder = remember(place.studyFolder) { StudyFolder(Path.of(place.studyFolder)) }
    val listing by rememberListing(folder, place.recentPaths)
    val recent = (listing as? Listing.Ready)?.recent.orEmpty()
    var choice by remember { mutableStateOf(CourseNotebook()) }
    var picking by remember { mutableStateOf<Picking?>(null) }
    val course = choice.course(Notebooks.suggestedFolder(place.courses, place.focused, recent))
    val wanted = course?.let { wantedNotebook(it, place.courses, choice.picked, place.focused) }
    val shownNotebook = rememberTargetNotebook(place, course, wanted)
    // From the home screen it is known only once the whole folder is listed, with the window long open.
    LaunchedEffect(window, course) { course?.let(window.steady::startWith) }
    val isOlder = window.steady.shown?.isOlder == true
    val active = activePicking(picking, course, isOlder)
    // When closed, something was picked on the home screen, and only what is still to be asked shows.
    if (window.isOpen && active != null) {
        val callbacks =
            PickCallbacks(
                onCourse = {
                    choice = choice.pickCourse(it, course)
                    picking = null
                },
                onNotebook = {
                    choice = choice.pickNotebook(it)
                    picking = null
                },
                onStopPicking = { picking = null },
            )
        StartPicking(active, PickerView(window, place, listing, course), callbacks)
    } else if (window.isOpen) {
        val name = course?.let { window.list.nameOf(it) ?: it.substringAfterLast('/') }
        val actions =
            StartWindowActions(
                otherCourse = { picking = Picking.COURSE },
                pickFile = { picking = Picking.FILE },
                pickNotebook = { picking = Picking.NOTEBOOK },
            )
        StartChoicesDialog(window, course, name, shownNotebook, actions)
    }
    // Over the window, which would blink if it left the screen while there is nothing to ask.
    val wish = window.wish
    if (wish != null) {
        val onStart = { ready: StartWish ->
            start(ready, place.targetFor(ready, course, choice.picked, shownNotebook, isOlder))
        }
        WishDialogs(window, wish, listing, place.courses, onStart)
    }
}

private fun activePicking(
    picking: Picking?,
    course: String?,
    isOlder: Boolean,
): Picking? =
    when {
        isOlder -> Picking.FILE
        picking == Picking.NOTEBOOK && course == null -> null
        else -> picking
    }

/** What shows while picking a course, a Notebook, or a file (or always on an older receiver). */
@Composable
private fun StartPicking(
    picking: Picking,
    view: PickerView,
    callbacks: PickCallbacks,
) {
    when (picking) {
        Picking.COURSE -> {
            val answers = WishAnswers { callbacks.onCourse(it?.course) }
            WishDialog(StartWish(null), view.listing, view.window, view.place.courses, answers)
        }

        Picking.NOTEBOOK -> {
            val course = checkNotNull(view.course)
            val pick = NotebookPick(course, view.place.listNotebooks, callbacks.onNotebook)
            StartNotebookPicker(pick, view.listing, callbacks.onStopPicking)
        }

        Picking.FILE -> {
            StartFilePicker(view.window, view.listing, view.place.courses, view.course, callbacks.onStopPicking)
        }
    }
}

/** The file list for Start, or the only window shown for an older receiver. */
@Composable
private fun StartFilePicker(
    window: StartWindow,
    listing: Listing,
    courses: CourseFolders,
    course: String?,
    onStopPicking: () -> Unit,
) {
    val isOlder = window.steady.shown?.isOlder == true
    val dismiss = { if (isOlder) window.close() else onStopPicking() }
    val queue = { of: String, about: String ->
        onStopPicking()
        window.choose(StartWish(of, about, forQueue = true))
    }
    val picked = FilePicked(queue.takeUnless { isOlder }) { of, about -> window.choose(StartWish(of, about)) }
    WhenListed(listing, stringResource(R.string.start), dismiss) { listed ->
        StartDialog(listed.tree, courses, course, dismiss, picked)
    }
}

/** Asks what is still to be asked about [wish], one at a time, and then sends it on its way, once. */
@Composable
private fun WishDialogs(
    window: StartWindow,
    wish: StartWish,
    listing: Listing,
    courses: CourseFolders,
    start: (StartWish) -> Unit,
) {
    val go = {
        window.wish = null
        if (wish.forQueue) {
            window.add(wish)
        } else {
            window.close()
            start(wish)
        }
    }
    WishDialog(wish, listing, window, courses, WishAnswers(go) { window.wish = it })
}

/**
 * The next question about [wish], or none. What he tapped in the tree is there, and so is its Course
 * folder, so only the other wishes wait for the [listing].
 */
@Composable
private fun WishDialog(
    wish: StartWish,
    listing: Listing,
    window: StartWindow,
    courses: CourseFolders,
    answers: WishAnswers,
) {
    val tree = (listing as? Listing.Ready)?.tree
    if (tree == null && wish.about == null) {
        WhenListed(listing, stringResource(R.string.start), { answers.onAnswer(null) }) {}
        return
    }
    val folders = remember(tree, courses) { tree?.courseFolders(courses).orEmpty() }
    val question = wish.question(window.list) { path -> wish.about != null || folders.any { it.path == path } }
    if (question == null) {
        LaunchedEffect(wish) { answers.nothingToAsk() }
    } else {
        StartQuestionDialog(question, wish, window.list, folders, answers.onAnswer)
    }
}
