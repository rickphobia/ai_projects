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

private enum class Picking { COURSE, FILE }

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
    start: (StartWish) -> Unit,
) {
    val folder = remember(place.studyFolder) { StudyFolder(Path.of(place.studyFolder)) }
    val listing by rememberListing(folder, place.recentPaths)
    val recent = (listing as? Listing.Ready)?.recent.orEmpty()
    var otherCourse by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf<Picking?>(null) }
    val course = otherCourse ?: Notebooks.suggestedFolder(place.courses, place.focused, recent)
    // From the home screen it is known only once the whole folder is listed, with the window long open.
    LaunchedEffect(window, course) { course?.let(window.steady::startWith) }
    val wish = window.wish
    val isOlder = window.steady.shown?.isOlder == true
    if (!window.isOpen) {
        // Something was picked on the home screen, and only what is still to be asked shows.
    } else if (picking == Picking.COURSE) {
        val answers =
            WishAnswers {
                otherCourse = it?.course ?: otherCourse
                picking = null
            }
        WishDialog(StartWish(null), listing, window, place.courses, answers)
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
        val actions = StartWindowActions({ picking = Picking.COURSE }, { picking = Picking.FILE })
        StartChoicesDialog(window, course, name, actions)
    }
    // Over the window, which would blink if it left the screen while there is nothing to ask.
    if (wish != null) WishDialogs(window, wish, listing, place.courses, start)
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
