package com.rickphobia.ricknotes.start

import com.rickphobia.ricknotes.core.studyfolder.CourseFolders
import com.rickphobia.ricknotes.core.studyfolder.StudyNotebooks
import com.rickphobia.ricknotes.core.studyfolder.TreeNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StartNotebookTest {
    private val courses = CourseFolders().mark("$CIRCUIT/sub")

    private fun place(focused: String?) = StartPlace("/study", { emptyList() }, courses, focused)

    @Test
    fun `wanted chooses picked over focused, ignoring paths outside the course or nested course`() {
        val focused = "$CIRCUIT/Tutorial 3.pdf"
        val picked = "$CIRCUIT/Other.pdf"
        assertEquals(focused, wantedNotebook(CIRCUIT, courses, picked = null, focused = focused))
        assertEquals(picked, wantedNotebook(CIRCUIT, courses, picked = picked, focused = focused))
        assertEquals(focused, wantedNotebook(CIRCUIT, courses, picked = "$CALC/Other.pdf", focused = focused))
        assertEquals(focused, wantedNotebook(CIRCUIT, courses, picked = "$CIRCUIT/sub/Nested.pdf", focused = focused))
        assertNull(wantedNotebook(CALC, courses, picked = picked, focused = focused))
    }

    @Test
    fun `changing course clears picked and returning restores the Notebook he is in`() {
        val focused = "$CIRCUIT/Tutorial 3.pdf"
        var state = CourseNotebook()
        assertEquals(CIRCUIT, state.course(CIRCUIT))
        assertEquals(focused, wantedNotebook(CIRCUIT, courses, state.picked, focused))

        state = state.pickNotebook("$CIRCUIT/Other.pdf")
        assertEquals("$CIRCUIT/Other.pdf", wantedNotebook(CIRCUIT, courses, state.picked, focused))

        // Cancelling the course picker keeps the current pick.
        state = state.pickCourse(null, CIRCUIT)
        assertEquals("$CIRCUIT/Other.pdf", state.picked)

        // Switching to another course drops the pick and asks for that course's last Notebook.
        state = state.pickCourse(CALC, CIRCUIT)
        assertEquals(CALC, state.course(CIRCUIT))
        assertNull(state.picked)
        assertNull(wantedNotebook(CALC, courses, state.picked, focused))

        // Switching back to the first course restores the focused Notebook.
        state = state.pickCourse(CIRCUIT, CALC)
        assertEquals(CIRCUIT, state.course(CIRCUIT))
        assertNull(state.picked)
        assertEquals(focused, wantedNotebook(CIRCUIT, courses, state.picked, focused))
    }

    @Test
    fun `targetFor passes focused while loading and clears wanted for another course`() {
        val focused = "$CIRCUIT/Tutorial 3.pdf"
        val p = place(focused)

        val sameFound = p.targetFor(StartWish(CIRCUIT), CIRCUIT, null, TargetNotebook.Found(focused))
        assertEquals(StartTarget(wanted = focused, named = focused), sameFound)

        val sameLoading = p.targetFor(StartWish(CIRCUIT), CIRCUIT, null, TargetNotebook.Loading)
        assertEquals(StartTarget(wanted = focused, named = ""), sameLoading)
        assertFalse(matchesNamedNotebook(sameLoading.named, focused))

        val sameNew = p.targetFor(StartWish(CIRCUIT), CIRCUIT, null, TargetNotebook.New)
        assertEquals(StartTarget(wanted = focused, named = StudyNotebooks.NAME), sameNew)
        assertTrue(matchesNamedNotebook(sameNew.named, "$CIRCUIT/Study notes.pdf"))
        assertFalse(matchesNamedNotebook(sameNew.named, "$CIRCUIT/Study notes (2).pdf"))

        val other = p.targetFor(StartWish(CALC), CIRCUIT, "$CIRCUIT/Picked.pdf", TargetNotebook.Found(focused))
        assertEquals(StartTarget(wanted = null, named = ""), other)
        assertFalse(matchesNamedNotebook(other.named, "$CALC/Study notes.pdf"))

        val otherWhenNew = p.targetFor(StartWish(CALC), CIRCUIT, null, TargetNotebook.New)
        assertEquals(StartTarget(wanted = null, named = ""), otherWhenNew)
        assertFalse(matchesNamedNotebook(otherWhenNew.named, "$CALC/Study notes.pdf"))
    }

    @Test
    fun `targetFor keeps focused for a wish of its course when the window shows another`() {
        val focused = "$CIRCUIT/Tutorial 3.pdf"
        val p = place(focused)

        val target =
            p.targetFor(StartWish(CIRCUIT), CALC, "$CALC/Picked.pdf", TargetNotebook.Found("$CALC/Picked.pdf"))
        assertEquals(StartTarget(wanted = focused, named = ""), target)
        assertFalse(matchesNamedNotebook(target.named, focused))
    }

    @Test
    fun `targetFor leaves named blank on an older receiver so the note names what opened`() {
        val focused = "$CIRCUIT/Tutorial 3.pdf"
        val p = place(focused)

        val olderFound =
            p.targetFor(StartWish(CIRCUIT), CIRCUIT, null, TargetNotebook.Found(focused), isOlder = true)
        assertEquals(StartTarget(wanted = focused, named = ""), olderFound)
        assertFalse(matchesNamedNotebook(olderFound.named, focused))

        val olderNew = p.targetFor(StartWish(CIRCUIT), CIRCUIT, null, TargetNotebook.New, isOlder = true)
        assertEquals(StartTarget(wanted = focused, named = ""), olderNew)
        assertFalse(matchesNamedNotebook(olderNew.named, "$CIRCUIT/Study notes.pdf"))
    }

    @Test
    fun `names drop pdf suffix and labels keep subfolders`() {
        assertEquals("Tutorial 3", notebookName("$CIRCUIT/w1/Tutorial 3.pdf"))
        assertEquals("w1/Tutorial 3", notebookLabel("$CIRCUIT/w1/Tutorial 3.pdf", CIRCUIT))
        assertEquals("Tutorial 3", notebookLabel("$CIRCUIT/Tutorial 3.pdf", CIRCUIT))
    }

    @Test
    fun `documentPaths collects only documents in tree order`() {
        val tree =
            TreeNode.Folder(
                "",
                "",
                listOf(
                    TreeNode.Folder(
                        "y1s1",
                        "y1s1",
                        listOf(
                            TreeNode.Document("a.pdf", "$CIRCUIT/a.pdf"),
                            TreeNode.OrphanedInk("gone.pdf", "$CIRCUIT/gone.pdf"),
                            TreeNode.Folder(
                                "w1",
                                "$CIRCUIT/w1",
                                listOf(TreeNode.Document("b.pdf", "$CIRCUIT/w1/b.pdf")),
                            ),
                        ),
                    ),
                ),
            )
        assertEquals(listOf("$CIRCUIT/a.pdf", "$CIRCUIT/w1/b.pdf"), tree.documentPaths())
    }

    private companion object {
        const val CIRCUIT = "y1s1/circuit"
        const val CALC = "y1s1/calc"
    }
}
