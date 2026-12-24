package com.rickphobia.ricknotes.start

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.studyfolder.CourseFolders
import com.rickphobia.ricknotes.core.studyfolder.TreeNode
import com.rickphobia.ricknotes.home.PICKER_MAX_HEIGHT
import com.rickphobia.ricknotes.home.find

/**
 * Asks what to start with: "Carry on" in the [suggested] Course folder of [tree], or a folder or PDF in
 * it. Without a suggestion, or for another course, it asks for one of [courses] first. [picked] gets
 * the Course folder and what was picked in it, null for "Carry on".
 */
@Composable
internal fun StartDialog(
    tree: TreeNode.Folder,
    courses: CourseFolders,
    suggested: String?,
    onDismiss: () -> Unit,
    picked: FilePicked,
) {
    var course by remember { mutableStateOf(suggested?.let(tree::find)) }
    var shown by remember(course) { mutableStateOf(course) }
    val inCourse = course
    val folder = shown
    if (inCourse == null || folder == null) {
        val found = remember(tree, courses) { tree.courseFolders(courses) }
        PickDialog(
            title = stringResource(R.string.start_which_course),
            picks = Picks(found, { it.path }, { it.path }) { course = it },
            onDismiss = onDismiss,
        ) {
            if (found.isEmpty()) Text(stringResource(R.string.start_no_course))
        }
        return
    }
    val atTop = folder.path == inCourse.path
    val confirm = stringResource(if (atTop) R.string.start_carry_on else R.string.start_this_folder)
    PickDialog(
        title = stringResource(R.string.start_in, inCourse.name),
        picks =
            Picks(
                folder.children.filterNot { it is TreeNode.OrphanedInk },
                { it.path },
                { if (it is TreeNode.Folder) "${it.name}  ›" else it.name },
                picked.onQueue?.let { add -> { add(inCourse.path, it.path) } },
            ) { if (it is TreeNode.Folder) shown = it else picked.onStart(inCourse.path, it.path) },
        onDismiss = onDismiss,
        confirm = { TextButton({ picked.onStart(inCourse.path, folder.path.takeUnless { atTop }) }) { Text(confirm) } },
    ) {
        if (atTop) {
            Text(stringResource(R.string.start_help))
            TextButton(onClick = { course = null }) { Text(stringResource(R.string.start_other_course)) }
        } else {
            Text(folder.path.removePrefix("${inCourse.path}/"), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { shown = tree.find(folder.path.substringBeforeLast('/')) }) {
                Text(stringResource(R.string.folder_up))
            }
        }
    }
}

/** What a pick does. With [onQueue] each folder and PDF can go in the queue instead. */
internal class FilePicked(
    val onQueue: ((course: String, about: String) -> Unit)?,
    val onStart: (course: String, about: String?) -> Unit,
)

/** What a list shows of each of [nodes], and what a tap on one does. [onQueue] puts one in the queue. */
internal class Picks<T : Any>(
    val nodes: List<T>,
    val key: (T) -> String,
    val label: (T) -> String,
    val onQueue: ((T) -> Unit)? = null,
    val onPick: (T) -> Unit,
)

/** The list of [picks], below what is on [top]. */
@Composable
internal fun <T : Any> PickDialog(
    title: String,
    picks: Picks<T>,
    onDismiss: () -> Unit,
    confirm: @Composable () -> Unit = {},
    top: @Composable () -> Unit,
) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
        Column {
            top()
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = PICKER_MAX_HEIGHT)) {
                items(picks.nodes, key = picks.key) { node ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = picks.label(node),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f).clickable { picks.onPick(node) }.padding(vertical = 12.dp),
                        )
                        picks.onQueue?.let { add ->
                            TextButton(onClick = { add(node) }) { Text(stringResource(R.string.start_add)) }
                        }
                    }
                }
            }
        }
    },
    confirmButton = confirm,
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
)

/** The Course folders in this folder, in the tree's order. */
internal fun TreeNode.Folder.courseFolders(courses: CourseFolders): List<TreeNode.Folder> =
    children.filterIsInstance<TreeNode.Folder>().flatMap { folder ->
        listOf(folder).filter { courses.isCourse(it.path) } + folder.courseFolders(courses)
    }
