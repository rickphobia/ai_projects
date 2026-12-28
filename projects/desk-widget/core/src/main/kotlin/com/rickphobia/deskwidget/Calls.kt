package com.rickphobia.deskwidget

import kotlinx.serialization.Serializable
import java.util.Base64

@Serializable
data class Choices(
    val done: Boolean = false,
    val project: String = "",
    val importance: String = "",
    val date: String = "",
    val sort: String = "",
    val top: String = "",
) {
    /** The door's LIST arguments: his filters, which go with every call that answers with the list. */
    fun args(): Map<String, String> =
        mapOf("project" to project, "importance" to importance, "date" to date, "sort" to sort, "top" to top)
            .filterValues { it.isNotEmpty() }

    /** The choice the desk names [key], or null when this app doesn't know it. */
    operator fun get(key: String?): String? =
        when (key) {
            "project" -> project
            "importance" -> importance
            "date" -> date
            "sort" -> sort
            else -> null
        }

    fun with(
        key: String,
        value: String,
    ): Choices =
        when (key) {
            "project" -> copy(project = value)
            "importance" -> copy(importance = value)
            "date" -> copy(date = value)
            "sort" -> copy(sort = value)
            else -> this
        }

    fun cleared(): Choices = Choices(done = done)
}

@Serializable
data class Call(
    val call: String,
    val args: Map<String, String>,
) {
    fun body(): ByteArray = json.encodeToString(this).encodeToByteArray()
}

fun queueCall(choices: Choices): Call = Call("queue", choices.args())

fun cardCall(id: String): Call = Call("card", mapOf("id" to id))

private const val QUERY_LENGTH = 200

/** Null when there is nothing to search for. */
fun findCall(
    words: String,
    finished: Boolean,
): Call? {
    val query =
        words
            .map { if (it.isISOControl() || it == '\u2028' || it == '\u2029') ' ' else it }
            .joinToString("")
            .trim()
            .take(QUERY_LENGTH)
    val args = listOfNotNull(("q" to query).takeIf { query.isNotEmpty() }, ("show" to "finished").takeIf { finished })
    return args.takeIf { it.isNotEmpty() }?.let { Call("find", it.toMap()) }
}

/** Seconds to wait for an answer: these two ask the plans' own meters first, for up to 92 and 80 seconds. */
val Call.patience: Int get() = if (call == "usage" || call == "reset") SLOW else QUICK

private const val SLOW = 100
private const val QUICK = 50

fun deskCall(fresh: Boolean): Call = Call("desk", if (fresh) mapOf("fresh" to "1") else emptyMap())

fun needsCall(): Call = Call("needs", emptyMap())

fun calmCall(): Call = Call("calm", emptyMap())

fun wakeCall(endpoint: String): Call = Call("wake", mapOf("endpoint" to endpoint))

fun testCall(): Call = Call("test", emptyMap())

const val CODE_LENGTH = 10

fun cleanCode(code: String): String = code.filterNot(Char::isWhitespace).uppercase()

fun pairCall(
    code: String,
    key: PhoneKey,
): Call =
    Call(
        "pair",
        mapOf(
            "code" to cleanCode(code),
            "key" to Base64.getEncoder().encodeToString(key.publicBytes),
            "name" to "Android",
        ),
    )

enum class Failure(
    val words: String,
) {
    REFUSED("This phone isn't let in. Check the door. If removed, forget this phone and pair again."),
    CLOCK("The phone clock is wrong. Turn on automatic date and time, then try again."),
    VALUE("The desk refused a value."),
    LIMIT("Too many requests. Wait a minute."),
    UNCLEAR("No clear answer. Check the desk before trying again."),
    AWAY("The desk doesn't answer. Try again."),
    NETWORK("Couldn't reach the door. Check the connection and address."),
    KEY("The phone key is unavailable. Forget this phone and pair again."),
}

private const val CLOCK_LIMIT = 120L

@Suppress("MagicNumber") // HTTP status codes from the door protocol.
fun failure(
    status: Int,
    server: Long?,
    now: Long,
): Failure =
    when (status) {
        400, 404, 409 -> Failure.VALUE
        403 -> if (server != null && server !in now - CLOCK_LIMIT..now + CLOCK_LIMIT) Failure.CLOCK else Failure.REFUSED
        429 -> Failure.LIMIT
        500 -> Failure.UNCLEAR
        503 -> Failure.AWAY
        else -> Failure.NETWORK
    }
