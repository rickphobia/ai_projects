package com.rickphobia.ricknotes.core.studyfolder

/**
 * Which folders are Course folders. A folder two levels inside the Study folder
 * (`y1s1/circuit`) is one unless it is in [unmarked] or the folder holding it is in [marked]: a
 * course marked by hand (`Calc`) keeps its subfolders (`Calc/week1`). Any folder in [marked] is one too.
 * Folders are named by tree path. Changing a mark only changes these lists, never any files.
 */
data class CourseFolders(
    val marked: Set<String> = emptySet(),
    val unmarked: Set<String> = emptySet(),
) {
    fun isCourse(folder: String): Boolean = folder in marked || (isDefault(folder) && folder !in unmarked)

    private fun isDefault(folder: String) = depthOf(folder) == COURSE_DEPTH && parentOf(folder) !in marked

    /** The nearest Course folder at or above [folder], or null when it is in no course. */
    fun courseFolderOf(folder: String): String? =
        generateSequence(folder.takeIf { it.isNotEmpty() }) { parentOf(it) }.firstOrNull(::isCourse)

    /** The Course folder of the Document at tree [path], or null when it is in no course. */
    fun courseFolderOfDocument(path: String): String? = parentOf(path)?.let(::courseFolderOf)

    /** These folders with [folder] made a Course folder. Only lists a folder the default leaves out. */
    fun mark(folder: String): CourseFolders {
        val allowed = copy(unmarked = unmarked - folder)
        return if (allowed.isCourse(folder)) allowed else allowed.copy(marked = marked + folder)
    }

    /** These folders with [folder] no longer a Course folder. Only lists a folder the default makes one. */
    fun unmark(folder: String): CourseFolders {
        val plain = copy(marked = marked - folder)
        return if (plain.isCourse(folder)) plain.copy(unmarked = unmarked + folder) else plain
    }

    /** These folders with every mark on or inside the folder [from] carried to [to]. */
    fun renamed(
        from: String,
        to: String,
    ): CourseFolders =
        CourseFolders(
            marked = marked.mapTo(mutableSetOf()) { renamedPath(it, from, to) ?: it },
            unmarked = unmarked.mapTo(mutableSetOf()) { renamedPath(it, from, to) ?: it },
        )

    companion object {
        // Semester → course, as the tablet's `usm` folder holds them (`y1s1/circuit`): decision 0011.
        const val COURSE_DEPTH = 2

        fun depthOf(folder: String) = if (folder.isEmpty()) 0 else folder.count { it == '/' } + 1

        private fun parentOf(path: String): String? = if ('/' in path) path.substringBeforeLast('/') else null
    }
}
