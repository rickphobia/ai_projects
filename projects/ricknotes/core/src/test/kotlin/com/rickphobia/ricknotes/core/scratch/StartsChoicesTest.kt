package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class StartsChoicesTest {
    private class Settings :
        SettingsSource,
        SettingsStore {
        val stored = mutableMapOf<String, String>()

        override fun read(key: String): String? = stored[key]

        override fun write(
            key: String,
            value: String,
        ) {
            stored[key] = value
        }
    }

    private val settings = Settings()
    private val address = checkNotNull(ReceiverAddress.parse("https://example.test"))
    private var got: () -> ReceiverAnswer = { ReceiverAnswer(200, LIST.encodeToByteArray()) }
    private var posted: () -> Int = { 200 }
    private val bodies = mutableListOf<String>()
    private val log = mutableListOf<String>()
    private var now = 1_000L
    private val choices = made()

    /** Another one is what the app has after a restart. */
    private fun made() =
        StartsChoices(
            settings,
            object : StartsReceiver {
                override fun get(address: ReceiverAddress) = got()

                override fun post(
                    address: ReceiverAddress,
                    body: ByteArray,
                ): Int {
                    bodies.add(body.decodeToString())
                    return posted()
                }
            },
            { now },
            log::add,
        )

    private fun lost(): Nothing = throw SocketTimeoutException("example.test")

    private fun queue() =
        made()
            .kept()
            ?.list
            ?.queue
            ?.map { it.title }

    @Test
    fun `the list is kept with its time, and stays when nothing answers`() {
        assertNull(choices.kept())
        assertEquals(StartsAnswer.NEW, choices.ask(address))
        now = 9_000
        for (answer in listOf<() -> ReceiverAnswer>(
            { lost() },
            { throw IOException("example.test") },
            { ReceiverAnswer(500, ByteArray(0)) },
            { ReceiverAnswer(400, ByteArray(0)) },
            { ReceiverAnswer(200, "<html>".encodeToByteArray()) },
        )) {
            got = answer
            assertEquals(StartsAnswer.NO_ANSWER, choices.ask(address))
        }
        got = { ReceiverAnswer(403, ByteArray(0)) }
        assertEquals(StartsAnswer.NOT_ALLOWED, choices.ask(address))
        assertEquals(1_000L, made().kept()?.atMs)
        assertEquals(listOf("Phasors"), queue())
        assertFalse(log.any { "example" in it || "Phasors" in it })
    }

    @Test
    fun `an older receiver is remembered until a newer one answers`() {
        got = { ReceiverAnswer(404, ByteArray(0)) }
        assertEquals(StartsAnswer.OLDER_RECEIVER, choices.ask(address))
        assertEquals(true, made().kept()?.isOlder)
        got = { ReceiverAnswer(200, LIST.encodeToByteArray()) }
        choices.ask(address)
        assertEquals(false, made().kept()?.isOlder)
    }

    @Test
    fun `an add carries what the contract names and shows at once`() {
        choices.ask(address)
        now = 5_000
        assertEquals(QueueAnswer.DONE, choices.add(address, QueueWish("lec 1", "a/x", about = "a/x/lec 1.pdf")))
        now = 6_000
        choices.add(address, QueueWish("Nodes", "a/y", words = "Nodes", courseId = "E2"))
        assertEquals(
            listOf(
                """{"v":1,"do":"add","id":5000,"title":"lec 1","course":"a/x","about":"a/x/lec 1.pdf"}""",
                """{"v":1,"do":"add","id":6000,"title":"Nodes","course":"a/y","words":"Nodes","courseId":"E2"}""",
            ),
            bodies,
        )
        val list = checkNotNull(made().kept()).list
        assertEquals(listOf("Phasors", "lec 1", "Nodes"), queue())
        assertEquals(listOf("One", "One", "Two"), list.queue.map { it.courseName })
        assertFalse("he is asked once", list.asksCourse("a/y"))
    }

    @Test
    fun `an add that wasn't stored isn't shown, and the same one again has the same id`() {
        choices.ask(address)
        val wish = QueueWish("Nodes", "a/x", words = "Nodes")
        posted = ::lost
        assertEquals(QueueAnswer.NO_ANSWER, choices.add(address, wish))
        now += 7
        posted = { 400 }
        assertEquals(QueueAnswer.REFUSED, choices.add(address, wish))
        assertEquals(listOf("Phasors"), queue())
        posted = { 200 }
        choices.add(address, wish)
        assertEquals(listOf(1000, 1000, 1007), bodies.map { it.substringAfter("\"id\":").substringBefore(',').toInt() })
    }

    @Test
    fun `the kept list is there at once while an add waits for its answer`() {
        choices.ask(address)
        val isWaiting = CountDownLatch(1)
        val answer = CountDownLatch(1)
        posted = {
            isWaiting.countDown()
            answer.await(20, TimeUnit.SECONDS)
            200
        }
        val threads = Executors.newFixedThreadPool(2)
        try {
            val added = threads.submit<QueueAnswer> { choices.add(address, QueueWish("Nodes", "a/x", words = "Nodes")) }
            isWaiting.await(5, TimeUnit.SECONDS)
            val kept = threads.submit<KeptStarts?> { choices.kept() }.get(5, TimeUnit.SECONDS)
            assertEquals(1, kept?.list?.queue?.size)
            answer.countDown()
            assertEquals(QueueAnswer.DONE, added.get(5, TimeUnit.SECONDS))
        } finally {
            answer.countDown()
            threads.shutdown()
        }
        assertEquals(listOf("Phasors", "Nodes"), queue())
    }

    @Test
    fun `one that got there after all has a new id when it is added again`() {
        val wish = QueueWish("Phasors", "a/x", words = "Phasors")
        now = 7
        posted = ::lost
        choices.add(address, wish)
        // The list has it, as 7.
        choices.ask(address)
        now = 8
        posted = { 200 }
        choices.remove(address, "7")
        choices.add(address, wish)
        val ids = bodies.map { it.substringAfter("\"id\":").substringBefore(',').trim('"', '}') }
        assertEquals(listOf("7", "7", "8"), ids)
    }

    @Test
    fun `a full queue takes no more`() {
        val many = (1..50).joinToString(",") { """{"id":"$it","title":"T$it"}""" }
        got = { ReceiverAnswer(200, """{"v":1,"queue":[$many]}""".encodeToByteArray()) }
        choices.ask(address)
        assertEquals(QueueAnswer.FULL, choices.add(address, QueueWish("Nodes", "a/x", words = "Nodes")))
        assertEquals(0, bodies.size)
    }

    @Test
    fun `an entry goes only when the receiver took it off`() {
        choices.ask(address)
        posted = ::lost
        assertEquals(QueueAnswer.NO_ANSWER, choices.remove(address, "7"))
        assertEquals(listOf("Phasors"), queue())
        posted = { 200 }
        assertEquals(QueueAnswer.DONE, choices.remove(address, "7"))
        assertEquals("""{"v":1,"do":"remove","id":"7"}""", bodies.last())
        assertEquals(emptyList<String>(), queue())
    }

    @Test
    fun `typed words outlive the app, and a broken list is none`() {
        choices.typed = "nodal ana"
        assertEquals("nodal ana", made().typed)
        choices.ask(address)
        settings.stored.replaceAll { _, _ -> "{broken" }
        assertNull(made().kept())
    }

    private companion object {
        const val LIST =
            """{"v":1,"queue":[{"id":"7","title":"Phasors","courseName":"One","course":"a/x"}],
            "courses":[{"id":"E1","name":"One","course":"a/x"},{"id":"E2","name":"Two"}]}"""
    }
}
