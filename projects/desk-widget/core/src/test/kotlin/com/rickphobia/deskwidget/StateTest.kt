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
}
