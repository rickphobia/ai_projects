package com.rickphobia.deskwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StateTest {
    @Test
    fun failurePreservesLastGoodAndOtherFeed() {
        val loaded = Snapshot().result(Answer(total = "2 tasks"), null, 4)
        val failed = loaded.result(null, Failure.NETWORK, 6)
        val state = State().updated(Feed.TASKS, failed)
        val restored = json.decodeFromString<State>(json.encodeToString(state))
        assertEquals(loaded.answer, restored.tasks.answer)
        assertEquals(4L, restored.tasks.loaded)
        assertEquals(Failure.NETWORK, restored.tasks.error)
        assertNull(restored.desk.loaded)
        assertNull(failed.result(Answer(), null, 8).error)
    }

    @Test
    fun aSavedIdeaWithoutTheListKeepsTheOldOne() {
        val state = State(tasks = Snapshot(Answer(total = "2 tasks"), 4))
        val idea = Change.Idea("Buy rice", null, null)
        assertEquals(state.tasks, state.changed(idea, Answer(said = "Saved as C4"), 9).tasks)
        val listed = Answer(said = "Saved as C4", total = "3 tasks")
        assertEquals(listed, state.changed(idea, listed, 9).tasks.answer)
    }
}
