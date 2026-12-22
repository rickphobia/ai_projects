package com.rickphobia.ricknotes.viewer

/** Where the student left a Document: the page across the middle of the screen, and the zoom. */
data class ReadingPosition(
    val pageIndex: Int,
    val zoom: Float,
) {
    fun encode(): String = "$pageIndex$SEPARATOR$zoom"

    /**
     * This position made valid for a Document of [pageCount] pages, which may have changed since it was
     * saved. Past the end, a PDF opens at its last page, but a [notebook] at its first: its last page
     * can be in a Chapter the student wasn't reading.
     */
    fun fitTo(
        pageCount: Int,
        notebook: Boolean = false,
    ): ReadingPosition =
        ReadingPosition(
            when {
                pageIndex in 0 until pageCount -> pageIndex
                notebook -> 0
                else -> pageIndex.coerceAtMost(pageCount - 1).coerceAtLeast(0)
            },
            ZoomLimits.clamp(zoom),
        )

    companion object {
        private const val SEPARATOR = ';'

        /** The position [encode] wrote, or null if [text] isn't one. */
        fun decode(text: String): ReadingPosition? {
            val parts = text.split(SEPARATOR)
            val page = parts.getOrNull(0)?.toIntOrNull()?.takeIf { it >= 0 }
            val zoom = parts.getOrNull(1)?.toFloatOrNull()
            return if (parts.size == 2 && page != null && zoom != null) ReadingPosition(page, zoom) else null
        }
    }
}

/** Where each Document's [ReadingPosition] is kept between opens, keyed by the PDF's path. */
interface ReadingPositions {
    fun load(documentPath: String): ReadingPosition?

    fun save(
        documentPath: String,
        position: ReadingPosition,
    )

    /**
     * Where the open viewer of [documentPath] should go, because something else moved its position since
     * it last loaded or saved it; null when nothing did.
     */
    fun movedTo(documentPath: String): ReadingPosition? = null

    /** Forgets [documentPath]'s position, for a Document that is no longer there under that name. */
    fun delete(documentPath: String)
}
