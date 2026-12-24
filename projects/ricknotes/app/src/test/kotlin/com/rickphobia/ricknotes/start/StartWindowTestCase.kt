package com.rickphobia.ricknotes.start

import com.rickphobia.ricknotes.core.scratch.ReceiverAnswer
import com.rickphobia.ricknotes.core.scratch.StartsChoices
import com.rickphobia.ricknotes.core.scratch.StartsReceiver
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import java.io.IOException

/** A Start window on a made-up receiver, whose slow work runs at [runAll]. */
internal abstract class StartWindowTestCase {
    protected object Settings : SettingsSource, SettingsStore {
        val stored = mutableMapOf<String, String>()

        override fun read(key: String): String? = stored[key]

        override fun write(
            key: String,
            value: String,
        ) {
            stored[key] = value
        }
    }

    protected var status = 200
    protected var ids = listOf("1", "2")
    protected val courseOf = mutableMapOf<String, String>()
    protected var isAway = false
    protected var last: SentStart? = null
    protected var now = 1_000_000L
    protected val posts = mutableListOf<String>()
    protected val told = mutableListOf<Int>()
    protected val waiting = mutableListOf<Runnable>()
    protected val receiver =
        object : StartsReceiver {
            override fun get(address: ReceiverAddress): ReceiverAnswer {
                if (isAway) throw IOException()
                val queue =
                    ids.joinToString(
                        ",",
                    ) { """{"id":"$it","title":"T$it","course":"${courseOf[it] ?: "a/x"}"}""" }
                return ReceiverAnswer(status, """{"v":1,"queue":[$queue]}""".encodeToByteArray())
            }

            override fun post(
                address: ReceiverAddress,
                body: ByteArray,
            ): Int {
                posts.add(body.decodeToString())
                if (isAway) throw IOException()
                return status
            }
        }

    init {
        Settings.stored.clear()
    }

    protected val window =
        StartWindow(
            StartWindowParts(
                address = { ReceiverAddress.parse("https://example.test") },
                choices = StartsChoices(Settings, receiver, { now }) {},
                last = { last },
                threads = WindowThreads(waiting::add, Runnable::run),
                tell = told::add,
                nowMs = { now },
            ),
        )

    protected fun runAll() {
        while (waiting.isNotEmpty()) waiting.removeAt(0).run()
    }

    protected fun open() {
        window.open()
        runAll()
        now += SteadyList.SETTLED_AFTER_MS
    }

    protected fun shown() = window.list.queue.map { it.id }
}
