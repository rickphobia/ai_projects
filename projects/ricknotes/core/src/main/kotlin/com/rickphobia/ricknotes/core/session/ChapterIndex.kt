package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.inkfile.Chapter

/** Maps the visible page order to Chapter runs. A replaced PDF may have lost a boundary. */
class ChapterIndex(
    pages: List<PageId>,
    chapters: List<Chapter>,
) {
    private val indices = pages.withIndex().associate { it.value to it.index }
    val starts: List<Int> =
        chapters.mapNotNull { indices[it.firstPage] }.takeIf { it.size == chapters.size && it.isNotEmpty() }
            ?: listOf(0)

    fun chapterFor(page: PageId): Int? = indices[page]?.let { index -> starts.indexOfLast { it <= index } }
}
