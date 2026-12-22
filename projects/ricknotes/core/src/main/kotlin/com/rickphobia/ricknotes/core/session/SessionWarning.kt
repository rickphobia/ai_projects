package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.inkfile.InkFileDamaged

/** Something the student should be told about when a Document opens. */
sealed interface SessionWarning {
    /** The PDF has [nowPages] pages but had [recordedPages] when its ink was last saved: ink may not line up. */
    data class PdfPageCountChanged(
        val recordedPages: Int,
        val nowPages: Int,
    ) : SessionWarning

    /** The Ink file's Chapters can't be used, so the Notebook is open as one Chapter. Its ink is all there. */
    data class ChaptersIgnored(
        val reason: String,
    ) : SessionWarning

    /** The Ink file can't be read, so the Document is open read-only and the file is left alone. */
    data class InkFileUnreadable(
        val error: InkFileDamaged,
    ) : SessionWarning
}
