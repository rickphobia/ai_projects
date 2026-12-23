package com.rickphobia.ricknotes.ink

import org.junit.Assert.assertEquals
import org.junit.Test

class OpeningGateTest {
    private var opening = false
    private var goodMoment = true
    private var nowMs = 0L
    private val waiting = ArrayDeque<() -> Unit>()
    private val heard = mutableListOf<String>()
    private val gate =
        OpeningGate({ opening }, { goodMoment }, { nowMs }) { delayMs, task ->
            waiting += {
                nowMs += delayMs
                task()
            }
        }

    @Test
    fun `an open page closes at once`() {
        gate.close { heard += "close" }

        assertEquals(listOf("close"), heard)
        assertEquals(0, waiting.size)
    }

    @Test
    fun `a page still opening closes once it is open`() {
        opening = true
        gate.close { heard += "close" }
        lookAgain()
        assertEquals(emptyList<String>(), heard)

        opening = false
        lookAgain()

        assertEquals(listOf("close"), heard)
        assertEquals("nothing is left waiting", 0, waiting.size)
    }

    @Test
    fun `leaving and coming straight back closes the old page before the new size`() {
        opening = true
        gate.close { heard += "close" }
        gate.resize { heard += "size 1" }
        gate.resize { heard += "size 2" }

        opening = false
        lookAgain()

        assertEquals(listOf("close", "size 2"), heard)
        assertEquals(0, waiting.size)
    }

    @Test
    fun `a close wins over a size waiting before it`() {
        opening = true
        gate.resize { heard += "size" }
        gate.close { heard += "close" }

        opening = false
        lookAgain()

        assertEquals(listOf("close"), heard)
    }

    @Test
    fun `a close that had to wait also waits for a good moment`() {
        opening = true
        goodMoment = false
        gate.close { heard += "close" }
        opening = false
        lookAgain()
        assertEquals(emptyList<String>(), heard)

        goodMoment = true
        lookAgain()

        assertEquals(listOf("close"), heard)
        assertEquals(0, waiting.size)
    }

    @Test
    fun `a page that is back gets its close at once`() {
        opening = true
        goodMoment = false
        gate.close { heard += "close" }
        opening = false
        lookAgain()
        gate.resize { heard += "size" }
        lookAgain()

        assertEquals(listOf("close", "size"), heard)
    }

    @Test
    fun `an open page closes at once at any moment`() {
        goodMoment = false
        gate.close { heard += "close" }

        assertEquals(listOf("close"), heard)
    }

    @Test
    fun `a good moment that never comes is waited for no longer than an opening`() {
        opening = true
        goodMoment = false
        gate.close { heard += "close" }
        opening = false

        while (waiting.isNotEmpty()) lookAgain()

        assertEquals(listOf("close"), heard)
        assertEquals(LONGEST_OPENING_MS.toDouble(), nowMs.toDouble(), 16.0)
    }

    @Test
    fun `a page that never opens is closed after the longest wait`() {
        opening = true
        gate.close { heard += "close" }

        while (waiting.isNotEmpty()) lookAgain()

        assertEquals(listOf("close"), heard)
        assertEquals(LONGEST_OPENING_MS.toDouble(), nowMs.toDouble(), 16.0)
    }

    @Test
    fun `each opening gets the whole wait`() {
        opening = true
        gate.resize { heard += "size 1" }
        while (waiting.isNotEmpty()) lookAgain()
        gate.resize { heard += "size 2" }
        lookAgain()

        assertEquals("the second still waits", listOf("size 1"), heard)
    }

    private fun lookAgain() = waiting.removeFirst()()
}
