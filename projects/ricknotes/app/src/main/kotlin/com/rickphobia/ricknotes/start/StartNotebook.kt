package com.rickphobia.ricknotes.start

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.studyfolder.CourseFolders
import com.rickphobia.ricknotes.core.studyfolder.StudyNotebooks
import com.rickphobia.ricknotes.core.studyfolder.TreeNode
import com.rickphobia.ricknotes.home.Listing
import com.rickphobia.ricknotes.home.WhenListed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

private val NOTEBOOK_LINE_HEIGHT = 48.dp
private const val PDF_SUFFIX = ".pdf"
private const val OTHER_NOTEBOOK = ""

/** Tracks the window's chosen course and Change pick; leaving a course drops its pick. */
internal data class CourseNotebook(
    val otherCourse: String? = null,
    val picked: String? = null,
) {
    fun course(suggested: String?): String? = otherCourse ?: suggested

    fun pickCourse(
        chosen: String?,
        currentCourse: String?,
    ): CourseNotebook =
        if (chosen == null) {
            this
        } else {
            CourseNotebook(otherCourse = chosen, picked = picked.takeIf { chosen == currentCourse })
        }

    fun pickNotebook(path: String): CourseNotebook = copy(picked = path)
}

private data class LookupKey(
    val course: String,
    val wanted: String?,
)

/** What the Start window's Notebook line shows. */
internal sealed interface TargetNotebook {
    data object NoCourse : TargetNotebook

    data object Loading : TargetNotebook

    /** An existing Notebook at tree [path] in the window's course. */
    data class Found(
        val path: String,
    ) : TargetNotebook

    /** The course has no Notebook yet; Start will make "Study notes". */
    data object New : TargetNotebook
}

/** Which Notebook to ask for when starting a wish, and what the window [named] to compare with what opens. */
internal data class StartTarget(
    val wanted: String? = null,
    val named: String? = null,
)

/** A Document's file name without `.pdf`, for a sentence. */
internal fun notebookName(path: String): String = path.substringAfterLast('/').removeSuffix(PDF_SUFFIX)

/** A Document's path inside [course], without `.pdf`, so repeated names in subfolders stay distinct. */
internal fun notebookLabel(
    path: String,
    course: String,
): String = path.removePrefix("$course/").removeSuffix(PDF_SUFFIX)

/**
 * The Notebook to ask for in [course]: what he picked with Change if it is in [course], else the
 * Document showing if it is in [course].
 */
internal fun wantedNotebook(
    course: String,
    courses: CourseFolders,
    picked: String?,
    focused: String?,
): String? =
    picked?.takeIf { courses.courseFolderOfDocument(it) == course }
        ?: focused?.takeIf { courses.courseFolderOfDocument(it) == course }

/**
 * Resolves the Notebook to ask for when [wish] starts. A wish of the window's [windowCourse] uses
 * [picked] if it is in that course, else [focused] if it is in that course. Another course's wish
 * gets none, so it uses that course's last Notebook. With an older receiver ([isOlder]), only the
 * file list showed, so the window named nothing and the note names the opened Notebook.
 */
internal fun StartPlace.targetFor(
    wish: StartWish,
    windowCourse: String?,
    picked: String?,
    shown: TargetNotebook,
    isOlder: Boolean = false,
): StartTarget {
    val targetCourse = wish.course ?: return StartTarget(named = OTHER_NOTEBOOK)
    val sameCourse = targetCourse == windowCourse
    val wanted = if (sameCourse) wantedNotebook(targetCourse, courses, picked, focused) else null
    val named =
        when {
            isOlder -> OTHER_NOTEBOOK
            sameCourse && shown is TargetNotebook.Found -> shown.path
            sameCourse && shown is TargetNotebook.New -> StudyNotebooks.NAME
            else -> OTHER_NOTEBOOK
        }
    return StartTarget(wanted, named)
}

/**
 * Whether [opened] is the Notebook the window [named]. A null [named] means no window line was
 * involved, so it counts as matched.
 */
internal fun matchesNamedNotebook(
    named: String?,
    opened: String,
): Boolean =
    named == null ||
        named == opened ||
        (named == StudyNotebooks.NAME && opened.substringAfterLast('/') == StudyNotebooks.NAME)

/** Every Document's tree path inside this folder, in the tree's order. */
internal fun TreeNode.Folder.documentPaths(): List<String> =
    children.flatMap { child ->
        when (child) {
            is TreeNode.Document -> listOf(child.path)
            is TreeNode.Folder -> child.documentPaths()
            is TreeNode.OrphanedInk -> emptyList()
        }
    }

/**
 * Looks up the Notebook for [course] and [wanted] off the main thread using [place].
 * An answer for a course or pick the student has left is never shown.
 */
@Composable
internal fun rememberTargetNotebook(
    place: StartPlace,
    course: String?,
    wanted: String?,
): TargetNotebook {
    val key = course?.let { LookupKey(it, wanted) }
    var lookedUp by remember { mutableStateOf<Pair<LookupKey, TargetNotebook>?>(null) }
    LaunchedEffect(key, place) {
        if (key != null) {
            val found = withContext(Dispatchers.IO) { place.findNotebook(key.course, key.wanted) }
            val target = found?.let(TargetNotebook::Found) ?: TargetNotebook.New
            if (isActive) lookedUp = key to target
        }
    }
    return when {
        key == null -> TargetNotebook.NoCourse
        lookedUp?.first == key -> lookedUp?.second ?: TargetNotebook.Loading
        else -> TargetNotebook.Loading
    }
}

/** One reserved-height line under Carry on naming [notebook], with Change when a course's choice is ready. */
@Composable
internal fun NotebookLine(
    notebook: TargetNotebook,
    onChange: () -> Unit,
) = Row(
    Modifier.fillMaxWidth().height(NOTEBOOK_LINE_HEIGHT),
    Arrangement.spacedBy(8.dp),
    Alignment.CenterVertically,
) {
    val words =
        when (notebook) {
            is TargetNotebook.Found -> stringResource(R.string.start_in_notebook, notebookName(notebook.path))
            TargetNotebook.New -> stringResource(R.string.start_in_new_notebook, notebookName(StudyNotebooks.NAME))
            TargetNotebook.NoCourse, TargetNotebook.Loading -> null
        }
    if (words != null) {
        Text(
            words,
            Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
        )
        TextButton(onChange) { Text(stringResource(R.string.start_notebook_change)) }
    }
}

/** What [StartNotebookPicker] needs to list and pick a Notebook of [course]. */
internal class NotebookPick(
    val course: String,
    val list: (course: String, paths: List<String>) -> List<String>,
    val onPick: (String) -> Unit,
)

/** Lists the Notebooks of [pick]'s course from [listing], found off the main thread. */
@Composable
internal fun StartNotebookPicker(
    pick: NotebookPick,
    listing: Listing,
    onDismiss: () -> Unit,
) = WhenListed(listing, stringResource(R.string.start_notebook_pick), onDismiss) { listed ->
    val allPaths = remember(listed.tree) { listed.tree.documentPaths() }
    val found by produceState<List<String>?>(initialValue = null, pick.course, allPaths) {
        value = withContext(Dispatchers.IO) { pick.list(pick.course, allPaths) }
    }
    PickDialog(
        title = stringResource(R.string.start_notebook_pick),
        picks = Picks(found.orEmpty(), { it }, { notebookLabel(it, pick.course) }, onPick = pick.onPick),
        onDismiss = onDismiss,
    ) {
        val list = found
        if (list == null) {
            Text(stringResource(R.string.start_notebook_loading))
        } else if (list.isEmpty()) {
            Text(stringResource(R.string.start_notebook_none, notebookName(StudyNotebooks.NAME)))
        }
    }
}
