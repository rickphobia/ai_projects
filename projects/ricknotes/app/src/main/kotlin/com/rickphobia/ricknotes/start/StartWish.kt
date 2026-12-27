package com.rickphobia.ricknotes.start

import com.rickphobia.ricknotes.core.scratch.LastStart
import com.rickphobia.ricknotes.core.scratch.QueueWish
import com.rickphobia.ricknotes.core.scratch.Start
import com.rickphobia.ricknotes.core.scratch.StartEntry
import com.rickphobia.ricknotes.core.scratch.StartWords
import com.rickphobia.ricknotes.core.scratch.StartsList
import com.rickphobia.ricknotes.core.studyfolder.CourseFolders

/**
 * What the student picked, to start or, [forQueue], for later: the folder or PDF [about], his own [words]
 * or a list's [entry]; with none it is "Carry on". [course] is null until it is known which Course folder.
 * [courseId] is the course he said that folder is. [again] is a Start still on its way, until he says that
 * this one is to go too.
 */
internal data class StartWish(
    val course: String?,
    val about: String? = null,
    val words: String? = null,
    val entry: StartEntry? = null,
    val courseId: String? = null,
    val forQueue: Boolean = false,
    val again: LastStart? = null,
) {
    /** What has to be asked before it can go, or null. [isCourse] tells whether a tree path is a Course folder here. */
    fun question(
        list: StartsList,
        isCourse: (String) -> Boolean,
    ): StartQuestion? =
        when {
            course == null || !isCourse(course) -> StartQuestion.WhichFolder(entry)
            courseId == null && list.asksCourse(course, entry) -> StartQuestion.WhichCourse(course)
            again != null -> StartQuestion.Again(again)
            else -> null
        }

    fun start(document: String) = Start(document, checkNotNull(course), about, entry?.id, words, courseId)

    fun queued(): QueueWish {
        val title = words ?: checkNotNull(about).substringAfterLast('/').removeSuffix(".pdf")
        return QueueWish(StartWords.title(title), checkNotNull(course), about, words, courseId)
    }
}

/** What is asked before a [StartWish] goes. */
internal sealed interface StartQuestion {
    /** Which Course folder, of [entry]'s course if it is for one. */
    data class WhichFolder(
        val entry: StartEntry?,
    ) : StartQuestion

    data class WhichCourse(
        val folder: String,
    ) : StartQuestion

    /** Whether to start although [last] is still on its way. */
    data class Again(
        val last: LastStart,
    ) : StartQuestion
}

/**
 * Where a Start is tapped: in [studyFolder], with the Document at tree path [focused] showing, if any.
 * [findNotebook] and [listNotebooks] are read-only and slow: call them off the main thread.
 */
internal class StartPlace(
    val studyFolder: String,
    val recentPaths: () -> List<String>,
    val courses: CourseFolders,
    val focused: String?,
    val findNotebook: (course: String, wanted: String?) -> String? = { _, _ -> null },
    val listNotebooks: (course: String, paths: List<String>) -> List<String> = { _, _ -> emptyList() },
)
