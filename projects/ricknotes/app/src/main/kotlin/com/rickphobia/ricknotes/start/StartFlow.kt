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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.nio.file.Path

private enum class Picking { COURSE, FILE, NOTEBOOK }

private data class LookupKey(
    val course: String,
    val wanted: String?,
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
    var lookedUp by remember { mutableStateOf<Pair<LookupKey, TargetNotebook>?>(null) }
    var picking by remember { mutableStateOf<Picking?>(null) }
    val course = choice.course(Notebooks.suggestedFolder(place.courses, place.focused, recent))
    val key = course?.let { LookupKey(it, wantedNotebook(it, place.courses, choice.picked, place.focused)) }
    LaunchedEffect(key, place) {
        if (key == null) return@LaunchedEffect
        val found = withContext(Dispatchers.IO) { place.findNotebook(key.course, key.wanted) }
        val target = found?.let(TargetNotebook::Found) ?: TargetNotebook.New
        if (isActive) lookedUp = key to target
    }
    val shownNotebook =
        when {
            key == null -> TargetNotebook.NoCourse
            lookedUp?.first == key -> lookedUp?.second ?: TargetNotebook.Loading
            else -> TargetNotebook.Loading
        }
    // From the home screen it is known only once the whole folder is listed, with the window long open.
    LaunchedEffect(window, course) { course?.let(window.steady::startWith) }
    val wish = window.wish
    val isOlder = window.steady.shown?.isOlder == true
    if (!window.isOpen) {
        // Something was picked on the home screen, and only what is still to be asked shows.
    } else if (picking == Picking.COURSE) {
        val answers =
            WishAnswers {
                choice = choice.pickCourse(it?.course, course)
                picking = null
            }
        WishDialog(StartWish(null), listing, window, place.courses, answers)
    } else if (picking == Picking.NOTEBOOK && course != null) {
        val pick =
            NotebookPick(course, place.listNotebooks) { chosen ->
                choice = choice.pickNotebook(chosen)
                picking = null
            }
        StartNotebookPicker(pick, listing) { picking = null }
    } else if (picking == Picking.FILE || isOlder) {
        val dismiss = { if (isOlder) window.close() else picking = null }
        val queue = { of: String, about: String ->
            picking = null
            window.choose(StartWish(of, about, forQueue = true))
        }
        val picked = FilePicked(queue.takeUnless { isOlder }) { of, about -> window.choose(StartWish(of, about)) }
        WhenListed(listing, stringResource(R.string.start), dismiss) { listed ->
            StartDialog(listed.tree, place.courses, course, dismiss, picked)
        }
    } else {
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
    if (wish != null) {
        val onStart = { ready: StartWish ->
            start(ready, place.targetFor(ready, course, choice.picked, shownNotebook))
        }
        WishDialogs(window, wish, listing, place.courses, onStart)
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
