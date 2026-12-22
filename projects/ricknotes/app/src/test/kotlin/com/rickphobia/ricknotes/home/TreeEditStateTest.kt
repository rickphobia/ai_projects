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
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class TreeEditStateTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val study by lazy { temp.newFolder("Study") }
    private val scratch by lazy { temp.newFolder("scratch").toPath() }
    private val settings = MapSettings()
    private val opened = mutableListOf<String>()

    /** The state as a screen makes it: again after every rotation or restart, from the same settings. */
    private fun CoroutineScope.newState(): TreeEditState {
        val root = study.toPath()
        val maker = Notebooks(root, scratch) { _, to -> Files.write(to, byteArrayOf(7)) }
        val notebooks = NotebookMaking(maker, { CourseFolders() }, { opened += it.path })
        val hooks = TreeEditHooks({ false }, { _, _, _ -> }, UnnamedNotebook(settings))
        return TreeEditState(TreeEdits(root, stillSaving = { false }), StudyFolder(root), hooks, this, notebooks)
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

    @Test
    fun `in a split the toolbar's + Notebook uses the course of the Focused Pane's Document`() {
        val layout = LayoutSetting(settings)
        val start = TabPosition(0, 1f)
        layout.change { open("Y1/Sem1/EE2001/week1.pdf", start).split() }
        layout.change { open("Y1/Sem1/MA1001/sets.pdf", start) }

        val second = afterRestart { it.newNotebookBeside(layout.layout) }
        layout.change { focus(0) }
        val first = afterRestart { it.newNotebookBeside(layout.layout) }

        assertEquals(TreeEditDialog.NewNotebook("Y1/Sem1/MA1001"), second.dialog)
        assertEquals(TreeEditDialog.NewNotebook("Y1/Sem1/EE2001"), first.dialog)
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
}
