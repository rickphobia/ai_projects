package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.PageId

internal val THUMBNAIL_MARGIN = 16.dp
private val ROW_GAP = 6.dp
private val PAGE_EDGE = 1.dp
private val CURRENT_PAGE_EDGE = 3.dp

/**
 * [pages] as thumbnails, numbered like the page counter, with page [current] marked and kept in view
 * as it changes. [thumbnail] is only asked for the rows in view. Tapping one gives it to [onPick].
 */
@Composable
internal fun ThumbnailList(
    pages: List<DocumentPage>,
    current: Int,
    onPick: (PageId) -> Unit,
    thumbnail: @Composable (DocumentPage) -> ImageBitmap?,
) {
    val list = rememberLazyListState(current)
    // By ID: a page inserted above moves the number on, not the page the student is on.
    LaunchedEffect(list, pages.getOrNull(current)?.id) {
        if (current in pages.indices && !list.layoutInfo.showsWholeRow(current)) list.scrollToItem(current)
    }
    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(vertical = ROW_GAP)) {
        itemsIndexed(pages, key = { _, page -> page.id.value }) { index, page ->
            ThumbnailRow(page, index + 1, index == current, { onPick(page.id) }, thumbnail(page))
        }
    }
}

private fun LazyListLayoutInfo.showsWholeRow(index: Int): Boolean =
    visibleItemsInfo.any {
        it.index == index && it.offset >= viewportStartOffset && it.offset + it.size <= viewportEndOffset
    }

@Composable
private fun ThumbnailRow(
    page: DocumentPage,
    number: Int,
    current: Boolean,
    onClick: () -> Unit,
    image: ImageBitmap?,
) {
    val description = stringResource(R.string.thumbnail, number)
    val colours = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .selectable(current, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = THUMBNAIL_MARGIN, vertical = ROW_GAP),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val edge = if (current) CURRENT_PAGE_EDGE else PAGE_EDGE
        // The page's shape from the start, so the rows never jump as thumbnails arrive.
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(page.size.aspectRatio)
                .background(Color.White)
                .border(edge, if (current) colours.primary else colours.outlineVariant),
        ) {
            image?.let { Image(it, null, Modifier.fillMaxSize().padding(edge), contentScale = ContentScale.FillBounds) }
        }
        Text(
            number.toString(),
            color = if (current) colours.primary else colours.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}
