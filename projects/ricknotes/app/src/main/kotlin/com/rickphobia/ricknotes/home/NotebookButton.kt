package com.rickphobia.ricknotes.home

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
    if (tree != null) {
        FolderPickerDialog(tree, null, dismiss, editing.menu.newNotebook)
        return
    }
    val listing by rememberListing(editing.studyFolder, recentPaths = { emptyList() })
    when (val current = listing) {
        is Listing.Ready -> {
            FolderPickerDialog(current.tree, null, dismiss, editing.menu.newNotebook)
        }

        else -> {
            val message = (current as? Listing.Failed)?.message ?: stringResource(R.string.listing_pdfs)
            AlertDialog(
                onDismissRequest = dismiss,
                title = { Text(stringResource(R.string.new_notebook)) },
                text = { Text(message) },
                confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } },
            )
        }
    }
}
