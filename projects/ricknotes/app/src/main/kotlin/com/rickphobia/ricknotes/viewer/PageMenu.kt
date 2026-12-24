package com.rickphobia.ricknotes.viewer

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.ink.DocumentInk
import com.rickphobia.ricknotes.toolbar.MenuOverPage

/** The name of [this] background, as the page menu and New Notebook show it. */
@StringRes
internal fun PageBackground.label(): Int =
    when (this) {
        PageBackground.BLANK -> R.string.background_blank
        PageBackground.LINED -> R.string.background_lined
        PageBackground.GRID -> R.string.background_grid
        PageBackground.DOTTED -> R.string.background_dotted
    }

/**
 * The page menu and the page indicator, for the current page of [shown]. A new Inserted page is
 * scrolled to once it is laid out; a read-only Document has no page menu. On a Chapter's last
 * page, or with all of it in view below 1x, Add page adds one with the Notebook's background.
 * A page [copyPaste] adds is scrolled to as well.
 */
@Composable
internal fun PageControls(
    document: OpenDocument,
    shown: ShownPages,
    position: ChapterPosition,
    copyPaste: CopyPaste,
    modifier: Modifier,
) {
    val ink = document.ink
    val pages = shown.pages
    val current = shown.current
    var scrollTo by copyPaste.newPage
    LaunchedEffect(scrollTo, pages) {
        val index = pages.indexOfFirst { it.id == scrollTo }
        if (index >= 0) {
            position.goTo(index, pages[index].id)
            // A copied area is in the middle of its new page, which zoomed in can be off the screen.
            if (ink.picturesOn(pages[index].id).isNotEmpty()) position.centre(shown.screen)
            scrollTo = null
        }
    }
    val lastShows by remember(position, pages.lastIndex) {
        derivedStateOf {
            val info = position.list.layoutInfo
            showsWhole(visiblePages(info), info.viewportSize.height, pages.lastIndex)
        }
    }
    val atLastPage = lastShows || current == pages.lastIndex
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (ink.notebook != null && !ink.readOnly && atLastPage) {
            AddPageButton(onClick = { scrollTo = ink.addNotebookPage(pages.map { it.id })?.id })
        }
        if (!ink.readOnly && current in pages.indices) {
            PageMenu(shown, ink, copyPaste, onInserted = { scrollTo = it })
        }
        PageNavigator(
            pageIndex = current,
            pages = pages,
            onJump = document.chapters::jumpTo,
        )
    }
}

/** The [pages] of the Chapter in view, the place of the [current] one, and the [screen] they show on. */
internal class ShownPages(
    val pages: List<DocumentPage>,
    val current: Int,
    val screen: ViewportSize,
)

/**
 * The page menu for the current page of [shown]: Insert page after, with a choice of background,
 * Paste when there is a picture to paste, and Remove page on an Inserted page, which asks first if it
 * has ink. The PDF's own pages have no Remove. [onInserted] gets the new page's ID.
 */
@Composable
private fun PageMenu(
    shown: ShownPages,
    ink: DocumentInk,
    copyPaste: CopyPaste,
    onInserted: (PageId) -> Unit,
) {
    val page = shown.pages[shown.current]
    val number = shown.current + 1
    val onlyPage = ink.notebook != null && shown.pages.size == 1
    var open by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf<PageId?>(null) }
    Box {
        PageMenuButton(onClick = { open = true })
        MenuOverPage(expanded = open, onDismissRequest = { open = false }) {
            Text(
                stringResource(R.string.insert_page_after, number),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
            PageBackground.entries.forEach { background ->
                DropdownMenuItem(
                    text = { Text(stringResource(background.label())) },
                    onClick = {
                        open = false
                        ink.insertPageAfter(page.id, background)?.let { onInserted(it.id) }
                    },
                )
            }
            PasteItem(copyPaste) {
                open = false
                copyPaste.pasteOnto(page.id, shown.screen)
            }
            if (page.inserted) {
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.remove_page, number)) },
                    onClick = {
                        open = false
                        if (onlyPage || ink.hasInk(page.id)) confirming = page.id else ink.removePage(page.id)
                    },
                )
            }
        }
    }
    if (onlyPage && confirming != null) {
        val dismiss = { confirming = null }
        AlertDialog(
            onDismissRequest = dismiss,
            text = { Text(stringResource(R.string.chapter_needs_page)) },
            confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.ok)) } },
        )
        return
    }
    confirming?.let { id ->
        ConfirmRemovePage(
            onRemove = {
                confirming = null
                ink.removePage(id)
            },
            onDismiss = { confirming = null },
        )
    }
}

/** Paste under a divider, or nothing if the clipboard holds no picture as the menu opens. */
@Composable
private fun PasteItem(
    copyPaste: CopyPaste,
    onClick: () -> Unit,
) {
    if (!remember { copyPaste.pasteOffered }) return
    HorizontalDivider()
    DropdownMenuItem(text = { Text(stringResource(R.string.paste)) }, onClick = onClick)
}

@Composable
private fun AddPageButton(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = MENU_BUTTON_ALPHA),
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
    ) {
        Text(
            stringResource(R.string.add_page),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun PageMenuButton(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = MENU_BUTTON_ALPHA),
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
    ) {
        Icon(
            painterResource(R.drawable.ic_more_vert),
            contentDescription = stringResource(R.string.page_menu),
            modifier = Modifier.padding(4.dp),
        )
    }
}

@Composable
private fun ConfirmRemovePage(
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.remove_page_title)) },
        text = { Text(stringResource(R.string.remove_page_text)) },
        confirmButton = { TextButton(onClick = onRemove) { Text(stringResource(R.string.remove)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// The same see-through dark as the page indicator beside it.
private const val MENU_BUTTON_ALPHA = 0.8f
