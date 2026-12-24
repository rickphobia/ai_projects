package com.rickphobia.ricknotes.home

import androidx.annotation.StringRes
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.studyfolder.TreeNode
import com.rickphobia.ricknotes.start.LocalStart

internal class RowMenuActions(
    val courses: CourseFolderActions,
    val edits: TreeEditMenu?,
)

/** A row's long-press menu: a folder's Course mark, and the edits where they are offered. */
@Composable
internal fun RowMenu(
    node: TreeNode,
    shown: Boolean,
    course: Boolean,
    actions: RowMenuActions,
    onDismiss: () -> Unit,
) {
    val edits = actions.edits
    val choose = { action: () -> Unit ->
        onDismiss()
        action()
    }
    DropdownMenu(expanded = shown, onDismissRequest = onDismiss) {
        if (node is TreeNode.Folder) {
            val courses = actions.courses
            MenuItem(if (course) R.string.unmark_course else R.string.mark_as_course) {
                choose { if (course) courses.unmark(node.path) else courses.mark(node.path) }
            }
            if (edits != null) {
                MenuItem(R.string.new_folder) { choose { edits.newFolder(node.path) } }
                MenuItem(R.string.new_notebook) { choose { edits.newNotebook(node.path) } }
            }
        }
        if (edits != null && node is TreeNode.OrphanedInk) {
            MenuItem(R.string.link_to_pdf) { choose { edits.linkToPdf(node) } }
        } else if (edits != null) {
            MenuItem(R.string.rename) { choose { edits.rename(node) } }
            MenuItem(R.string.move_to) { choose { edits.moveTo(node) } }
            LocalStart.current.queue(node)?.let { add -> MenuItem(R.string.start_add) { choose(add) } }
        }
    }
}

@Composable
private fun MenuItem(
    @StringRes label: Int,
    onClick: () -> Unit,
) {
    DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = onClick)
}
