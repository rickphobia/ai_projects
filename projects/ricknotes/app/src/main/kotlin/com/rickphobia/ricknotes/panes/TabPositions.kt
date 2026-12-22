package com.rickphobia.ricknotes.panes

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rickphobia.ricknotes.core.layout.Layout
import com.rickphobia.ricknotes.core.layout.TabPosition
import com.rickphobia.ricknotes.core.layout.paneAt
import com.rickphobia.ricknotes.files.PdfEntry
import com.rickphobia.ricknotes.settings.LayoutSetting
import com.rickphobia.ricknotes.viewer.ReadingPosition
import com.rickphobia.ricknotes.viewer.ReadingPositions
import com.rickphobia.ricknotes.viewer.ZoomLimits
import java.io.File

/**
 * Where a Document not yet in a Tab opens: where it was last left, from [positions], or the top.
 */
internal fun startPosition(
    positions: ReadingPositions,
    pdf: PdfEntry,
): TabPosition {
    val position = positions.load(pdf.path) ?: ReadingPosition(0, ZoomLimits.FILL_WIDTH)
    return TabPosition(position.pageIndex, position.zoom)
}

/** The PDF at tree [path] in [studyFolder]. */
internal fun pdfAt(
    studyFolder: String,
    path: String,
) = PdfEntry(
    File(studyFolder, path).path,
    path.substringBeforeLast('/', missingDelimiterValue = ""),
    path.substringAfterLast('/'),
)

/**
 * The reading position of the Tab of [path] in the Pane at [place]: kept in the Layout, so the Tab comes back
 * where it was, and in the Document's own [ReadingPositions], so it reopens there after its Tab is
 * closed. The same Document in the other Pane has its own position.
 */
internal class TabPositions(
    private val layout: LayoutSetting<*>,
    private val place: Int,
    private val path: String,
    private val documents: ReadingPositions,
) : ReadingPositions {
    // What the Tab's viewer last loaded or saved.
    private var known by mutableStateOf<ReadingPosition?>(null)

    override fun load(documentPath: String): ReadingPosition? = inLayout().also { known = it }

    override fun movedTo(documentPath: String): ReadingPosition? = inLayout()?.takeIf { it != known }

    private fun inLayout(): ReadingPosition? =
        layout.layout.run {
            val (pane, tab) = find() ?: return null
            val position = panes[pane].tabs[tab].position
            ReadingPosition(position.pageIndex, position.zoom)
        }

    override fun save(
        documentPath: String,
        position: ReadingPosition,
    ) {
        known = position
        documents.save(documentPath, position)
        // A closed Tab saves its position as it goes: then only the Document keeps it.
        layout.change {
            find()?.let { (pane, tab) -> moved(pane, tab, TabPosition(position.pageIndex, position.zoom)) } ?: this
        }
    }

    override fun delete(documentPath: String) = documents.delete(documentPath)

    // The indexes of the Tab's Pane and of the Tab in it, or null once it is closed.
    private fun Layout.find(): Pair<Int, Int>? {
        val pane = paneAt(place) ?: return null
        val tab = panes[pane].tabs.indexOfFirst { it.path == path }
        return if (tab < 0) null else pane to tab
    }
}
