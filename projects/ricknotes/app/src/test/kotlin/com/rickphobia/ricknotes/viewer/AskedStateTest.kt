package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

internal class AskedStateTest : AskedStateSetup() {
    @Test
    fun `a question opens by itself on a blank page, with room to write below it`() =
        open {
            arrive(FIRST)
            state.look()
            assertEquals(1, panel.selected)
            assertEquals(FIRST, askedOn(1))
            assertEquals(100f + ScratchPad.START_HEIGHT_PT, pad.question(1).heightPt)
            assertEquals(emptyList<Long>(), waiting())
        }

    @Test
    fun `it waits while there is unsent ink, also ink added after a Send`() =
        open {
            pad.write(1)
            arrive(FIRST)
            state.look()
            pad.send(1, ScratchSend.SURE) {}
            pad.write(1)
            arrive(SECOND)
            state.look()
            assertEquals(1, panel.selected)
            assertNull(askedOn(1))
            assertEquals(listOf(FIRST, SECOND), waiting())
            state.openNext()
            assertEquals(2, panel.selected)
            assertEquals(FIRST, askedOn(2))
        }

    @Test
    fun `it opens by itself on a sent page, also after a restart`() {
        open {
            pad.write(1)
            pad.send(1, ScratchSend.STUCK) {}
            arrive(FIRST)
            state.look()
            assertEquals(2, panel.selected)
            pad.write(2)
            pad.send(2, ScratchSend.SURE) {}
        }
        open {
            panel.selected = 2
            arrive(SECOND)
            state.look()
            assertEquals(3, panel.selected)
            assertEquals(FIRST to SECOND, askedOn(2) to askedOn(3))
        }
    }

    @Test
    fun `it waits while the pen is near, and opens once it is away`() =
        open {
            penIsBusy = true
            arrive(FIRST)
            state.look()
            assertNull(askedOn(1))
            assertEquals(listOf(FIRST), waiting())
            penIsBusy = false
            state.look()
            assertEquals(FIRST, askedOn(1))
        }

    @Test
    fun `once writing began it waits for a tap, also after that ink is sent`() =
        open {
            penIsBusy = true
            arrive(FIRST)
            state.look()
            pad.write(1)
            penIsBusy = false
            state.look()
            pad.send(1, ScratchSend.SURE) {}
            state.look()
            assertEquals(1, panel.selected)
            assertEquals(listOf(FIRST), waiting())
        }

    @Test
    fun `writing that begins as the question is read keeps the page`() =
        open {
            whileMeasuring = { pad.write(1) }
            arrive(FIRST)
            state.look()
            assertEquals(1, panel.selected)
            assertNull(askedOn(1))
        }

    @Test
    fun `a second question doesn't take away one that is being read, and the badge goes between them`() =
        open {
            arrive(FIRST)
            state.look()
            arrive(SECOND)
            state.look()
            assertEquals(FIRST, askedOn(1))
            state.openNext()
            assertEquals(SECOND, askedOn(1))
            assertEquals("no page is numbered before its first stroke", listOf(1), pad.ids)
            assertEquals(listOf(FIRST), waiting())
            state.openNext()
            assertEquals(FIRST, askedOn(1))
        }

    @Test
    fun `plus gives a blank page and the unanswered question waits again`() =
        open {
            arrive(FIRST)
            state.look()
            panel.startQuestion()
            assertNull(askedOn(panel.selected))
            assertEquals(ScratchPad.START_HEIGHT_PT, pad.question(panel.selected).heightPt)
            assertEquals(listOf(FIRST), waiting())
        }

    @Test
    fun `the answer keeps its question through a restart, Undo and Eraser`() {
        open {
            arrive(FIRST)
            state.look()
            pad.write(1)
            pad.undo(1)
            assertEquals(FIRST, askedOn(1))
            pad.redo(1)
            pad.erase(
                1,
                setOf(
                    pad
                        .question(1)
                        .strokes
                        .single()
                        .id,
                ),
            )
            assertEquals(FIRST, askedOn(1))
            pad.saveNow()
        }
        open {
            state.look()
            assertEquals(FIRST, askedOn(1))
            assertEquals(emptyList<Long>(), waiting())
            panel.startQuestion()
            assertNull("not the erased answer's page", askedOn(panel.selected))
        }
    }

    @Test
    fun `a question left unanswered opens again after a restart, on one page`() {
        arrive(FIRST)
        repeat(2) {
            open {
                state.look()
                assertEquals(listOf(1) to FIRST, pad.ids to askedOn(1))
            }
        }
    }

    @Test
    fun `turning the screen keeps the question that was open, not the oldest one`() {
        open {
            arrive(FIRST)
            arrive(SECOND)
            state.look()
            state.openNext()
            assertEquals(SECOND, askedOn(1))
            state.look()
        }
        open(turned = true) {
            state.look()
            assertEquals(SECOND, askedOn(1))
            assertEquals(listOf(FIRST), waiting())
        }
    }

    @Test
    fun `turning the screen on a sent page doesn't jump to a question that waits`() {
        open {
            arrive(FIRST)
            arrive(SECOND)
            state.look()
            pad.write(1)
            pad.send(1, ScratchSend.SURE) {}
            state.look()
            pad.saveNow()
        }
        open(turned = true) {
            panel.selected = 1
            state.look()
            assertEquals(1, panel.selected)
            assertEquals(listOf(SECOND), waiting())
        }
    }

    @Test
    fun `its space follows a late picture until there is ink`() =
        open {
            arrive(FIRST)
            state.look()
            state.fits(FIRST, 250f)
            assertEquals(250f, panel.link?.headPt)
            pad.write(1)
            state.fits(FIRST, 400f)
            assertEquals(250f, panel.link?.headPt)
        }

    @Test
    fun `an unanswered question passed with Next leaves its badge for good and gives way`() {
        open {
            arrive(FIRST)
            state.look()
            panel.pass()
            state.skip()
            state.fits(FIRST, 250f)
            arrive(SECOND)
            state.look()
            assertEquals(SECOND, askedOn(1))
            assertEquals(emptyList<Long>(), waiting())
        }
        open {
            state.look()
            assertEquals("also after a restart", SECOND, askedOn(1))
            assertEquals(emptyList<Long>(), waiting())
        }
    }

    @Test
    fun `an answer passed with Skip it gives way, stays saved, and can be gone back to`() =
        open {
            arrive(FIRST)
            state.look()
            pad.write(1)
            panel.pass()
            state.skip()
            arrive(SECOND)
            state.look()
            assertEquals(2 to SECOND, panel.selected to askedOn(2))
            pad.saveNow()
            panel.selected = 1
            assertEquals(FIRST to 1, askedOn(1) to pad.question(1).strokes.size)
        }

    @Test
    fun `any change after Skip it puts the next question behind the badge`() {
        val changes =
            listOf<ScratchPad.(Int) -> Unit>(
                { write(it) },
                { undo(it) },
                { erase(it, setOf(question(it).strokes.first().id)) },
                {
                    undo(it)
                    redo(it)
                },
            )
        for (change in changes) {
            open {
                panel.startQuestion()
                val id = panel.selected
                repeat(2) { pad.write(id) }
                panel.pass()
                pad.change(id)
                arrive(SECOND)
                state.look()
                assertEquals(id, panel.selected)
                assertEquals(listOf(SECOND), waiting())
            }
        }
    }

    @Test
    fun `a page whose Send failed doesn't give way`() =
        open {
            pad.write(1)
            val sent = File(temp.root, "Week 1.pdf.scratch/sent")
            sent.parentFile?.mkdirs()
            sent.writeText("in the way")
            pad.send(1, ScratchSend.SURE) {}
            arrive(FIRST)
            state.look()
            assertEquals(1, panel.selected)
            assertEquals(listOf(FIRST), waiting())
        }
}
