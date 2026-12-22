package com.rickphobia.ricknotes.home

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.res.stringResource
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.studyfolder.TreeNode
import com.rickphobia.ricknotes.logging.AppLog

/**
 * Both Panes share one action and one set of dialogs, even when a new Tab opens. Outside the
 * Document screen there is no Focused Pane to take a course from, so it only logs.
 */
internal val LocalNewNotebook =
    staticCompositionLocalOf<() -> Unit> { { AppLog.w("+ Notebook used outside the Document screen") } }

@Composable
internal fun NotebookButton(onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(stringResource(R.string.add_notebook), maxLines = 1) }
}

/** Reuse the home tree when available. Only walk the Study folder on a Document if asked to pick. */
@Composable
internal fun NotebookFolderPicker(
    editing: TreeEditState,
    tree: TreeNode.Folder?,
    dismiss: () -> Unit,
) {
    val title = stringResource(R.string.new_notebook)
    val question = FolderQuestion(title, stringResource(R.string.pick_folder_button))
    if (tree != null) {
        FolderPickerDialog(tree, question, dismiss, editing.menu.newNotebook)
    } else {
        WhenListed(editing.studyFolder, recentPaths = { emptyList() }, title, dismiss) {
            FolderPickerDialog(it.tree, question, dismiss, editing.menu.newNotebook)
        }
    }
}
