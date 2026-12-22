package com.rickphobia.ricknotes.home

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import org.junit.Assert.assertNotNull
import org.junit.Test
import kotlin.coroutines.EmptyCoroutineContext

class NotebookButtonTest {
    @Test
    fun `reading the + Notebook action outside the Document screen gives one that does nothing`() {
        var action: (() -> Unit)? = null
        val composition = Composition(NoNodes, Recomposer(EmptyCoroutineContext))

        composition.setContent { action = LocalNewNotebook.current }
        composition.dispose()

        assertNotNull(action)
        action?.invoke()
    }

    /** Only the composition local is read, so nothing is ever drawn. */
    private object NoNodes : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(
            index: Int,
            instance: Unit,
        ) = Unit

        override fun insertBottomUp(
            index: Int,
            instance: Unit,
        ) = Unit

        override fun remove(
            index: Int,
            count: Int,
        ) = Unit

        override fun move(
            from: Int,
            to: Int,
            count: Int,
        ) = Unit

        override fun onClear() = Unit
    }
}
