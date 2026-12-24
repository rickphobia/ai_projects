package com.rickphobia.ricknotes.home

import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.layout.TabPosition
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import com.rickphobia.ricknotes.core.studyfolder.CourseFolders
import com.rickphobia.ricknotes.core.studyfolder.Notebooks
import com.rickphobia.ricknotes.core.studyfolder.StudyFolder
import com.rickphobia.ricknotes.core.studyfolder.TreeEdits
import com.rickphobia.ricknotes.core.studyfolder.TreeNode
import com.rickphobia.ricknotes.core.studyfolder.UnnamedNotebook
import com.rickphobia.ricknotes.settings.LayoutSetting
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class TreeEditStateTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val study by lazy { temp.newFolder("Study") }
    private val scratch by lazy { temp.newFolder("scratch").toPath() }
    private val settings = MapSettings()
    private val opened = mutableListOf<String>()
    private val followed = mutableListOf<Pair<String, String>>()

    /** The state as a screen makes it: again after every rotation or restart, from the same settings. */
    private fun CoroutineScope.newState(stillSaving: () -> Boolean = { false }): TreeEditState {
        val root = study.toPath()
        val maker = Notebooks(root, scratch) { _, to -> Files.write(to, byteArrayOf(7)) }
        val notebooks = NotebookMaking(maker, { CourseFolders() }, { opened += it.path })
        val hooks = TreeEditHooks({ false }, { from, to, _ -> followed += from to to }, UnnamedNotebook(settings))
        val edits = TreeEdits(root, stillSaving = { stillSaving() })
        return TreeEditState(edits, StudyFolder(root), hooks, this, notebooks)
    }

    private fun afterRestart(use: (TreeEditState) -> Unit = {}): TreeEditState = runBlocking { newState().also(use) }

    private fun madeNotebook(): TreeNode.Document {
        val state = afterRestart { it.notebookActions.create("", PageBackground.LINED) }
        return (state.dialog as TreeEditDialog.NameNotebook).notebook
    }

    @Test
    fun `the name dialog comes back when the app restarts before it was answered`() {
        val notebook = madeNotebook()

        assertEquals(TreeEditDialog.NameNotebook(notebook), afterRestart().dialog)
    }

    @Test
    fun `a Notebook named after the dialog came back opens under that name and is not asked about again`() {
        val notebook = madeNotebook()

        afterRestart { it.notebookActions.name(notebook, "Vectors.pdf") }

        assertEquals(listOf("Vectors.pdf"), opened)
        assertTrue(File(study, "Vectors.pdf").isFile)
        assertNull(afterRestart().dialog)
    }

    @Test
    fun `a Notebook that kept its name opens and is not asked about again`() {
        val notebook = madeNotebook()

        afterRestart { it.notebookActions.name(notebook, notebook.name) }

        assertEquals(listOf(notebook.path), opened)
        assertNull(afterRestart().dialog)
    }

    @Test
    fun `no name dialog comes back for a Notebook whose PDF is gone`() {
        val notebook = madeNotebook()
        assertTrue(File(study, notebook.path).delete())

        assertNull(afterRestart().dialog)
    }

    /** Starts [edit] on a screen that he leaves while the files are being renamed. */
    private fun leavingDuring(edit: (TreeEditState) -> Unit) =
        runBlocking {
            val renaming = CountDownLatch(1)
            val left = CountDownLatch(1)
            val screen = CoroutineScope(coroutineContext + Job(coroutineContext.job))
            // The rename asks this off the main thread, so it stands still there until the screen is gone.
            val state =
                screen.newState {
                    renaming.countDown()
                    check(left.await(WAIT_S, TimeUnit.SECONDS)) { "the screen was never left" }
                    false
                }
            edit(state)
            withContext(Dispatchers.IO) { check(renaming.await(WAIT_S, TimeUnit.SECONDS)) { "no rename began" } }
            screen.cancel()
            left.countDown()
        }

    @Test
    fun `a rename still running when the screen is left is followed by the rest of the app`() {
        File(study, "week1.pdf").writeBytes(byteArrayOf(7))
        val week1 = TreeNode.Document("week1.pdf", "week1.pdf")

        leavingDuring { it.run(TreeEdit.Rename(week1, "week2.pdf")) }

        assertTrue(File(study, "week2.pdf").isFile)
        assertEquals(listOf("week1.pdf" to "week2.pdf"), followed)
    }

    @Test
    fun `a Notebook being named when the screen is left is followed, not asked about again and not opened`() {
        val notebook = madeNotebook()

        leavingDuring { it.notebookActions.name(notebook, "Vectors.pdf") }

        assertTrue(File(study, "Vectors.pdf").isFile)
        assertEquals(listOf(notebook.path to "Vectors.pdf"), followed)
        assertNull(settings.read("unnamed_notebook")?.ifEmpty { null })
        assertEquals(emptyList<String>(), opened)
    }

    @Test
    fun `in a split the toolbar's + Notebook uses the course of the Focused Pane's Document`() {
        val layout = LayoutSetting(settings)
        val start = TabPosition(0, 1f)
        layout.change { open("y1s1/EE2001/week1.pdf", start).split() }
        layout.change { open("y1s1/MA1001/sets.pdf", start) }

        val second = afterRestart { it.newNotebookBeside(layout.layout) }
        layout.change { focus(0) }
        val first = afterRestart { it.newNotebookBeside(layout.layout) }

        assertEquals(TreeEditDialog.NewNotebook("y1s1/MA1001"), second.dialog)
        assertEquals(TreeEditDialog.NewNotebook("y1s1/EE2001"), first.dialog)
    }

    private class MapSettings :
        SettingsSource,
        SettingsStore {
        private val stored = mutableMapOf<String, String>()

        override fun read(key: String): String? = stored[key]

        override fun write(
            key: String,
            value: String,
        ) {
            stored[key] = value
        }
    }

    private companion object {
        const val WAIT_S = 10L
    }
}
