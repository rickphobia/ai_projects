package com.rickphobia.ricknotes.core.scratch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AskedQueueTest {
    private val now = 1_766_400_000_000
    private val queue = AskedQueue { now }

    @Test
    fun `each question arrives once, the oldest first`() {
        assertEquals(now - 20, queue.arrived(listOf(now - 10, now - 20)))
        assertNull(queue.arrived(listOf(now - 10, now - 20)))
        assertEquals(now - 5, queue.arrived(listOf(now - 10, now - 5)))
    }

    @Test
    fun `one passed over days ago doesn't open by itself`() {
        val old = now - 3 * 24 * 60 * 60 * 1000L
        assertNull(queue.arrived(listOf(old)))
        assertEquals("the badge still leads there", old, queue.next(listOf(old), null))
        assertEquals("after today's", now - 5, queue.next(listOf(old, now - 5), null))
    }

    @Test
    fun `tapping again and again goes round every waiting question`() {
        val all = listOf(now - 30, now - 20, now - 10)
        val shown = generateSequence(queue.next(all, null)) { current -> queue.next(all - current, current) }
        assertEquals(all + all, shown.take(6).toList())
        assertNull(queue.next(emptyList(), now))
    }

    @Test
    fun `the badge also reaches one over a day old behind two of today`() {
        val old = now - 3 * 24 * 60 * 60 * 1000L
        val all = listOf(old, now - 20, now - 10)
        val shown = generateSequence(queue.next(all, null)) { current -> queue.next(all - current, current) }
        assertEquals(listOf(now - 20, now - 10, old, now - 20), shown.take(4).toList())
    }
}
