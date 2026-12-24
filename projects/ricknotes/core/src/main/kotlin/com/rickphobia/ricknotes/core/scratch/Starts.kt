package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

/** The kind of a Start in a request, and in what the receiver tells of it. */
const val START = "start"

/**
 * What a revise session is started for: the Course folder [course], filed under [document] in it, and
 * one of: the folder or PDF [about] in it to be taught, the list entry [pick], or the student's own
 * [words]. With none it carries on. [courseId] is the course he said an unknown folder is.
 */
@Serializable
data class Start(
    val document: String,
    val course: String,
    val about: String? = null,
    val pick: String? = null,
    val words: String? = null,
    val courseId: String? = null,
)

/** What came of a Start. */
enum class StartAnswer {
    /** The receiver has it. The session opens after this, or a Lesson says why not. */
    STORED,
    REFUSED,

    /** It never got there, so nothing was started. */
    NOT_REACHED,

    /** It may have got there or not. */
    NO_ANSWER,
}

/**
 * Hands a Start to the receiver, once. It leaves no marker: a session that opened by a later sync would
 * come when nobody waits for it. One that got no answer is kept in [settings], so that the same Start
 * soon after has the same timestamp and can't open a second session, also when the app was killed.
 * [log] gets what happened, never a path or the address.
 */
class Starts<S>(
    private val settings: S,
    private val post: SendPost,
    private val nowMs: () -> Long,
    private val log: (String) -> Unit,
) where S : SettingsSource, S : SettingsStore {
    /**
     * Slow: never call it on the UI or save thread, nor twice at once. [stored] gets the timestamp the
     * receiver knows the Start by, once it has it.
     */
    fun send(
        address: ReceiverAddress,
        start: Start,
        stored: (timestamp: Long) -> Unit = {},
    ): StartAnswer {
        val now = nowMs()
        val before = unanswered()?.takeIf { it.start == start && now - it.timestamp in 0 until SAME_FOR_MS }
        val timestamp = before?.timestamp ?: now
        // Before the POST: the app can be killed while it waits.
        keep(Unanswered(start, timestamp, mayHaveArrived = true))
        return try {
            val message = start.message(timestamp)
            val status = post.post(address, json.encodeToString(message).encodeToByteArray())
            log("Start: HTTP $status")
            keep(null)
            if (status !in SUCCESS) return StartAnswer.REFUSED
            stored(timestamp)
            StartAnswer.STORED
        } catch (e: IOException) {
            log("Start: ${e.javaClass.simpleName}")
            // An earlier try with this timestamp may have got there, whatever became of this one.
            val mayHaveArrived = before?.mayHaveArrived == true || !e.isBeforeSending()
            keep(Unanswered(start, timestamp, mayHaveArrived))
            if (mayHaveArrived) StartAnswer.NO_ANSWER else StartAnswer.NOT_REACHED
        }
    }

    private fun IOException.isBeforeSending() =
        this is UnknownHostException || this is ConnectException || this is NoRouteToHostException ||
            this is SSLHandshakeException

    private fun unanswered(): Unanswered? =
        try {
            settings.read(KEY)?.ifEmpty { null }?.let { json.decodeFromString<Unanswered>(it) }
        } catch (e: SerializationException) {
            log("unreadable last Start: ${e.javaClass.simpleName}")
            null
        }

    private fun keep(start: Unanswered?) = settings.write(KEY, start?.let { json.encodeToString(it) }.orEmpty())

    companion object {
        /** The receiver acts on a Start for this long. */
        const val SAME_FOR_MS = 10 * 60_000L
        private const val KEY = "unanswered_start"
        private val SUCCESS = 200..299
        private val json = Json { explicitNulls = false }
    }
}

@Serializable
private data class Unanswered(
    val start: Start,
    val timestamp: Long,
    val mayHaveArrived: Boolean,
)

/** The receiver's contract, version 1: `docs/how-it-works.md`, "Start". */
@Serializable
private data class StartMessage(
    val v: Int,
    val document: String,
    val kind: String,
    val timestamp: Long,
    val course: String,
    val about: String?,
    val pick: String?,
    val words: String?,
    val courseId: String?,
)

private fun Start.message(timestamp: Long) =
    StartMessage(1, document, START, timestamp, course, about, pick, words, courseId)
