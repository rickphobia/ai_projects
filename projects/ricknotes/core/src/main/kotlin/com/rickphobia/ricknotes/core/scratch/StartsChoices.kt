package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException

/** Where the list of what to start comes from. Both throw [IOException] when there is no answer in time. */
interface StartsReceiver {
    fun get(address: ReceiverAddress): ReceiverAnswer

    /** One change to the queue. Returns the HTTP status. */
    fun post(
        address: ReceiverAddress,
        body: ByteArray,
    ): Int
}

/** The [list] as it was at [atMs]. [isOlder] when the receiver is one that has no such list. */
@Serializable
data class KeptStarts(
    val list: StartsList = StartsList(),
    val atMs: Long = 0,
    val isOlder: Boolean = false,
)

/** What came of asking for the list. */
enum class StartsAnswer {
    NEW,
    OLDER_RECEIVER,

    /** The receiver doesn't take this tablet's sign-in. */
    NOT_ALLOWED,
    NO_ANSWER,
}

/** What came of a change to the queue. Only [DONE] means it is on the receiver's disk. */
enum class QueueAnswer { DONE, FULL, REFUSED, NO_ANSWER }

/**
 * Something for the queue of the Course folder [course]: the PDF or folder [about] in it, or the student's
 * own [words]. [courseId] is the course the student said that folder is, if he was asked.
 */
data class QueueWish(
    val title: String,
    val course: String,
    val about: String? = null,
    val words: String? = null,
    val courseId: String? = null,
)

/**
 * The list of what to start, kept in [settings] so that the window has it at once, and the student's
 * queue, which only the receiver has. [log] gets what happened, never a title, a path or the address.
 *
 * The UI thread reads [kept], so nothing may wait for the receiver while it holds this object's lock.
 */
class StartsChoices<S>(
    private val settings: S,
    private val receiver: StartsReceiver,
    private val nowMs: () -> Long,
    private val log: (String) -> Unit,
) where S : SettingsSource, S : SettingsStore {
    // One add at a time, so that two can't mix up what is unanswered. Never held by the UI thread.
    private val adding = Any()

    // The one that got no answer, so that adding it again can't make two of it. Guarded by this object.
    private var unanswered: Pair<QueueWish, Long>? = null

    /** The text box's half-typed words, still there after the app was closed. */
    var typed: String
        get() = settings.read(TYPED_KEY).orEmpty()
        set(value) = settings.write(TYPED_KEY, value)

    /** The list as it last came, or null before the first. */
    @Synchronized
    fun kept(): KeptStarts? =
        try {
            settings.read(LIST_KEY)?.ifEmpty { null }?.let { json.decodeFromString<KeptStarts>(it) }
        } catch (e: SerializationException) {
            log("unreadable list of Starts: ${e.javaClass.simpleName}")
            null
        }

    /** Asks for the list and keeps it. Slow, as all below: never on the UI thread. */
    fun ask(address: ReceiverAddress): StartsAnswer {
        val answer =
            try {
                receiver.get(address)
            } catch (e: IOException) {
                log("list of Starts: ${e.javaClass.simpleName}")
                return StartsAnswer.NO_ANSWER
            }
        log("list of Starts: HTTP ${answer.status}")
        val list = if (answer.status in SUCCESS) StartsList.decode(answer.body) else null
        if (list != null) {
            keep(KeptStarts(list, nowMs()))
            arrived(list.queue)
        }
        return when {
            list != null -> StartsAnswer.NEW
            answer.status in OLDER -> StartsAnswer.OLDER_RECEIVER.also { keep(KeptStarts(isOlder = true)) }
            answer.status in NOT_ALLOWED -> StartsAnswer.NOT_ALLOWED
            else -> StartsAnswer.NO_ANSWER
        }
    }

    /** Adds [wish] to the end of the queue. */
    fun add(
        address: ReceiverAddress,
        wish: QueueWish,
    ): QueueAnswer =
        synchronized(adding) {
            if (kept()?.list?.isQueueFull == true) return QueueAnswer.FULL
            val id = synchronized(this) { unanswered?.takeIf { it.first == wish }?.second } ?: nowMs()
            val message = QueueMessage(1, "add", id, wish.title, wish.course, wish.about, wish.words, wish.courseId)
            val answer = change(address, message)
            synchronized(this) { unanswered = if (answer == QueueAnswer.NO_ANSWER) wish to id else null }
            // A list that came in the meantime may have it.
            arrived(kept()?.list?.queue.orEmpty())
            if (answer == QueueAnswer.DONE) added(wish, id)
            answer
        }

    private fun added(
        wish: QueueWish,
        id: Long,
    ) {
        wish.courseId?.let { learned(wish.course, it) }
        changeList { list ->
            val name = list.nameOf(wish.course) ?: wish.course.substringAfterLast('/')
            val entry = StartEntry("$id", wish.title, name, course = wish.course)
            list.copy(queue = list.queue.filterNot { it.id == entry.id } + entry)
        }
    }

    /** Takes the entry [id] off the queue. */
    fun remove(
        address: ReceiverAddress,
        id: String,
    ): QueueAnswer {
        val answer = change(address, QueueRemoval(1, "remove", id))
        if (answer == QueueAnswer.DONE) changeList { list -> list.copy(queue = list.queue.filterNot { it.id == id }) }
        return answer
    }

    /** The receiver took [courseId] for the Course folder [course], so nobody is asked again. */
    fun learned(
        course: String,
        courseId: String,
    ) = changeList { list ->
        list.copy(courses = list.courses.map { if (it.id == courseId) it.copy(course = course) else it })
    }

    private inline fun <reified T> change(
        address: ReceiverAddress,
        message: T,
    ): QueueAnswer =
        try {
            val status = receiver.post(address, json.encodeToString(message).encodeToByteArray())
            log("queue of Starts: HTTP $status")
            if (status in SUCCESS) QueueAnswer.DONE else QueueAnswer.REFUSED
        } catch (e: IOException) {
            log("queue of Starts: ${e.javaClass.simpleName}")
            QueueAnswer.NO_ANSWER
        }

    /** The receiver has these [entries], or had. So it can be taken off, and adding the same again is another. */
    @Synchronized
    private fun arrived(entries: List<StartEntry>) {
        unanswered = unanswered?.takeIf { (_, id) -> entries.none { it.id == "$id" } }
    }

    @Synchronized
    private fun changeList(change: (StartsList) -> StartsList) {
        kept()?.let { keep(it.copy(list = change(it.list))) }
    }

    @Synchronized
    private fun keep(starts: KeptStarts) = settings.write(LIST_KEY, json.encodeToString(starts))

    private companion object {
        const val LIST_KEY = "starts_list"
        const val TYPED_KEY = "start_words"
        val SUCCESS = 200..299

        // What a server says to a page it doesn't have. Anything else is trouble, not an older version.
        val OLDER = setOf(404, 405)
        val NOT_ALLOWED = setOf(401, 403)
        val json =
            Json {
                explicitNulls = false
                ignoreUnknownKeys = true
            }
    }
}

/** The receiver's contract, version 1: `docs/how-it-works.md`, "Start". */
@Serializable
private data class QueueMessage(
    val v: Int,
    val `do`: String,
    val id: Long,
    val title: String,
    val course: String,
    val about: String?,
    val words: String?,
    val courseId: String?,
)

@Serializable
private data class QueueRemoval(
    val v: Int,
    val `do`: String,
    val id: String,
)
