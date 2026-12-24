package com.rickphobia.ricknotes.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.studyfolder.StudyFolder
import com.rickphobia.ricknotes.core.studyfolder.TreeNode

internal val PICKER_MAX_HEIGHT = 360.dp

/**
 * What a folder is picked for. It opens at the tree path [start] (the top if it is gone), or for a
 * move at the folder [moving] is in, leaving out [moving] itself.
 */
internal class FolderQuestion(
    val title: String,
    val confirm: String,
    val start: String = "",
    val moving: TreeNode? = null,
)

/** Asks [question] with the folders of [tree]; [onPick] gets the picked tree path. */
@Composable
internal fun FolderPickerDialog(
    tree: TreeNode.Folder,
    question: FolderQuestion,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    val moving = question.moving
    val from = moving?.path?.substringBeforeLast('/', missingDelimiterValue = "")
    var path by rememberSaveable { mutableStateOf(from ?: question.start) }
    val folder = tree.find(path) ?: tree
    val places = folder.children.filterIsInstance<TreeNode.Folder>().filter { it.path != moving?.path }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(question.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    folder.path.ifEmpty { stringResource(R.string.tree_study_folder_top) },
                    style = MaterialTheme.typography.titleMedium,
                )
                if (folder.path.isNotEmpty()) {
                    TextButton(onClick = { path = folder.path.substringBeforeLast('/', missingDelimiterValue = "") }) {
                        Text(stringResource(R.string.folder_up))
                    }
                }
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = PICKER_MAX_HEIGHT)) {
                    items(places, key = { it.path }) { place ->
                        Text(
                            text = place.name,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier =
                                Modifier.fillMaxWidth().clickable { path = place.path }.padding(
                                    vertical = 12.dp,
                                ),
                        )
                    }
                }
            }
        },
        // Moving to where it already is would only be refused.
        confirmButton = {
            TextButton(onClick = { onPick(folder.path) }, enabled = folder.path != from) {
                Text(question.confirm)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * Lists [folder] for a dialog shown where no tree is at hand, then shows [content]. Until then, or
 * when listing fails, a dialog called [title] says so.
 */
@Composable
internal fun WhenListed(
    folder: StudyFolder,
    recentPaths: () -> List<String>,
    title: String,
    onDismiss: () -> Unit,
    content: @Composable (Listing.Ready) -> Unit,
) {
    val listing by rememberListing(folder, recentPaths)
    WhenListed(listing, title, onDismiss, content)
}

/** The same for a [listing] that is under way already. */
@Composable
internal fun WhenListed(
    listing: Listing,
    title: String,
    onDismiss: () -> Unit,
    content: @Composable (Listing.Ready) -> Unit,
) {
    when (listing) {
        is Listing.Ready -> {
            content(listing)
        }

        else -> {
            val message = (listing as? Listing.Failed)?.message ?: stringResource(R.string.listing_pdfs)
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(title) },
                text = { Text(message) },
                confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
            )
        }
    }
}

internal fun TreeNode.Folder.find(path: String): TreeNode.Folder? =
    if (this.path == path) {
        this
    } else {
        children.filterIsInstance<TreeNode.Folder>().firstNotNullOfOrNull { it.find(path) }
    }
